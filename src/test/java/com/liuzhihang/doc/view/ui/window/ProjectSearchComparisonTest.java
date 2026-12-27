package com.liuzhihang.doc.view.ui.window;

import com.intellij.diff.contents.DocumentContent;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiJavaFile;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentExporter;
import com.liuzhihang.doc.view.service.export.ProjectDocumentFixtures;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class ProjectSearchComparisonTest extends LightJavaCodeInsightFixtureTestCase {
    private Path temporaryRoot() throws Exception {
        Path root = Files.createTempDirectory("doc-view-compare-");
        Disposer.register(getTestRootDisposable(), () -> FileUtil.delete(root.toFile()));
        return root;
    }

    public void testKeepTheIdeProjectPathButRejectRedirectsInsideIt() throws Exception {
        var root = temporaryRoot();
        var real = Files.createDirectory(root.resolve("real"));
        var alias = Files.createSymbolicLink(root.resolve("alias"), real);
        var source = Files.createFile(real.resolve("Api.java"));
        Files.createSymbolicLink(real.resolve("Other.java"), source);
        assertEquals(alias.resolve("Api.java"), ProjectSearchSource.sourcePath(alias, "Api.java"));
        assertNull(ProjectSearchSource.sourcePath(alias, "Other.java"));
    }

    public void testOnlyTheVerifiedWrapperIsRemoved() throws Exception {
        Path root = temporaryRoot();
        var id = ProjectDocumentIdentity.of("api", "src/a b/Api.java", "demo.Api", "find", List.of("int"));
        var other = ProjectDocumentIdentity.of("api", "src/a b/Api.java", "demo.Api", "find", List.of("long"));
        String text = "## Source\n\nUser template";
        var page = ProjectDocumentFixtures.page(id, "spring", text);
        new ProjectDocumentExporter().export(root, ProjectDocumentFixtures.snapshot(List.of(page)));
        Path target = root.resolve("docs/doc-view/apis").resolve(id.pageFileName());
        String saved = Files.readString(target);
        String left = ProjectDocumentExporter.snapshotMarkdown(root, id, saved);
        assertEquals(text + "\n", left);
        assertEquals(left, ProjectDocumentExporter.pageMarkdown(text));
        for (String bad : List.of(saved.replace(id.canonicalForm(), other.canonicalForm()), saved + "edit")) {
            try {
                ProjectDocumentExporter.snapshotMarkdown(root, id, bad);
                fail("Wrong identity or hash");
            } catch (ProjectDocumentQueryException failure) {
                assertEquals(ProjectDocumentQueryException.Code.INDEX_INCONSISTENT, failure.code());
            }
        }
        assertEquals(saved, Files.readString(target));
    }

    public void testCurrentOverloadUsesUnsavedDocumentAndActiveSettings() {
        var settings = Settings.getInstance(getProject());
        var templates = TemplateSettings.getInstance(getProject());
        var include = settings.getIncludeNormalInterface();
        var template = templates.getDubboTemplate();
        try {
            settings.setIncludeNormalInterface(true);
            templates.setDubboTemplate("Title $DocView.name");
            var owner = myFixture.addClass("""
                    package demo;
                    public interface Users {
                        /** Another */ void find(int id);
                        /** Original */ void find(long id);
                    }
                    """);
            var file = (PsiJavaFile) owner.getContainingFile();
            var manager = PsiDocumentManager.getInstance(getProject());
            var doc = manager.getDocument(file);
            assertNotNull(doc);
            var method = owner.getMethods()[1];
            assertEquals("Title Original\n", ProjectSearchSource.markdown(method));
            WriteCommandAction.runWriteCommandAction(getProject(),
                    () -> doc.setText(doc.getText().replace("Original", "Changed")));
            manager.commitDocument(doc);
            var current = file.getClasses()[0].getMethods()[1];
            assertEquals("Title Changed\n", ProjectSearchSource.markdown(current));
            assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(doc));
            templates.setDubboTemplate("New $DocView.name");
            assertEquals("New Changed\n", ProjectSearchSource.markdown(current));
            settings.setIncludeNormalInterface(false);
            assertNull(ProjectSearchSource.markdown(current));
        } finally {
            settings.setIncludeNormalInterface(include);
            templates.setDubboTemplate(template);
        }
    }

    public void testDiffUsesReadOnlyTextInSnapshotThenSourceOrder() {
        var request = new ProjectSearchComparison("before\n", "after\n").request(getProject(), "find(long)");
        assertEquals(List.of("before\n", "after\n"), request.getContents().stream().map(content -> {
            var doc = ((DocumentContent) content).getDocument();
            assertFalse(doc.isWritable());
            return doc.getText();
        }).toList());
    }
}
