package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManagerListener;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiJavaFile;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.util.messages.MessageBusConnection;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.ui.treeview.ParamTreeTableView;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.Component;
import java.awt.Container;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

public final class ParamDocMarkdownCopyTest extends LightJavaCodeInsightFixtureTestCase {

    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_21; // Resolve java.util.List and Map, including their element types.
    }

    private Boolean originalSeparateParam;
    private Transferable originalClipboard;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        originalSeparateParam = Settings.getInstance(getProject()).getSeparateParam();
        Settings.getInstance(getProject()).setSeparateParam(false);
        EdtTestUtil.runInEdtAndWait(() -> {
            originalClipboard = CopyPasteManager.getInstance().getContents();
            CopyPasteManager.getInstance().setContents(new StringSelection("clipboard-before-copy"));
        });
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            Settings.getInstance(getProject()).setSeparateParam(originalSeparateParam);
            EdtTestUtil.runInEdtAndWait(() -> CopyPasteManager.getInstance().setContents(
                    originalClipboard == null ? new StringSelection("") : originalClipboard));
        } finally {
            super.tearDown();
        }
    }

    public void testCopiesCurrentCellEditAndRequiredFlagWithoutWritingSource() throws Exception {
        EditorFixture fixture = createEditor("""
                class CopyEntity {
                    /** Original identifier. */
                    String id;
                }
                """);
        String originalSource = myFixture.getFile().getText();
        String unsavedDescription = "Unsaved edited description\nsecond line with \"quotes\" and \\\\slash\n\n";
        AnAction action = markdownAction(fixture.form());

        EdtTestUtil.runInEdtAndWait(() -> {
            ParamTreeTableView table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            int row = rowFor(table, "id");
            String originalCellDescription = String.valueOf(table.getValueAt(row, 3));
            assertEquals("Original identifier.", originalCellDescription);
            table.setValueAt(true, row, 2);
            assertTrue("The description must be editable in the real field table", table.editCellAt(row, 3));
            assertTrue("The description editor should provide a scrollable multi-line component",
                    table.getEditorComponent() instanceof JBScrollPane);
            JBScrollPane scrollPane = (JBScrollPane) table.getEditorComponent();
            Component view = scrollPane.getViewport().getView();
            assertTrue("The description editor should contain a JBTextArea", view instanceof JBTextArea);
            assertEquals("The model should still contain the original value before the copy action commits editing",
                    originalCellDescription, table.getValueAt(row, 3));
            String hint = field(fixture.form(), "draftSummary", JLabel.class).getToolTipText();
            assertTrue(hint, hint.contains("Enter") && hint.contains("Esc"));
            ((JBTextArea) view).setText(unsavedDescription);
            assertTrue("The cell must still be editing when the copy action reads its current value", table.isEditing());
            action.actionPerformed(event(action));
            assertFalse("The copy action should commit the active cell before producing Markdown", table.isEditing());
        });

        await(fixture.closed()::get, "Copying Markdown must finish and close the editor popup");
        assertTrue(clipboard(), clipboard().startsWith("|参数名|类型|必选|描述|版本|\n"));
        assertTrue("Markdown copy should render each logical newline as <br> in the original field row",
                clipboard().contains("|id|String|Y|Unsaved edited description<br>second line with \"quotes\" and \\\\slash<br><br>|"));
        assertFalse("Entity copy must not wrap the table in an API document", clipboard().contains("##"));
        assertEquals("Copy must not save the editor's pending values into source", originalSource,
                myFixture.getFile().getText());
    }

    public void testCopiesNestedFieldsUsingSeparateTableSetting() throws Exception {
        Settings.getInstance(getProject()).setSeparateParam(true);
        EditorFixture fixture = createEditor("""
                class NestedCopyEntity {
                    /** 详情信息 */
                    CopyDetail detail;
                }
                class CopyDetail {
                    /** 显示名称 */
                    String label;
                }
                """);
        AnAction action = markdownAction(fixture.form());
        EdtTestUtil.runInEdtAndWait(() -> action.actionPerformed(event(action)));

        await(fixture.closed()::get, "Nested Markdown copy must finish");
        assertTrue(clipboard(), clipboard().contains("|detail|CopyDetail|N|详情信息|"));
        assertTrue(clipboard(), clipboard().contains("\n- CopyDetail detail\n"));
        assertTrue(clipboard(), clipboard().contains("|label|String|N|显示名称|"));
    }

    public void testCopyIsDisabledForLoadingEmptyAndClosedEditor() throws Exception {
        EditorFixture fixture = createEditor("class EmptyCopyEntity {}");
        AnAction action = markdownAction(fixture.form());
        EdtTestUtil.runInEdtAndWait(() -> {
            AnActionEvent event = event(action);
            action.update(event);
            assertFalse("An entity without fields must not replace the clipboard", event.getPresentation().isEnabled());
            action.actionPerformed(event);

            setField(fixture.form(), "tableView", null);
            action.update(event);
            assertFalse("Loading content must not be copyable", event.getPresentation().isEnabled());
            action.actionPerformed(event);

            fixture.closed().set(true);
            action.update(event);
            assertFalse("A closed editor must not remain copyable", event.getPresentation().isEnabled());
            action.actionPerformed(event);
        });
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        assertEquals("clipboard-before-copy", clipboard());
    }

    public void testClosingBeforeScheduledApplyPreventsWriteback() throws Exception {
        String source = "class CloseDto { String id; }";
        var fixture = createEditor(source);
        var action = toolbarAction(fixture.form(), "action.apply.source");
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            table.setValueAt("Closed draft", 0, 3);
            action.actionPerformed(event(action));
            fixture.closed().set(true);
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(source, myFixture.getFile().getText());
        });
    }

    public void testSubsequentDraftChangeNeedsAnotherExplicitApply() throws Exception {
        String source = "class NewDraftDto { String id; }";
        var fixture = createEditor(source);
        var action = toolbarAction(fixture.form(), "action.apply.source");
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            table.setValueAt("First draft", 0, 3);
            action.actionPerformed(event(action));
            table.setValueAt("Later draft", 0, 3);
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(source, myFixture.getFile().getText());
            assertFalse(fixture.closed().get());
            assertEquals("Later draft", table.getValueAt(0, 3));
            action.actionPerformed(event(action));
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertTrue(fixture.closed().get());
            assertTrue(myFixture.getFile().getText().contains("Later draft"));
        });
    }

    public void testSwitchingToCopyWhileApplyIsQueuedNeverWritesSource() throws Exception {
        String source = "class SwitchDto { String id; }";
        var fixture = createEditor(source);
        var apply = toolbarAction(fixture.form(), "action.apply.source");
        var copy = markdownAction(fixture.form());
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            table.setValueAt("For review only", 0, 3);
            apply.actionPerformed(event(apply));
            copy.actionPerformed(event(copy));
        });
        await(fixture.closed()::get, "The last output should copy and close the popup");
        EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
        assertTrue(clipboard().contains("For review only"));
        assertEquals(source, myFixture.getFile().getText());
    }

    public void testReopeningRequiredAfterAnExternalEditKeepsBothTheDraftAndNewSource() throws Exception {
        var fixture = createEditor("class ChangedDto { String id; String name; }");
        var action = toolbarAction(fixture.form(), "action.apply.source");
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            table.setValueAt("Do not publish this draft", rowFor(table, "id"), 3);
            action.actionPerformed(event(action));
            var document = myFixture.getEditor().getDocument();
            WriteCommandAction.runWriteCommandAction(getProject(),
                    () -> document.insertString(document.getTextLength(), "\n// Separate edit\n"));
            PsiDocumentManager.getInstance(getProject()).commitDocument(document);
            assertTrue(table.getModifiedMap().keySet().iterator().next().isValid());
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals("Newer source must be protected",
                    "class ChangedDto { String id; String name; }\n// Separate edit\n", document.getText());
            assertFalse(fixture.closed().get());
            assertEquals(1, table.getModifiedMap().size());
            assertEquals("Do not publish this draft", table.getValueAt(rowFor(table, "id"), 3));
        });
    }

    public void testUpdatedExternalAnnotationConstantCannotBeReplacedByTheOldDraft() throws Exception {
        myFixture.addClass("""
                package io.swagger.annotations;
                public @interface ApiModelProperty { String value(); boolean required() default false; }
                """);
        var labels = myFixture.addClass("""
                package example;
                public class Labels { public static final String TITLE = "Original"; }
                """);
        String original = """
                package example;
                import io.swagger.annotations.ApiModelProperty;
                class RefDto { String id; @ApiModelProperty(Labels.TITLE) String name; }
                """;
        var fixture = createEditor(original);
        var action = toolbarAction(fixture.form(), "action.apply.source");
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            assertEquals("Original", table.getValueAt(rowFor(table, "name"), 3));
            table.setValueAt(true, rowFor(table, "name"), 2);
            table.setValueAt("Unrelated draft", rowFor(table, "id"), 3);
            var manager = PsiDocumentManager.getInstance(getProject());
            var document = manager.getDocument(labels.getContainingFile());
            assertNotNull(document);
            WriteCommandAction.runWriteCommandAction(getProject(),
                    () -> document.setText(document.getText().replace("Original", "Current")));
            manager.commitDocument(document);
            action.actionPerformed(event(action));
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(original, myFixture.getFile().getText());
            assertFalse(fixture.closed().get());
            assertEquals(2, table.getModifiedMap().size());
        });
    }

    public void testDraftCounterAndActionsFollowSelectionWithoutWritingSource() throws Exception {
        var fixture = createEditor("class EditDto { String id; String name; }");
        String source = myFixture.getFile().getText();
        EdtTestUtil.runInEdtAndWait(() -> {
            var form = fixture.form();
            var table = field(form, "tableView", ParamTreeTableView.class);
            var counter = field(form, "draftSummary", JLabel.class);
            var next = field(form, "nextChange", AbstractButton.class);
            var restore = field(form, "restoreField", AbstractButton.class);
            assertEquals("EditDto", field(form, "entityLabel", JLabel.class).getText());
            assertNull(next.getParent());
            int id = rowFor(table, "id");
            int name = rowFor(table, "name");
            table.setRowSelectionInterval(id, id);
            table.setValueAt("New description", id, 3);
            assertEquals(DocViewBundle.message("param.draft.count", 1), counter.getText());
            assertNotNull(next.getParent());
            assertTrue(restore.isEnabled());
            table.setRowSelectionInterval(name, name);
            assertFalse(restore.isEnabled());
            next.doClick(0);
            assertEquals(id, table.getSelectedRow());
            restore.doClick(0);
            assertEquals("", table.getValueAt(id, 3));
            assertTrue(table.getModifiedMap().isEmpty());
            assertNull(next.getParent());
            assertFalse(fixture.closed().get());
            assertEquals(source, myFixture.getFile().getText());
        });
    }

    public void testEveryOutputIsDisabledWithAnEmptyEntityAndVisibleExplanation() throws Exception {
        var fixture = createEditor("class NothingToEdit {}");
        EdtTestUtil.runInEdtAndWait(() -> {
            for (String key : new String[]{"action.copy.json", "action.copy.markdown", "action.apply.source"}) {
                var action = toolbarAction(fixture.form(), key);
                var event = event(action);
                action.update(event);
                assertFalse(key, event.getPresentation().isEnabled());
            }
            var scroll = field(fixture.form(), "paramScrollPane", JScrollPane.class);
            assertEquals(DocViewBundle.message("param.load.empty"), ((JLabel) scroll.getViewport().getView()).getText());
        });
    }

    public void testCancelledLoadCanRetryWithoutReopeningOrWritingAnything() throws Exception {
        String key = "intellij.progress.task.ignoreHeadless";
        String previous = System.setProperty(key, "true");
        var connection = ApplicationManager.getApplication().getMessageBus().connect();
        var cancelled = new AtomicBoolean();
        connection.subscribe(ProgressManagerListener.TOPIC, new ProgressManagerListener() {
            @Override
            public void beforeTaskStart(Task task, ProgressIndicator indicator) {
                if (task.getProject() == getProject()
                        && DocViewBundle.message("task.docview.parameters").equals(task.getTitle())
                        && cancelled.compareAndSet(false, true)) indicator.cancel();
            }
        });
        try {
            var fixture = createEditor("class RetryDto { String id; }", false);
            var scroll = field(fixture.form(), "paramScrollPane", JScrollPane.class);
            await(() -> cancelled.get() && scroll.getViewport().getView() instanceof JPanel,
                    "A cancelled load needs an actionable recovery panel");
            var retry = field(fixture.form(), "retryLoad", AbstractButton.class);
            EdtTestUtil.runInEdtAndWait(() -> retry.doClick(0));
            await(() -> scroll.getViewport().getView() instanceof ParamTreeTableView, "Retry must load the same entity");
            assertFalse(fixture.closed().get());
            assertEquals("class RetryDto { String id; }", myFixture.getFile().getText());
            assertEquals("clipboard-before-copy", clipboard());
        } finally {
            connection.disconnect();
            if (previous == null) System.clearProperty(key);
            else System.setProperty(key, previous);
        }
    }

    public void testBothPathsToARealNestedDeclarationShareOneWriteback() throws Exception {
        var fixture = createEditor("""
                class Cart {
                    java.util.List<Line> lines;
                    java.util.Map<String, Line> named;
                }
                class Line { /** Line item */ String value; }
                """);
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            for (int i = 0; i < table.getRowCount(); i++) table.getTree().expandRow(i);
            int editable = 0;
            int synthetic = 0;
            for (int i = 0; i < table.getRowCount(); i++) {
                if (!table.isCellEditable(i, 3)) {
                    synthetic++;
                    continue;
                }
                if ("value".equals(table.getValueAt(i, 0))) {
                    if (editable++ == 0) {
                        assertEquals("Line item", table.getValueAt(i, 3));
                        table.setValueAt("Shared edit", i, 3);
                    } else {
                        assertEquals("Shared edit", table.getValueAt(i, 3));
                    }
                }
            }
            assertEquals("List element, Map key and value must be read-only", 3, synthetic);
            assertEquals("Both paths must show the declaration", 2, editable);
            assertEquals(1, table.getModifiedMap().size());
            var apply = toolbarAction(fixture.form(), "action.apply.source");
            apply.actionPerformed(event(apply));
            assertFalse("An action event may not allow model changes", fixture.closed().get());
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertTrue(fixture.closed().get());
            String text = myFixture.getFile().getText();
            assertTrue(text, text.contains("Shared edit"));
            assertEquals(text, text.indexOf("Shared edit"), text.lastIndexOf("Shared edit"));
        });
    }

    public void testJsonCopyPublishesTheExampleWithoutWritingTheDraft() throws Exception {
        var fixture = createEditor("class CopyJson { String label; }");
        String source = myFixture.getFile().getText();
        var json = toolbarAction(fixture.form(), "action.copy.json");
        EdtTestUtil.runInEdtAndWait(() -> {
            var table = field(fixture.form(), "tableView", ParamTreeTableView.class);
            table.setValueAt("Do not write", 0, 3);
            json.actionPerformed(event(json));
        });
        await(fixture.closed()::get, "JSON should close the popup after a successful copy");
        String text = clipboard();
        assertTrue(text, text.contains("\"label\""));
        assertFalse(text.contains("Do not write"));
        assertEquals(source, myFixture.getFile().getText());
    }

    public void testClosingBeforeBackgroundDeliveryPreservesClipboard() throws Exception {
        checkLateCopy("action.copy.markdown", "task.docview.markdown", NextAction.CLOSE);
    }

    public void testPendingCopyCannotDiscardANewerDraft() throws Exception {
        checkLateCopy("action.copy.markdown", "task.docview.markdown", NextAction.EDIT);
    }

    public void testPendingJsonCannotDiscardANewerDraft() throws Exception {
        checkLateCopy("action.copy.json", "task.docview.json", NextAction.EDIT);
    }

    public void testPendingJsonCannotOverwriteALaterMarkdownCopy() throws Exception {
        checkLateCopy("action.copy.json", "task.docview.json", NextAction.MARKDOWN);
    }

    private enum NextAction {CLOSE, EDIT, MARKDOWN}

    private void checkLateCopy(String actionKey, String taskKey, NextAction next) throws Exception {
        EditorFixture fixture = createEditor("class LateCopyEntity { String name; }");
        AnAction action = toolbarAction(fixture.form(), actionKey);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch rendered = new CountDownLatch(1);
        AtomicBoolean startedOnEdt = new AtomicBoolean();
        MessageBusConnection connection = ApplicationManager.getApplication().getMessageBus().connect();
        String property = "intellij.progress.task.ignoreHeadless";
        String previousProperty = System.getProperty(property);
        // By default the platform may run Backgroundable tasks synchronously in unit tests.
        // Pin the real task before its body, so close-before-delivery never depends on timing.
        System.setProperty(property, "true");
        connection.subscribe(ProgressManagerListener.TOPIC, new ProgressManagerListener() {
            private boolean isCopyTask(Task task) {
                return task.getProject() == getProject()
                        && DocViewBundle.message(taskKey).equals(task.getTitle());
            }

            @Override
            public void beforeTaskStart(Task task, ProgressIndicator indicator) {
                if (!isCopyTask(task)) return;
                startedOnEdt.set(ApplicationManager.getApplication().isDispatchThread());
                started.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) {
                        throw new AssertionError("The test did not release the copy task");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(exception);
                }
            }

            @Override
            public void afterTaskStart(Task task, ProgressIndicator indicator) {
                if (isCopyTask(task)) rendered.countDown();
            }
        });
        try {
            EdtTestUtil.runInEdtAndWait(() -> action.actionPerformed(event(action)));
            await(() -> started.getCount() == 0, "The real copy task must start before the next action");
            assertFalse("The test must hold an actual background task", startedOnEdt.get());
            assertEquals("The blocked task cannot have copied yet", "clipboard-before-copy", clipboard());
            EdtTestUtil.runInEdtAndWait(() -> {
                CopyPasteManager.getInstance().setContents(new StringSelection("clipboard-after-action"));
                switch (next) {
                    case CLOSE -> fixture.closed().set(true);
                    case EDIT -> field(fixture.form(), "tableView", ParamTreeTableView.class).setValueAt("New draft", 0, 3);
                    case MARKDOWN -> {
                        AnAction newer = markdownAction(fixture.form());
                        newer.actionPerformed(event(newer));
                    }
                }
            });
            if (next == NextAction.MARKDOWN) {
                await(fixture.closed()::get, "A newer Markdown request must complete independently of JSON");
                assertTrue(clipboard(), clipboard().contains("|name|String|"));
            }
            String expected = clipboard();
            release.countDown();
            await(() -> rendered.getCount() == 0, "The original copy task must finish");
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
            assertEquals("A stale copy may not close the active draft", next != NextAction.EDIT, fixture.closed().get());
            assertEquals("A stale result must not overwrite the clipboard", expected, clipboard());
        } finally {
            release.countDown();
            connection.disconnect();
            if (previousProperty == null) System.clearProperty(property);
            else System.setProperty(property, previousProperty);
        }
    }

    private EditorFixture createEditor(String source) throws Exception {
        return createEditor(source, true);
    }

    private EditorFixture createEditor(String source, boolean awaitTable) throws Exception {
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("CopyEntity.java", source);
        AtomicReference<ParamDocEditorForm> formReference = new AtomicReference<>();
        AtomicBoolean closed = new AtomicBoolean();
        JBPopup popup = (JBPopup) Proxy.newProxyInstance(JBPopup.class.getClassLoader(),
                new Class<?>[]{JBPopup.class}, (proxy, method, arguments) -> switch (method.getName()) {
                    case "isDisposed" -> closed.get();
                    case "cancel" -> { closed.set(true); yield null; }
                    case "toString" -> "entity-markdown-test-popup";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> throw new UnsupportedOperationException(method.toString());
                });
        EdtTestUtil.runInEdtAndWait(() -> {
            ParamDocEditorForm form = new ParamDocEditorForm(getProject(), file,
                    myFixture.getEditor(), file.getClasses()[0]);
            setField(form, "popup", popup);
            formReference.set(form);
        });
        ParamDocEditorForm form = formReference.get();
        if (awaitTable) await(() -> field(form, "tableView", ParamTreeTableView.class) != null
                        || field(form, "paramScrollPane", JScrollPane.class).getViewport().getView() instanceof JLabel label
                        && !label.getText().equals(DocViewBundle.message("task.docview.parameters")),
                "The editor must finish loading the actual PSI fields before copying");
        return new EditorFixture(form, closed);
    }

    private AnAction markdownAction(ParamDocEditorForm form) {
        return toolbarAction(form, "action.copy.markdown");
    }

    private AnAction toolbarAction(ParamDocEditorForm form, String key) {
        AtomicReference<AnAction> found = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> {
            JPanel toolbarPanel = field(form, "tailToolbarPanel", JPanel.class);
            found.set(findAction(toolbarPanel, DocViewBundle.message(key)));
        });
        assertNotNull(key, found.get());
        return found.get();
    }

    private static AnAction findAction(Component component, String label) {
        if (component instanceof ActionToolbar toolbar) {
            for (AnAction action : toolbar.getActionGroup().getChildren(null)) {
                String text = action.getTemplatePresentation().getText();
                if (label.equals(text)) return action;
            }
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                AnAction result = findAction(child, label);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static int rowFor(ParamTreeTableView table, String name) {
        for (int row = 0; row < table.getRowCount(); row++) {
            if (name.equals(table.getValueAt(row, 0))) return row;
        }
        throw new AssertionError("Field not visible in the editor: " + name);
    }

    private AnActionEvent event(AnAction action) {
        DataContext context = dataId -> CommonDataKeys.PROJECT.is(dataId) ? getProject() : null;
        return AnActionEvent.createFromAnAction(action, null, ActionPlaces.UNKNOWN, context);
    }

    private static String clipboard() {
        AtomicReference<String> text = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> text.set(CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor)));
        return text.get();
    }

    private static void await(BooleanSupplier condition, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            if (ApplicationManager.getApplication().isDispatchThread()) {
                PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            }
            Thread.sleep(10);
        }
        assertTrue(message, condition.getAsBoolean());
    }

    private static <T> T field(Object target, String name, Class<T> type) {
        try {
            Field field = ParamDocEditorForm.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(target));
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void setField(Object target, String name, Object value) {
        try {
            Field field = ParamDocEditorForm.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private record EditorFixture(ParamDocEditorForm form, AtomicBoolean closed) {}
}
