package com.liuzhihang.doc.view.ui.window;

import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentConflictException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;
import com.liuzhihang.doc.view.service.export.ProjectDocumentPublishException;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

public final class ProjectDocumentConflictTest extends BasePlatformTestCase {
    private static final String PAGE = "apis/" + ProjectDocumentIdentity.of("app", "src/Api.java",
            "demo.Api", "find", List.of("long")).pageFileName();
    private static final String ROOT = "docs/doc-view/";

    public void testReviewExplainsWhichPublishedFileConflicts() {
        var conflict = new ProjectDocumentConflictException(List.of(ROOT + PAGE));
        String message = ProjectDocumentReviewDialog.failureMessage(conflict);
        assertTrue(message, message.contains(ROOT + PAGE));
    }

    public void testReviewIdentifiesCorruptPageWithoutExposingLowLevelError() {
        var problem = new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.INDEX_INCONSISTENT,
                "private diagnostic", PAGE);
        String message = ProjectDocumentReviewDialog.failureMessage(problem);
        assertFalse(message, message.contains("private diagnostic"));
        assertTrue(message, message.contains(ROOT + PAGE));
    }

    public void testOnlyGeneratedLocalNamesCanBeOfferedForInspection() {
        String index = ROOT + "index.json";
        var problem = new ProjectDocumentConflictException(List.of(index, ROOT + PAGE, index,
                ROOT + ".doc-view.lock", ROOT + "apis", ROOT + "apis/other.md", ROOT + "apis/../../outside.json",
                ROOT + "apis/other-" + "f".repeat(64) + ".md", "/unrelated/file.md", "C:\\other.md", "<b>path</b>"));
        assertEquals(List.of(index, ROOT + PAGE), ProjectDocumentConflicts.files(problem));
        assertEquals(List.of(ROOT + PAGE), ProjectDocumentConflicts.files(new ProjectDocumentQueryException(
                ProjectDocumentQueryException.Code.INDEX_INCONSISTENT, "Private", PAGE)));
        String message = ProjectDocumentReviewDialog.failureMessage(problem);
        assertTrue(message.contains(index));
        assertFalse(message.contains("outside"));
        assertFalse(message.contains("<b>"));
        assertFalse(message.contains("unrelated"));
        for (var path : List.of("../index.md", "/tmp/index.md", "apis/demo.md", "index.md\nextra")) {
            var query = new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.INDEX_INVALID, "Private", path);
            assertTrue(ProjectDocumentConflicts.files(query).isEmpty());
            assertFalse(ProjectDocumentReviewDialog.failureMessage(query).contains(path));
        }
    }

    public void testPartialConflictOnlyOffersTheUnpublishedConflictingFile() {
        var index = ROOT + "index.json";
        var partial = new ProjectDocumentPublishException(new ProjectDocumentConflictException(List.of(index)),
                List.of(ROOT + PAGE), index, List.of(ROOT + ".doc-view-tmp"));
        assertEquals(List.of(index), ProjectDocumentConflicts.files(partial));
        var failure = new ProjectDocumentPublishException(new IOException("private"), List.of(ROOT + PAGE),
                index, List.of());
        assertTrue(ProjectDocumentConflicts.files(failure).isEmpty());
    }

    public void testInspectionRejectsOutsideReplacedAndOversizedTargets() throws Exception {
        var root = Files.createTempDirectory("review-inspection").toRealPath();
        try {
            var api = root.resolve(ROOT + PAGE);
            var index = root.resolve(ROOT + "index.md");
            Files.createDirectories(api.getParent());
            Files.writeString(index, "local note");
            assertEquals(index, ProjectDocumentIndexService.resolveConflictFile(root, ROOT + "index.md"));
            for (String path : List.of(ROOT + PAGE, ROOT + ".doc-view.lock", ROOT, ROOT + "../index.md",
                    index.toString(), ROOT + "apis/unrelated.md")) {
                org.junit.Assert.assertThrows(IOException.class,
                        () -> ProjectDocumentIndexService.resolveConflictFile(root, path));
            }
            Files.writeString(api, "note");
            assertEquals(api, ProjectDocumentIndexService.resolveConflictFile(root, ROOT + PAGE));
            Files.write(api, new byte[1024 * 1024 + 1]);
            org.junit.Assert.assertThrows(IOException.class,
                    () -> ProjectDocumentIndexService.resolveConflictFile(root, ROOT + PAGE));
            Files.delete(api);
            Files.createSymbolicLink(api, index);
            org.junit.Assert.assertThrows(IOException.class,
                    () -> ProjectDocumentIndexService.resolveConflictFile(root, ROOT + PAGE));
            Files.delete(api);
            Files.delete(api.getParent());
            Files.createSymbolicLink(api.getParent(), Files.createDirectory(root.resolve("elsewhere")));
            Files.writeString(api, "not an output");
            org.junit.Assert.assertThrows(IOException.class,
                    () -> ProjectDocumentIndexService.resolveConflictFile(root, ROOT + PAGE));
            assertEquals("local note", Files.readString(index));
        } finally {
            FileUtil.delete(root.toFile());
        }
    }
}
