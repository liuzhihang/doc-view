package com.liuzhihang.doc.view.service.export;

import com.google.gson.JsonObject;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.StandardProgressIndicator;
import com.intellij.openapi.progress.util.AbstractProgressIndicatorBase;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.service.document.ProjectDocumentFormat;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Kind;
import com.liuzhihang.doc.view.service.mcp.DocViewMcpExecutor;
import com.liuzhihang.doc.view.testsupport.LocalProjectJavaSources;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/** Exercises the real PSI and disk boundary without invoking a UI action. */
public final class ProjectDocumentReviewLifecycleTest extends LightJavaCodeInsightFixtureTestCase {
    private LocalProjectJavaSources sources;
    private Path output;
    private Path source;
    private Document document;
    private ProjectDocumentGenerationService service;

    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_21;
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        sources = new LocalProjectJavaSources(getProject(), getModule());
        output = sources.projectRoot().resolve(ProjectDocumentIndexService.DOCUMENT_ROOT);
        clearOutput();
        sources.installApiAnnotationStubs();
        var controller = sources.addClass("projectdocs/review/ReviewController.java", """
                package projectdocs.review;
                @org.springframework.web.bind.annotation.RestController
                public class ReviewController {
                    @org.springframework.web.bind.annotation.GetMapping("/original")
                    public String lookup() { return "ready"; }
                }
                """);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var file = controller.getContainingFile();
        source = file.getVirtualFile().toNioPath();
        document = PsiDocumentManager.getInstance(getProject()).getDocument(file);
        assertNotNull(document);
        service = ProjectDocumentGenerationService.getInstance(getProject());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (document != null) reload(document);
            if (output != null) clearOutput();
        } finally {
            try {
                if (sources != null) sources.cleanup();
            } finally {
                super.tearDown();
            }
        }
    }

    public void testFirstReviewReadsUnsavedJavaAndPublishesOnlyOnConfirmation() throws Exception {
        String disk = Files.readString(source);
        edit(document, disk.replace("/original", "/draft"));
        var first = review();
        assertTrue(first.firstGeneration());
        assertTrue(first.hasUnsavedDocuments());
        assertTrue(first.needsUpdate());
        assertKinds(first, Kind.ADDED);
        assertFalse("Review must not create the output root or its writer lock", Files.exists(output));
        assertEquals(disk, Files.readString(source));

        var published = confirm(first);
        assertEquals(1, published.publication().createdPageCount());
        assertEquals("/draft", published.snapshot().pages().getFirst().data().httpPath());
        assertTrue(Files.isRegularFile(output.resolve("index.json")));
        assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(document));
        assertEquals(disk, Files.readString(source));

        var before = outputHashes();
        var same = review();
        assertFalse(same.firstGeneration());
        assertFalse(same.needsUpdate());
        assertKinds(same);
        edit(document, document.getText().replace("lookup()", "renamed()"));
        var renamed = review();
        assertKinds(renamed, Kind.ADDED, Kind.REMOVED);
        assertEquals(before, outputHashes());
        confirm(renamed);
        assertTrue("Moving out of the index must retain the old page", Files.isRegularFile(page(published)));
        assertEquals(disk, Files.readString(source));
    }

    public void testNewSourceOrTemplateInvalidatesApprovalAndRetryUsesLatestInputs() throws Exception {
        confirm(review());
        var before = outputHashes();
        edit(document, document.getText().replace("/original", "/next"));
        var changed = review();
        assertKinds(changed, Kind.MODIFIED);
        edit(document, document.getText().replace("/next", "/latest"));
        assertStale(changed);
        assertEquals(before, outputHashes());

        var templates = TemplateSettings.getInstance(getProject());
        String previous = templates.getSpringTemplate();
        try {
            var latest = review();
            templates.setSpringTemplate("Reviewed $DocView.path");
            assertStale(latest);
            assertEquals(before, outputHashes());
            var updated = confirm(review());
            assertEquals("/latest", updated.snapshot().pages().getFirst().data().httpPath());
            assertTrue(Files.readString(page(updated)).contains("Reviewed /latest"));
            assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(document));
        } finally {
            templates.setSpringTemplate(previous);
        }
    }

    public void testExternalPublicationInvalidatesApprovalWithoutSourceEdit() throws Exception {
        confirm(review());
        edit(document, document.getText().replace("/original", "/candidate"));
        var candidate = review();
        assertKinds(candidate, Kind.MODIFIED);
        // Publish independently of this project's index service, as another IDE would.
        var other = ProjectDocumentIdentity.of("other", "src/demo/Other.java", "demo.Other", "read", List.of());
        var page = ProjectDocumentFixtures.page(other, "Spring", "Other snapshot");
        var root = sources.projectRoot();
        background(() -> new ProjectDocumentExporter().export(root, ProjectDocumentFixtures.snapshot(List.of(page))));
        var replacement = outputHashes();
        assertStale(candidate);
        assertEquals(replacement, outputHashes());
        assertKinds(review(), Kind.ADDED, Kind.REMOVED);
    }

    public void testUnsavedOutputBlocksBothReviewAndConfirmationWithoutLosingEdits() throws Exception {
        var target = page(confirm(review()));
        var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target);
        assertNotNull(file);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var local = FileDocumentManager.getInstance().getDocument(file);
        assertNotNull(local);
        edit(document, document.getText().replace("/original", "/updated"));
        var candidate = review();
        var before = outputHashes();
        String draft = local.getText() + "\nLocal changes\n";
        try {
            edit(local, draft);
            Path parent = Files.createTempDirectory("doc-view-root-alias");
            Path alias = parent.resolve("project");
            try {
                Files.createSymbolicLink(alias, sources.projectRoot());
                background(() -> org.junit.Assert.assertThrows(ProjectDocumentConflictException.class,
                        () -> candidate.approval().checkInputs(alias, ProjectDocumentIndexService.getInstance(getProject()))));
            } finally {
                Files.deleteIfExists(alias);
                Files.deleteIfExists(parent);
            }
            background(() -> org.junit.Assert.assertThrows(ProjectDocumentConflictException.class,
                    () -> service.generate(new EmptyProgressIndicator(), candidate.approval())));
            background(() -> org.junit.Assert.assertThrows(ProjectDocumentConflictException.class,
                    () -> service.review(new EmptyProgressIndicator())));
            var conflict = background(() -> org.junit.Assert.assertThrows(ProjectDocumentConflictException.class,
                    () -> service.generate(new EmptyProgressIndicator())));
            assertEquals(List.of("docs/doc-view/apis/" + target.getFileName()), conflict.conflicts());
            var arguments = new JsonObject();
            arguments.addProperty("projectPath", sources.projectRoot().toString());
            var response = background(() -> new DocViewMcpExecutor(() -> false).execute(
                    getProject(), DocViewMcpExecutor.GENERATE, arguments, new EmptyProgressIndicator()));
            var error = response.getAsJsonObject("error");
            assertEquals("CONFLICT", error.get("code").getAsString());
            assertEquals("apis/" + target.getFileName(), error.getAsJsonArray("relativePaths").get(0).getAsString());
            assertFalse(response.toString().contains("Local changes"));
            assertEquals(draft, local.getText());
            assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(local));
            assertEquals(before, outputHashes());
        } finally {
            reload(local);
        }
        assertKinds(review(), Kind.MODIFIED);
    }

    public void testReviewAndDirectGenerationIdentifyAllAffectedDraftsBeforePublishing() throws Exception {
        var page = page(confirm(review()));
        var manager = FileDocumentManager.getInstance();
        var fs = LocalFileSystem.getInstance();
        var first = manager.getDocument(fs.refreshAndFindFileByNioFile(page));
        var last = manager.getDocument(fs.refreshAndFindFileByNioFile(output.resolve("index.json")));
        assertNotNull(first);
        assertNotNull(last);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        edit(document, document.getText().replace("/original", "/next"));
        var approval = review().approval();
        var before = outputHashes();
        var expected = List.of("docs/doc-view/apis/" + page.getFileName(), "docs/doc-view/index.json");
        try {
            edit(last, "draft index");
            edit(first, "draft page");
            for (var operation : List.<org.junit.function.ThrowingRunnable>of(
                    () -> service.review(new EmptyProgressIndicator()),
                    () -> service.generate(new EmptyProgressIndicator(), approval),
                    () -> service.generate(new EmptyProgressIndicator()))) {
                var conflict = background(() -> org.junit.Assert.assertThrows(ProjectDocumentConflictException.class, operation));
                assertEquals(expected, conflict.conflicts());
                assertEquals(before, outputHashes());
            }
            assertEquals("draft page", first.getText());
            assertEquals("draft index", last.getText());
        } finally {
            reload(last);
            reload(first);
        }
    }

    public void testDirectGenerationDoesNotBlockOnUnchangedPageDraft() throws Exception {
        var target = page(confirm(review()));
        var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target);
        assertNotNull(file);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var local = FileDocumentManager.getInstance().getDocument(file);
        assertNotNull(local);
        var before = outputHashes();
        try {
            edit(local, "local draft");
            var result = background(() -> service.generate(new EmptyProgressIndicator()));
            assertEmpty(result.publication().changedPaths());
            assertEquals(before, outputHashes());
            assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(local));
            assertEquals("local draft", local.getText());
        } finally {
            reload(local);
        }
    }

    public void testEditingIndexBeforeFinalMoveKeepsDraftAndReportsPublishedPages() throws Exception {
        confirm(review());
        Path target = output.resolve("index.json");
        String original = Files.readString(target);
        var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target);
        assertNotNull(file);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var local = FileDocumentManager.getInstance().getDocument(file);
        assertNotNull(local);
        edit(document, document.getText().replace("/original", "/updated"));
        PsiDocumentManager.getInstance(getProject()).commitAllDocuments();
        var snapshot = background(() -> ReadAction.compute(
                () -> ProjectDocumentSnapshotService.getInstance(getProject()).createSnapshot(new EmptyProgressIndicator())));
        var exporter = new ProjectDocumentExporter(new ProjectDocumentExporter.ExportObserver() {
            @Override public void beforeMove(String path) {
                if (path.equals("docs/doc-view/index.json")) {
                    ApplicationManager.getApplication().invokeAndWait(() -> edit(local, original + " "));
                }
            }
        });
        try {
            var partial = background(() -> org.junit.Assert.assertThrows(ProjectDocumentPublishException.class,
                    () -> exporter.export(sources.projectRoot(), snapshot)));
            assertFalse(partial.publishedPaths().isEmpty());
            assertEquals("docs/doc-view/index.json", partial.failedPath());
            assertEquals(original, Files.readString(target));
            assertEquals(original + " ", local.getText());
            assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(local));
        } finally {
            reload(local);
        }
    }

    public void testCancelledReviewAndConfirmationReleaseGuardWithoutPublishing() throws Exception {
        background(() -> org.junit.Assert.assertThrows(ProcessCanceledException.class,
                () -> service.review(cancelOnStart())));
        assertFalse(Files.exists(output));
        var first = review();
        background(() -> org.junit.Assert.assertThrows(ProcessCanceledException.class,
                () -> service.generate(cancelOnStart(), first.approval())));
        assertFalse(Files.exists(output));
        assertEquals(1, confirm(review()).publication().exportedPageCount());
    }

    public void testCancellationInsideBaselineReadReachesTheGenerationDeadlineHandler() throws Exception {
        confirm(review());
        var before = outputHashes();
        class StopDuringRead extends AbstractProgressIndicatorBase implements StandardProgressIndicator {
            @Override
            public void checkCanceled() {
                if (StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                        frame.getClassName().equals(ProjectDocumentIndexService.class.getName())
                                && frame.getMethodName().equals("visitForReview")))) {
                    cancel();
                }
                super.checkCanceled();
            }
        }
        background(() -> org.junit.Assert.assertThrows(ProcessCanceledException.class,
                () -> service.review(new StopDuringRead())));
        assertEquals(before, outputHashes());
        assertFalse(review().needsUpdate());
    }

    private static EmptyProgressIndicator cancelOnStart() {
        return new EmptyProgressIndicator() {
            @Override
            public void start() {
                super.start();
                cancel();
            }
        };
    }

    private ProjectDocumentReview review() throws Exception {
        return background(() -> service.review(new EmptyProgressIndicator()));
    }

    private ProjectDocumentGenerationService.Outcome confirm(ProjectDocumentReview review) throws Exception {
        return background(() -> service.generate(new EmptyProgressIndicator(), review.approval()));
    }

    private void assertStale(ProjectDocumentReview review) throws Exception {
        var failure = background(() -> org.junit.Assert.assertThrows(ProjectDocumentGenerationException.class,
                () -> service.generate(new EmptyProgressIndicator(), review.approval())));
        assertEquals(ProjectDocumentGenerationException.Code.SOURCE_CHANGED, failure.code());
    }

    private static void assertKinds(ProjectDocumentReview review, Kind... expected) {
        assertEquals(List.of(expected).stream().sorted().toList(),
                review.changes().stream().map(change -> change.kind()).sorted().toList());
    }

    private static <T> T background(Callable<T> work) throws Exception {
        var result = new CompletableFuture<T>();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                result.complete(work.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return PlatformTestUtil.waitForFuture(result, 30_000);
    }

    private void edit(Document target, String text) {
        WriteCommandAction.runWriteCommandAction(getProject(), () -> target.setText(text));
        assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(target));
    }

    private void reload(Document target) {
        var files = FileDocumentManager.getInstance();
        if (files.isDocumentUnsaved(target)) {
            WriteCommandAction.runWriteCommandAction(getProject(), () -> files.reloadFromDisk(target));
        }
    }

    private Path page(ProjectDocumentGenerationService.Outcome published) {
        return output.resolve("apis").resolve(published.snapshot().pages().getFirst().identity().pageFileName());
    }

    private Map<Path, String> outputHashes() throws IOException {
        Map<Path, String> hashes = new TreeMap<>();
        try (var files = Files.walk(output)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                hashes.put(output.relativize(file), ProjectDocumentFormat.sha256(Files.readAllBytes(file)));
            }
        }
        return hashes;
    }

    private void clearOutput() throws IOException {
        if (!Files.exists(output)) return;
        try (var paths = Files.walk(output)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
