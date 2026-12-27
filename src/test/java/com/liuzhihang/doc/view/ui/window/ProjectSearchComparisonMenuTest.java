package com.liuzhihang.doc.view.ui.window;

import com.intellij.diff.contents.DocumentContent;
import com.intellij.diff.requests.SimpleDiffRequest;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionUiKind;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.UsefulTestCase;
import com.intellij.util.ui.UIUtil;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.service.export.ProjectDocumentExporter;
import com.liuzhihang.doc.view.service.export.ProjectDocumentFixtures;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;
import com.liuzhihang.doc.view.service.http.HttpProjectFixtureSupport;
import com.liuzhihang.doc.view.service.impl.DubboDocViewServiceImpl;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class ProjectSearchComparisonMenuTest extends UsefulTestCase {
    public void testCompareSelectedResultKeepsTheRowAndRejectsModifiedPage() throws Exception {
        var fixture = HttpProjectFixtureSupport.create("CompareProject");
        String property = "intellij.progress.task.ignoreHeadless";
        String previous = System.setProperty(property, "true");
        try {
            var project = fixture.project();
            var source = fixture.fixture().addClass("package demo; public interface Api { void find(int id); }");
            Settings.getInstance(project).setIncludeNormalInterface(true);
            TemplateSettings.getInstance(project).setDubboTemplate("Title $DocView.name");
            var root = Path.of(project.getBasePath());
            var path = root.relativize(source.getContainingFile().getVirtualFile().toNioPath()).toString();
            var id = ProjectDocumentIdentity.of(fixture.fixture().getModule().getName(), path, "demo.Api", "find", List.of("int"));
            var page = ProjectDocumentFixtures.page(id, "interface", "Title find");
            new ProjectDocumentExporter().export(root, ProjectDocumentFixtures.snapshot(List.of(page)));
            var saved = root.resolve("docs/doc-view/apis").resolve(id.pageFileName());
            String original = Files.readString(saved);
            var window = (ToolWindow) Proxy.newProxyInstance(ToolWindow.class.getClassLoader(),
                    new Class<?>[]{ToolWindow.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "getProject" -> project;
                        case "isDisposed" -> false;
                        default -> null;
                    });
            var reference = new AtomicReference<DocViewWindowPanel>();
            var opened = new CompletableFuture<SimpleDiffRequest>();
            var shown = new AtomicInteger();
            EdtTestUtil.runInEdtAndWait(() -> reference.set(new DocViewWindowPanel(project, window) {
                @Override
                void showComparison(SimpleDiffRequest request) {
                    shown.incrementAndGet();
                    opened.complete(request);
                }
            }));
            var panel = reference.get();
            try {
                EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
                awaitStatus(panel, DocViewBundle.message("project.library.search.ready", 1, 1));
                EdtTestUtil.runInEdtAndWait(() -> {
                    var results = UIUtil.findComponentOfType(panel, JList.class);
                    results.setSelectedIndex(0);
                    compare(panel);
                    results.clearSelection();
                    results.setSelectedIndex(0);
                    compare(panel);
                });
                awaitStatus(panel, DocViewBundle.message("search.compare.same"));
                assertFalse(opened.isDone());
                var file = source.getContainingFile().getVirtualFile();
                var documents = FileDocumentManager.getInstance();
                var document = documents.getDocument(file);
                assertNotNull(document);
                EdtTestUtil.runInEdtAndWait(() -> {
                    WriteCommandAction.runWriteCommandAction(project,
                            () -> document.setText(document.getText().replace("void find", "/** Edited */ void find")));
                });
                PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
                EdtTestUtil.runInEdtAndWait(() -> {
                    String old = DocViewBundle.message("search.compare.same");
                    assertFalse("Source changes must retire the old match, including its tooltip",
                            UIUtil.findComponentsOfType(panel, JLabel.class).stream()
                                    .anyMatch(l -> String.valueOf(l.getText()).contains(old)
                                            || String.valueOf(l.getToolTipText()).contains(old)));
                    compare(panel);
                    var results = UIUtil.findComponentOfType(panel, JList.class);
                    results.clearSelection();
                    results.setSelectedIndex(0);
                    UIUtil.findComponentsOfType(panel, JButton.class).stream()
                            .filter(b -> DocViewBundle.message("search.compare.action").equals(b.getToolTipText()))
                            .findFirst().orElseThrow().doClick(0);
                });
                var diff = PlatformTestUtil.waitForFuture(opened, 12_000);
                assertEquals(List.of("Title find\n", "Title Edited\n"), diff.getContents().stream()
                        .map(content -> ((DocumentContent) content).getDocument().getText()).toList());
                assertTrue(documents.isDocumentUnsaved(document));
                assertEquals(original, Files.readString(saved));
                // Simulate an external edit during rendering, without a VFS event in this IDE.
                var changed = new AtomicBoolean();
                ServiceContainerUtil.replaceService(ApplicationManager.getApplication(), DubboDocViewServiceImpl.class,
                        new DubboDocViewServiceImpl() {
                            @Override
                            public DocView buildClassMethodDoc(PsiClass owner, PsiMethod method) {
                                DocView doc = super.buildClassMethodDoc(owner, method);
                                try {
                                    Files.writeString(saved, original + "local edit");
                                    changed.set(true);
                                } catch (IOException e) {
                                    throw new UncheckedIOException(e);
                                }
                                return doc;
                            }
                        }, getTestRootDisposable());
                EdtTestUtil.runInEdtAndWait(() -> compare(panel));
                PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
                PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
                assertTrue("The renderer must actually run", changed.get());
                assertEquals("Do not compare a superseded page", 1, shown.get());
                awaitStatus(panel, DocViewBundle.message("project.library.status.inconsistent"));
                assertEquals(original + "local edit", Files.readString(saved));
                EdtTestUtil.runInEdtAndWait(() -> assertEquals(0,
                        UIUtil.findComponentOfType(panel, JList.class).getSelectedIndex()));
            } finally {
                EdtTestUtil.runInEdtAndWait(() -> Disposer.dispose(panel));
            }
        } finally {
            if (previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
            fixture.close();
        }
    }

    private static void compare(DocViewWindowPanel panel) {
        var action = Arrays.stream(panel.resultActions().getChildren((AnActionEvent) null))
                .filter(a -> DocViewBundle.message("search.compare.action").equals(a.getTemplatePresentation().getText()))
                .findFirst().orElseThrow(() -> new AssertionError("Missing compare action"));
        action.actionPerformed(AnActionEvent.createEvent(action, DataContext.EMPTY_CONTEXT, null, ActionPlaces.UNKNOWN,
                ActionUiKind.NONE, null));
    }

    private static void awaitStatus(DocViewWindowPanel panel, String expected) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        var labels = new AtomicReference<List<String>>();
        do {
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            EdtTestUtil.runInEdtAndWait(() -> labels.set(UIUtil.findComponentsOfType(panel, JLabel.class)
                    .stream().map(label -> label.getText() + " " + label.getToolTipText()).toList()));
            if (labels.get().stream().anyMatch(text -> text != null && text.contains(expected))) return;
            Thread.sleep(40);
        } while (System.nanoTime() < end);
        fail("Expected " + expected + " in " + labels);
    }
}
