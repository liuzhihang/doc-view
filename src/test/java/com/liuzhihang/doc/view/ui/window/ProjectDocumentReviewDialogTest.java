package com.liuzhihang.doc.view.ui.window;

import com.intellij.diff.contents.DocumentContent;
import com.intellij.diff.util.DiffUserDataKeys;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBList;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.UIUtil;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.EntryData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.FileData;
import com.liuzhihang.doc.view.service.export.ProjectDocumentConflictException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentExporter;
import com.liuzhihang.doc.view.service.export.ProjectDocumentFixtures;
import com.liuzhihang.doc.view.service.export.ProjectDocumentGenerationService;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Change;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Kind;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.View;
import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips;
import com.liuzhihang.doc.view.testsupport.LocalProjectJavaSources;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Container;
import java.awt.event.ComponentEvent;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class ProjectDocumentReviewDialogTest extends LightJavaCodeInsightFixtureTestCase {
    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_21;
    }

    public void testCategoryAndKeywordComposeAcrossModuleSignaturePathAndOldRoute() {
        var id = ProjectDocumentIdentity.of("web", "src/demo/Api.java", "demo.Api", "find", List.of("long"));
        var item = new Change(Kind.ADDED, id, null, ProjectDocumentFixtures.page(id, "Spring", "New"), true, true);
        assertTrue(ProjectDocumentReviewDialog.matching(Kind.ADDED, "  WEB   find(long) ").test(item));
        assertFalse(ProjectDocumentReviewDialog.matching(Kind.REMOVED, "find").test(item));
        assertTrue(ProjectDocumentReviewDialog.matching(null, "demo/api.java /FIXTURE").test(item));
        assertFalse(ProjectDocumentReviewDialog.matching(null, "find(int)").test(item));
        assertTrue(ProjectDocumentReviewDialog.matching(null, "   ").test(item));
        var current = item.after().data();
        var file = new FileData("fixture.md", "a".repeat(64));
        var old = new EntryData(current.apiId(), current.identity(), "Previous name", "", current.framework(),
                "POST", "/old-route", List.of(), current.source(), file, file);
        var changed = new Change(Kind.MODIFIED, id, old, item.after(), false, true);
        assertTrue(ProjectDocumentReviewDialog.matching(Kind.MODIFIED, "/old-route GET").test(changed));
        assertEquals(View.DETAIL, changed.initialView());
    }

    public void testBothDiffFormatsAreReadOnlyAndDoNotExposeGeneratorMarkers() {
        for (View view : View.values()) {
            var diff = new ProjectDocumentReview.Difference("", "New\n");
            var request = ProjectDocumentReviewDialog.request(getProject(), "find()", view, diff);
            assertEquals(Boolean.TRUE, request.getUserData(DiffUserDataKeys.FORCE_READ_ONLY));
            assertEquals("", ((DocumentContent) request.getContents().getFirst()).getDocument().getText());
            assertEquals(diff.after(), ((DocumentContent) request.getContents().getLast()).getDocument().getText());
            assertEquals(2, request.getContentTitles().size());
        }
    }

    public void testFilteringClearsSelectionResetRestoresItAndEnterNeverConfirms() throws Exception {
        var sources = new LocalProjectJavaSources(getProject(), getModule());
        var library = sources.projectRoot().resolve("docs/doc-view");
        try {
            FileUtil.delete(library.toFile());
            sources.installApiAnnotationStubs();
            sources.addClass("demo/ReviewApi.java", """
                    package demo;
                    @org.springframework.web.bind.annotation.RestController
                    public class ReviewApi {
                        @org.springframework.web.bind.annotation.GetMapping("/orders")
                        public String orders() { return "order"; }
                    }
                    """);
            IndexingTestUtil.waitUntilIndexesAreReady(getProject());
            var id = ProjectDocumentIdentity.of("web", "src/Demo.java", "demo.Demo", "old", List.of("long"));
            var old = ProjectDocumentFixtures.page(id, "Spring", "Previous");
            new ProjectDocumentExporter().export(sources.projectRoot(), ProjectDocumentFixtures.snapshot(List.of(old)));
            String initial = Files.readString(library.resolve("index.json"));
            var review = readReview();
            assertEquals(2, review.changes().size());
            var dialog = new ProjectDocumentReviewDialog(getProject(), review, null);
            try {
                var query = (JBTextField) dialog.getPreferredFocusedComponent();
                JComponent panel = center(dialog);
                var list = UIUtil.findComponentOfType(panel, JBList.class);
                assertNotNull(list);
                assertEquals(2, list.getModel().getSize());
                list.setValueIsAdjusting(true);
                list.setSelectedIndex(1);
                assertTrue("The diff header must follow the current row even while dragging",
                        UIUtil.findComponentsOfType(panel, JLabel.class).stream()
                                .anyMatch(label -> "old(long) · demo.Demo".equals(label.getText())));
                list.setValueIsAdjusting(false);
                var selected = list.getSelectedValue();
                query.setText("OLD");
                assertSame(selected, list.getSelectedValue());
                assertEquals(1, list.getModel().getSize());
                var added = UIUtil.findComponentsOfType(panel, JRadioButton.class).stream()
                        .filter(button -> button.getText() != null
                                && button.getText().contains(DocViewBundle.message("project.review.added")))
                        .findFirst().orElseThrow();
                added.doClick();
                assertTrue(added.isSelected());
                assertTrue(list.isSelectionEmpty());
                assertEquals(0, list.getModel().getSize());
                var reset = UIUtil.findComponentsOfType(panel, JButton.class).stream()
                        .filter(button -> DocViewBundle.message("project.review.reset").equals(button.getText()))
                        .findFirst().orElseThrow();
                var bar = reset.getParent();
                resize(bar, 600);
                assertTrue("The query needs its own row in a narrow dialog",
                        SwingUtilities.convertPoint(query, 0, 0, bar).y > added.getHeight());
                assertTrue(query.getWidth() > 260);
                resize(bar, 1080);
                assertTrue("The query and categories share a row at normal width",
                        SwingUtilities.convertPoint(query, 0, 0, bar).x > 200);
                reset.doClick();
                assertEquals("", query.getText());
                assertFalse(added.isSelected());
                assertEquals(2, list.getModel().getSize());
                assertEquals(0, list.getSelectedIndex());
                query.postActionEvent();
                dialog.performOKAction();
                assertFalse(dialog.isDisposed());
                assertFalse(dialog.isOK());
                String path = "docs/doc-view/apis/" + id.pageFileName();
                dialog.showFailure(new ProjectDocumentConflictException(List.of(path)));
                var link = UIUtil.findComponentsOfType(panel, ActionLink.class).stream()
                        .filter(action -> DocViewBundle.message("project.conflict.open").equals(action.getText()))
                        .findFirst().orElseThrow();
                assertTrue(link.isVisible());
                assertEquals(path, link.getToolTipText());
                var explanation = UIUtil.findComponentsOfType(panel, JTextArea.class).stream()
                        .filter(text -> text.getText().endsWith("\n\n" + path)).findFirst().orElseThrow();
                assertFalse(explanation.isEditable());
                assertTrue(explanation.getLineWrap());
                assertTrue(explanation.getWrapStyleWord());
                assertEquals(0, explanation.getCaretPosition());
                panel.setSize(880, 520);
                layout(panel);
                assertEquals("The accessible target should fit the link itself",
                        link.getPreferredSize().width, link.getWidth());
                assertFalse(dialog.createActions()[0].isEnabled());
                assertFalse(UIUtil.findComponentOfType(panel, JComboBox.class).isEnabled());
                query.setText("old");
                assertFalse("A failed comparison must not be re-enabled by filtering", dialog.createActions()[0].isEnabled());
            } finally {
                dialog.doCancelAction();
            }
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(initial, Files.readString(library.resolve("index.json")));
        } finally {
            FileUtil.delete(library.toFile());
            sources.cleanup();
        }
    }

    public void testRecheckRestoresTheSameOverloadAndFormatAcrossNewObjectsAndPositions() throws Exception {
        var sources = new LocalProjectJavaSources(getProject(), getModule());
        var library = sources.projectRoot().resolve("docs/doc-view");
        try {
            FileUtil.delete(library.toFile());
            IndexingTestUtil.waitUntilIndexesAreReady(getProject());
            var first = new ProjectDocumentReviewDialog(getProject(), reviewOf(sources, "int", "long"), null);
            ProjectDocumentReviewDialog.State state;
            try {
                var panel = center(first);
                var query = (JBTextField) first.getPreferredFocusedComponent();
                query.setText("  FiNd  ");
                removed(panel).doClick();
                UIUtil.findComponentOfType(panel, JBList.class).setSelectedIndex(1);
                UIUtil.findComponentOfType(panel, JComboBox.class).setSelectedIndex(View.DETAIL.ordinal());
                assertNull(first.recheckState());
                first.createLeftSideActions()[0].actionPerformed(null);
                state = first.recheckState();
                assertNotNull(state);
                assertFalse(first.isOK());
            } finally {
                if (!first.isDisposed()) first.doCancelAction();
            }

            var next = reviewOf(sources, "byte", "int", "long");
            var resumed = new ProjectDocumentReviewDialog(getProject(), next, state);
            try {
                var panel = center(resumed);
                assertEquals("  FiNd  ", ((JBTextField) resumed.getPreferredFocusedComponent()).getText());
                assertTrue(removed(panel).isSelected());
                var rows = UIUtil.findComponentOfType(panel, JBList.class);
                assertEquals(2, rows.getSelectedIndex());
                assertSame(next.changes().getLast(), rows.getSelectedValue());
                assertEquals("find(long)", ((Change) rows.getSelectedValue()).identity().displaySignature());
                var selector = UIUtil.findComponentOfType(panel, JComboBox.class);
                assertEquals(View.DETAIL.ordinal(), selector.getSelectedIndex());
                var size = selector.getPreferredSize();
                var text = selector.getFontMetrics(selector.getFont()).stringWidth(selector.getSelectedItem().toString());
                assertTrue("Allow for selector insets and arrow beside the full format name: " + size + " for " + text,
                        size.width >= text + 2 * size.height);
            } finally {
                resumed.doCancelAction();
            }
            assertNull("Closing must not retain the previous query", resumed.recheckState());

            var withoutLong = reviewOf(sources, "int");
            var fallback = new ProjectDocumentReviewDialog(getProject(), withoutLong, state);
            try {
                var panel = center(fallback);
                assertSame(withoutLong.changes().getFirst(), UIUtil.findComponentOfType(panel, JBList.class).getSelectedValue());
                assertEquals(View.MARKDOWN.ordinal(), UIUtil.findComponentOfType(panel, JComboBox.class).getSelectedIndex());
                ((JBTextField) fallback.getPreferredFocusedComponent()).setText("find(long)");
                fallback.createLeftSideActions()[0].actionPerformed(null);
                state = fallback.recheckState();
            } finally {
                if (!fallback.isDisposed()) fallback.doCancelAction();
            }
            var noMatch = new ProjectDocumentReviewDialog(getProject(), withoutLong, state);
            try {
                var panel = center(noMatch);
                assertTrue(UIUtil.findComponentOfType(panel, JBList.class).isSelectionEmpty());
                assertFalse(noMatch.createActions()[0].isEnabled());
                assertFalse(UIUtil.findComponentOfType(panel, JComboBox.class).isEnabled());
                assertTrue(removed(panel).isSelected());
            } finally {
                noMatch.doCancelAction();
            }
        } finally {
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            FileUtil.delete(library.toFile());
            sources.cleanup();
        }
    }

    public void testSkipDetailsAreOfferedOnlyForNonzeroCountsIncludingAnEmptyReview() throws Exception {
        var sources = new LocalProjectJavaSources(getProject(), getModule());
        var library = sources.projectRoot().resolve("docs/doc-view");
        try {
            FileUtil.delete(library.toFile());
            var scan = reviewOf(sources, "int");
            String original = Files.readString(library.resolve("index.json"));
            var skipped = new ProjectDocumentSkips(1, List.of(new ProjectDocumentSkips.Item(
                    ProjectDocumentSkips.Reason.SOURCE, "app", "demo.External", "find", null, null)));
            for (var changes : List.of(scan.changes(), List.<Change>of())) {
                for (var sample : List.of(ProjectDocumentSkips.EMPTY, skipped)) {
                    var review = new ProjectDocumentReview(changes, sample, false, scan.approval());
                    var dialog = new ProjectDocumentReviewDialog(getProject(), review, null);
                    try {
                        var panel = changes.isEmpty() ? dialog.createCenterPanel() : center(dialog);
                        var links = UIUtil.findComponentsOfType(panel, ActionLink.class).stream()
                                .filter(link -> DocViewBundle.message("project.skips.view").equals(link.getToolTipText()))
                                .toList();
                        assertEquals(sample.count(), links.size());
                        if (!links.isEmpty()) {
                            assertTrue(links.getFirst().isEnabled());
                            assertEquals(DocViewBundle.message("project.review.skipped", 1), links.getFirst().getText());
                        }
                    } finally {
                        dialog.doCancelAction();
                    }
                    assertFalse(dialog.isOK());
                    assertNull(dialog.recheckState());
                }
            }
            assertEquals(original, Files.readString(library.resolve("index.json")));
        } finally {
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            FileUtil.delete(library.toFile());
            sources.cleanup();
        }
    }

    private ProjectDocumentReview reviewOf(LocalProjectJavaSources sources, String... types) throws Exception {
        var pages = java.util.Arrays.stream(types)
                .map(type -> ProjectDocumentIdentity.of("web", "src/Api.java", "demo.Api", "find", List.of(type)))
                .map(id -> ProjectDocumentFixtures.page(id, "Spring", id.displaySignature())).toList();
        new ProjectDocumentExporter().export(sources.projectRoot(), ProjectDocumentFixtures.snapshot(pages));
        return readReview();
    }

    private ProjectDocumentReview readReview() {
        var future = new CompletableFuture<ProjectDocumentReview>();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                future.complete(ProjectDocumentGenerationService.getInstance(getProject()).review(new EmptyProgressIndicator()));
            } catch (Throwable failure) {
                future.completeExceptionally(failure);
            }
        });
        return PlatformTestUtil.waitForFuture(future, 30_000);
    }

    private static JComponent center(ProjectDocumentReviewDialog dialog) {
        // A headless DialogWrapper peer may skip attaching the center component.
        JComponent panel = dialog.getPreferredFocusedComponent();
        if (panel.getParent() == null) return dialog.createCenterPanel();
        while (panel.getParent() instanceof JComponent parent) panel = parent;
        return panel;
    }

    private static JRadioButton removed(JComponent panel) {
        return UIUtil.findComponentsOfType(panel, JRadioButton.class).stream()
                .filter(button -> button.getText() != null
                        && button.getText().contains(DocViewBundle.message("project.review.removed")))
                .findFirst().orElseThrow();
    }

    private static void resize(Container bar, int width) {
        bar.setSize(width, 68);
        bar.dispatchEvent(new ComponentEvent(bar, ComponentEvent.COMPONENT_RESIZED));
        bar.setSize(width, bar.getPreferredSize().height);
        layout(bar);
    }

    private static void layout(Container parent) {
        parent.doLayout();
        for (var child : parent.getComponents()) if (child instanceof Container container) layout(container);
    }
}
