package com.liuzhihang.doc.view.service.export;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.ApiData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.SourceData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentFormat;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Kind;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.View;
import org.junit.Assert;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static com.liuzhihang.doc.view.service.export.ProjectDocumentFixtures.snapshot;

public final class ProjectDocumentReviewTest extends LightJavaCodeInsightFixtureTestCase {
    private Path root;
    private Path library;
    private ProjectDocumentIndexService index;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        root = Files.createDirectories(Path.of(getProject().getBasePath())).toRealPath();
        library = root.resolve("docs/doc-view");
        FileUtil.delete(library.toFile());
        index = ProjectDocumentIndexService.getInstance(getProject());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            FileUtil.delete(library.toFile());
        } finally {
            super.tearDown();
        }
    }

    public void testEmptyReviewKeepsSkipDetailsWithoutCreatingChangesOrWriting() throws Exception {
        var skipped = new ProjectDocumentSkips(1, List.of(new ProjectDocumentSkips.Item(
                ProjectDocumentSkips.Reason.PARAMETERS, "core", "example.Api", "find", "src/Api.java", 7)));
        var candidate = new ProjectDocumentSnapshot(List.of(), skipped, "1.7.4", "f".repeat(64), false);
        var review = background(() -> ProjectDocumentReview.inspect(root, index, index.captureInputEpoch(),
                candidate, new EmptyProgressIndicator()));

        assertEquals(1, review.skippedCount());
        assertEquals(skipped, review.skipped());
        assertTrue(review.changes().isEmpty());
        assertFalse(Files.exists(library));
    }

    public void testFirstEmptyAndUnchangedReviewsDoNotWriteEvenTheLock() throws Exception {
        ProjectDocumentReview empty = inspect();
        assertTrue(empty.firstGeneration());
        assertTrue(empty.changes().isEmpty());
        assertTrue(empty.needsUpdate());
        ProjectDocumentPage item = page("int", "# Initial");
        var first = inspect(item);
        assertTrue(first.firstGeneration());
        assertEquals(1, first.count(Kind.ADDED));
        var diff = difference(first, Kind.ADDED, View.MARKDOWN);
        assertEquals("", diff.before());
        assertEquals("# Initial\n", diff.after());
        assertFalse(Files.exists(library));

        publish(item);
        Files.delete(library.resolve(".doc-view.lock"));
        var before = disk();
        var unchanged = inspect(page("int", "# Initial\n"));
        assertFalse(unchanged.firstGeneration());
        assertFalse(unchanged.needsUpdate());
        assertTrue(unchanged.changes().isEmpty());
        assertEquals(before, disk());
    }

    public void testOverloadsAndRetainedFilesFollowTheIndexAndDiffExcludesPackaging() throws Exception {
        ProjectDocumentPage retained = page("long", "# Kept on disk");
        publish(retained);
        publish(page("int", "# Old"), page("double", "# Retiring"));
        var before = disk();
        var review = inspect(page("int", "# New"), retained);
        assertTrue(review.needsUpdate());
        for (Kind kind : Kind.values()) assertEquals(1, review.count(kind));
        assertEquals("find(long)", change(review, Kind.ADDED).identity().displaySignature());
        assertEquals("find(double)", change(review, Kind.REMOVED).identity().displaySignature());
        var modified = change(review, Kind.MODIFIED);
        assertTrue(modified.markdownChanged());
        assertFalse(modified.detailChanged());
        assertEquals(new ProjectDocumentReview.Difference("# Old\n", "# New\n"),
                difference(review, Kind.MODIFIED, View.MARKDOWN));
        assertEquals(new ProjectDocumentReview.Difference("# Retiring\n", ""),
                difference(review, Kind.REMOVED, View.MARKDOWN));
        assertEquals(2, inspect().count(Kind.REMOVED));
        assertEquals(before, disk());
    }

    public void testSourceDriftDoesNotMaskHiddenDetailChangesOrReportOtherMethods() throws Exception {
        var first = page("int", "Fixed template");
        var second = page("long", "Fixed template");
        publish(first, second);
        var shifted = edit(first, "Fixture");
        var metadataOnly = inspect(shifted, edit(second, "Fixture"));
        assertTrue(metadataOnly.changes().isEmpty());
        assertTrue(metadataOnly.needsUpdate());

        var review = inspect(shifted, edit(second, "New description"));
        assertEquals(1, review.changes().size());
        var item = change(review, Kind.MODIFIED);
        assertFalse(item.markdownChanged());
        assertTrue(item.detailChanged());
        var diff = difference(review, Kind.MODIFIED, View.DETAIL);
        assertTrue(diff.before().contains("Fixture"));
        assertTrue(diff.after().contains("New description"));
        assertFalse(diff.after().contains("capturedContentSha256"));
        assertFalse(diff.after().contains("canonicalForm"));
    }

    public void testUntrustedBaselineIsNeverShownAsARemovalOrUsedForASelection() throws Exception {
        var item = page("int", "Old");
        publish(item);
        var review = inspect(page("int", "Next"));
        Path markdown = library.resolve("apis").resolve(item.identity().pageFileName());
        Files.writeString(markdown, "hand edited");
        var before = disk();
        Assert.assertThrows(ProjectDocumentQueryException.class, () -> difference(review, Kind.MODIFIED, View.MARKDOWN));
        Assert.assertThrows(ProjectDocumentQueryException.class, this::inspect);
        assertEquals(before, disk());
    }

    public void testUnownedCandidateOrUnsafeLockCannotBeOfferedForUpdate() throws Exception {
        var item = page("int", "Upcoming");
        Path apis = Files.createDirectories(library.resolve("apis"));
        Files.writeString(apis.resolve(item.identity().pageFileName()), "personal notes");
        Assert.assertThrows(ProjectDocumentConflictException.class, () -> inspect(item));
        Files.createDirectory(library.resolve(".doc-view.lock"));
        Assert.assertThrows(ProjectDocumentConflictException.class, this::inspect);
        assertFalse(Files.exists(library.resolve("index.json")));
    }

    public void testApprovalRejectsOtherCandidateAndPartiallyReplacedPageBeforeAnyMove() throws Exception {
        var original = page("int", "Original");
        var proposed = page("int", "Reviewed");
        var another = page("int", "Other");
        publish(original);
        var review = inspect(proposed);
        var before = disk();
        Assert.assertThrows(ProjectDocumentGenerationException.class, () -> confirm(review, another));
        assertEquals(before, disk());
        byte[] indexFile = Files.readAllBytes(library.resolve("index.json"));
        publish(another);
        Files.write(library.resolve("index.json"), indexFile);
        var partial = disk();
        Assert.assertThrows(ProjectDocumentGenerationException.class, () -> confirm(review, proposed));
        assertEquals(partial, disk());
        Assert.assertThrows(ProjectDocumentQueryException.class, () -> inspect(proposed));
        publish(proposed);
        assertFalse(inspect(proposed).needsUpdate());
    }

    private void confirm(ProjectDocumentReview review, ProjectDocumentPage page) throws IOException {
        new ProjectDocumentExporter().export(root, snapshot(List.of(page)), new EmptyProgressIndicator(),
                () -> true, () -> {}, committed -> {}, review.approval());
    }

    private static ProjectDocumentPage page(String argument, String body) {
        var identity = ProjectDocumentIdentity.of("app", "src/Api.java", "example.Api", "find", List.of(argument));
        return ProjectDocumentFixtures.page(identity, "Spring", body);
    }

    private static ProjectDocumentPage edit(ProjectDocumentPage page, String description) {
        ApiData old = page.data();
        var source = new SourceData(old.source().path(), 8, "a".repeat(64), "ide-document-text");
        return new ProjectDocumentPage(page.identity(), page.framework(), page.markdown(),
                new ApiData(old.apiId(), old.identity(), old.name(), description, old.framework(), old.httpMethod(),
                        old.httpPath(), old.tags(), source, old.headers(), old.requestParameters(), old.requestBody(),
                        old.responseBody(), old.examples(), old.remark()));
    }

    private static ProjectDocumentReview.Change change(ProjectDocumentReview review, Kind kind) {
        return review.changes().stream().filter(row -> row.kind() == kind).findFirst().orElseThrow();
    }

    private ProjectDocumentReview.Difference difference(ProjectDocumentReview review, Kind kind, View view) throws Exception {
        return background(() -> review.difference(getProject(), change(review, kind), view, new EmptyProgressIndicator()));
    }

    private ProjectDocumentReview inspect(ProjectDocumentPage... pages) throws Exception {
        return background(() -> ProjectDocumentReview.inspect(root, index, index.captureInputEpoch(),
                snapshot(List.of(pages)), new EmptyProgressIndicator()));
    }

    private void publish(ProjectDocumentPage... pages) throws IOException {
        new ProjectDocumentExporter().export(root, snapshot(List.of(pages)));
    }

    private Map<Path, String> disk() throws IOException {
        Map<Path, String> state = new TreeMap<>();
        try (var paths = Files.walk(library)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                state.put(path, Files.getLastModifiedTime(path) + ":" + ProjectDocumentFormat.sha256(Files.readAllBytes(path)));
            }
        }
        return state;
    }

    private static <T> T background(Callable<T> task) throws Exception {
        var result = new CompletableFuture<T>();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                result.complete(task.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        try {
            return result.get(15, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof Exception cause) throw cause;
            throw failed;
        }
    }
}
