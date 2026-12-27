package com.liuzhihang.doc.view.utils;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class UnsavedExportOutputTest extends LightJavaCodeInsightFixtureTestCase {
    private static final BatchMarkdownExportFile FIRST = new BatchMarkdownExportFile("first.md", "first");
    private static final BatchMarkdownExportFile SECOND = new BatchMarkdownExportFile("second.md", "second");
    private Path directory;
    private Document document;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        directory = Files.createTempDirectory("doc-view-draft").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), directory.toString());
        Path target = Files.writeString(directory.resolve("second.md"), "disk");
        var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target);
        assertNotNull(file);
        document = FileDocumentManager.getInstance().getDocument(file);
        assertNotNull(document);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            var manager = FileDocumentManager.getInstance();
            if (document != null && manager.isDocumentUnsaved(document)) {
                WriteCommandAction.runWriteCommandAction(getProject(), () -> manager.reloadFromDisk(document));
            }
            if (directory != null) FileUtil.delete(directory.toFile());
        } finally {
            super.tearDown();
        }
    }

    public void testSingleFileThroughDirectoryAliasStopsBeforeConfirmation() throws Exception {
        edit();
        Path alias = Files.createSymbolicLink(directory.resolve("alias"), directory);
        try {
            var result = BatchMarkdownExportWriter.write(alias, List.of(SECOND), () -> {}, names -> {
                fail("Do not ask to replace an editor draft");
                return true;
            });
            assertEquals(0, result.failureIndex());
            assertTrue(result.unsaved());
            assertEquals(0, result.written());
            assertPreserved();
        } finally {
            Files.deleteIfExists(alias);
        }
    }

    public void testCaseVariantProtectsTheSameFileWithoutBlockingADifferentOne() throws Exception {
        edit();
        var alias = new BatchMarkdownExportFile("SECOND.md", "replacement");
        boolean sameFile = Files.exists(directory.resolve(alias.fileName()));
        var result = BatchMarkdownExportWriter.write(directory, List.of(alias), () -> {}, names -> {
            fail("Only a new file or an unsaved target is possible");
            return true;
        });
        assertEquals(sameFile, result.unsaved());
        assertEquals(sameFile ? 0 : 1, result.written());
        assertPreserved();
    }

    public void testEditDuringConfirmationStopsEntireBatch() throws Exception {
        var result = BatchMarkdownExportWriter.write(directory, List.of(FIRST, SECOND), () -> {}, names -> {
            edit();
            return true;
        });
        assertEquals(1, result.failureIndex());
        assertTrue(result.unsaved());
        assertEquals(0, result.written());
        assertEquals(1, result.skipped());
        assertFalse(Files.exists(directory.resolve("first.md")));
        assertPreserved();
    }

    public void testLateDraftProtectsNextFileAndReportsWrittenSubset() throws Exception {
        assertLateDraftProtected();
    }

    private void assertLateDraftProtected() throws Exception {
        var result = BatchMarkdownExportWriter.write(directory, List.of(FIRST, SECOND), () -> {
            if (directory.resolve("first.md").toFile().length() > 0 && document.getText().equals("disk")) edit();
        }, names -> true);
        assertEquals(1, result.failureIndex());
        assertTrue(result.unsaved());
        assertEquals(1, result.written());
        assertEquals("first", Files.readString(directory.resolve("first.md")));
        assertPreserved();
    }

    public void testLateDraftOpenedViaDirectoryAliasIsProtected() throws Exception {
        Path alias = Files.createSymbolicLink(directory.resolveSibling(directory.getFileName() + "-alias"), directory);
        try {
            VfsRootAccess.allowRootAccess(getTestRootDisposable(), alias.toString());
            var file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(alias.resolve("second.md"));
            assertNotNull(file);
            document = FileDocumentManager.getInstance().getDocument(file);
            assertNotNull(document);
            assertLateDraftProtected();
        } finally {
            if (document != null) {
                WriteCommandAction.runWriteCommandAction(getProject(), () -> FileDocumentManager.getInstance().reloadFromDisk(document));
            }
            Files.deleteIfExists(alias);
        }
    }

    public void testOnlyWrittenCleanDocumentsAreRefreshed() throws Exception {
        var result = BatchMarkdownExportWriter.write(directory, List.of(SECOND), () -> {}, names -> true);
        assertEquals(1, result.written());
        assertEquals("second", Files.readString(directory.resolve("second.md")));
        refreshWritten(List.of(FIRST.fileName()));
        assertEquals("An unrelated write must not refresh the editor", "disk", document.getText());
        refreshWritten(result.names());
        assertEquals("second", document.getText());
        assertFalse(FileDocumentManager.getInstance().isDocumentUnsaved(document));
    }

    public void testRefreshSkipsAnEditMadeAfterReplacement() {
        var result = BatchMarkdownExportWriter.write(directory, List.of(SECOND), () -> {}, names -> true);
        assertEquals(1, result.written());
        edit();
        refreshWritten(result.names());
        assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(document));
        assertEquals("draft", document.getText());
    }

    private void refreshWritten(List<String> written) {
        var task = ApplicationManager.getApplication().executeOnPooledThread(
                () -> UnsavedDocumentOutputs.refreshWritten(directory, written));
        PlatformTestUtil.waitForFuture(task, 10_000);
    }

    public void testUnrelatedDraftDoesNotBlockExport() throws Exception {
        edit();
        var result = BatchMarkdownExportWriter.write(directory, List.of(FIRST), () -> {}, names -> true);
        assertEquals(1, result.written());
        assertPreserved();
    }

    private void edit() {
        WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText("draft"));
    }

    private void assertPreserved() throws Exception {
        assertEquals("draft", document.getText());
        assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(document));
        assertEquals("disk", Files.readString(directory.resolve("second.md")));
    }
}
