package com.liuzhihang.doc.view.contract;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.ex.EditorEx;
import com.intellij.openapi.project.Project;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.ContextHelpLabel;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.OnePixelSplitter;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.JBUI;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.config.TemplateConfigurable;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.ui.TemplatePreviewCoordinator;
import com.liuzhihang.doc.view.ui.TemplatePreviewRenderer;
import com.liuzhihang.doc.view.ui.TemplateSettingForm;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class TemplateConfigurationExperienceTest extends LightJavaCodeInsightFixtureTestCase {

    private Project project;
    private TemplateSettings settings;
    private String originalSpring;
    private String originalDubbo;
    private final List<TemplateSettingForm> forms = new ArrayList<>();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        project = getProject();
        settings = TemplateSettings.getInstance(project);
        originalSpring = settings.getSpringTemplate();
        originalDubbo = settings.getDubboTemplate();
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            EdtTestUtil.runInEdtAndWait(() -> forms.forEach(form -> {
                if (!form.isDisposed()) form.disposeIfNeeded();
            }));
            settings.setSpringTemplate(originalSpring);
            settings.setDubboTemplate(originalDubbo);
        } finally {
            super.tearDown();
        }
    }

    public void testSettingsSearchSelectsTheMatchingWorkspaceWithoutApplyingOrReplacingDrafts() {
        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateConfigurable page = new TemplateConfigurable(project);
            try {
                assertNull(page.enableSearch("逐级前缀"));
                JComponent root = page.createComponent();
                JTabbedPane tabs = component(root, "templateMainTabs", JTabbedPane.class);
                JTabbedPane frameworks = component(root, "templateFrameworkTabs", JTabbedPane.class);
                frameworks.setSelectedIndex(1);
                JTextComponent prefix = component(root, "prefixSymbol2Field", JTextComponent.class);
                String saved = Settings.getInstance(project).getPrefixSymbol2();
                prefix.setText("draft>");
                for (String term : List.of("逐级前缀", "  FIXED PREFIX  ", "分表", "separate tables", "合并导出", "merge export")) {
                    Runnable reveal = page.enableSearch(term);
                    assertNotNull(term, reveal);
                    assertEquals("Wait until the IDE invokes the search callback", 0, tabs.getSelectedIndex());
                    reveal.run();
                    assertEquals(term, 1, tabs.getSelectedIndex());
                    for (String generic : List.of("", "Doc View", "Markdown", "prefix", "前")) {
                        assertNull(generic, page.enableSearch(generic));
                        assertEquals(1, tabs.getSelectedIndex());
                    }
                    page.enableSearch(term.contains(" ") ? "Velocity" : "模板变量").run();
                    assertEquals(0, tabs.getSelectedIndex());
                    assertEquals(1, frameworks.getSelectedIndex());
                    assertEquals("draft>", prefix.getText());
                    assertEquals(saved, Settings.getInstance(project).getPrefixSymbol2());
                    assertTrue(page.isModified());
                }

                Runnable oldSearch = page.enableSearch("per-level prefix");
                assertNotNull(oldSearch);
                page.disposeUIResources();
                JComponent reopened = page.createComponent();
                oldSearch.run();
                assertEquals(0, component(reopened, "templateMainTabs", JTabbedPane.class).getSelectedIndex());
                assertFalse(page.isModified());
            } finally {
                page.disposeUIResources();
            }
        });
    }

    public void testVariableSearchAndInsertAtCurrentCaret() {
        ResourceBundle simplifiedChinese = ResourceBundle.getBundle(
                "messages.DocViewBundle", Locale.SIMPLIFIED_CHINESE, getClass().getClassLoader());
        assertEquals("The Chinese locale should retain the translated variable label",
                "请求示例", simplifiedChinese.getString("template.variable.requestExample"));
        assertTrue("The Chinese locale should retain the translated searchable description",
                simplifiedChinese.getString("template.variable.requestExample.description").contains("请求示例"));

        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();

            JTabbedPane workspaces = component(root, "templateMainTabs", JTabbedPane.class);
            Runnable toggleVariables = () -> TemplateActionTestSupport.click(root, "template.variables.show");

            assertNotNull(workspaces);
            assertEquals(2, workspaces.getTabCount());
            assertEquals(DocViewBundle.message("template.tab.editor"), workspaces.getTitleAt(0));
            assertEquals(DocViewBundle.message("template.tab.output"), workspaces.getTitleAt(1));
            assertEquals("The editor workspace should be selected on first open", 0, workspaces.getSelectedIndex());
            assertEquals(2, component(root, "templateFrameworkTabs", JTabbedPane.class).getTabCount());
            assertNull("The variable sidebar should be collapsed on first open",
                    component(root, "templateVariableSplitter", JBSplitter.class));
            assertEquals(DocViewBundle.message("template.variables.show"), TemplateActionTestSupport.presentation(root, "template.variables.show").getText());
            toggleVariables.run();
            JBSplitter variableSplitter = component(root, "templateVariableSplitter", JBSplitter.class);
            assertTrue(variableSplitter instanceof OnePixelSplitter);
            assertTrue(variableSplitter.getFirstComponent().getMinimumSize().width >= 360);
            assertTrue(variableSplitter.getSecondComponent().getMinimumSize().width >= 240);
            assertEquals(DocViewBundle.message("template.variables.hide"), TemplateActionTestSupport.presentation(root, "template.variables.show").getText());
            JBTextField search = component(root, "variableSearchField", JBTextField.class);
            JList<?> variables = component(root, "variableList", JList.class);
            JTextArea description = component(root, "variableDescription", JTextArea.class);
            JButton insert = component(root, "insertVariableButton", JButton.class);
            assertEquals(DocViewBundle.message("template.variables.search"), search.getEmptyText().getText());
            assertEquals(DocViewBundle.message("template.variables.search.accessible"),
                    search.getAccessibleContext().getAccessibleName());
            search.setText("responseParamDataList");
            assertEquals("The variable search should filter the list", 1, variables.getModel().getSize());
            TemplateSettingForm.TemplateVariable selectedVariable =
                    (TemplateSettingForm.TemplateVariable) variables.getSelectedValue();
            Object item = variables.getModel().getElementAt(0);
            assertEquals("${DocView.responseParamDataList}", item.toString());
            JPanel variableRow = (JPanel) renderSelectedVariable(variables);
            assertEquals(2, variableRow.getComponentCount());
            JLabel propertyName = (JLabel) variableRow.getComponent(0);
            JLabel displayName = (JLabel) variableRow.getComponent(1);
            assertEquals("responseParamDataList", propertyName.getText());
            assertEquals(DocViewBundle.message("template.variable.responseParamDataList"), displayName.getText());
            assertEquals("The compact property row should retain the list font size",
                    variables.getFont().getSize(), propertyName.getFont().getSize());
            assertEquals(variables.getFont().getSize(), displayName.getFont().getSize());
            assertTrue(description.getText().contains(selectedVariable.expression()));
            assertTrue(description.getText().contains(selectedVariable.displayName()));
            assertTrue(description.getText().contains(selectedVariable.description()));
            JBScrollPane descriptionScroll = component(root, "variableDescriptionScroll", JBScrollPane.class);
            assertNotNull("The variable details should have their own scrollable viewport", descriptionScroll);
            assertEquals("The details panel should reserve six readable text rows",
                    6, description.getRows());
            assertEquals("The details panel should reserve the agreed scaled height",
                    JBUI.scale(120), descriptionScroll.getPreferredSize().height);
            assertEquals("Short windows should scroll the details instead of clipping them",
                    JBScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, descriptionScroll.getVerticalScrollBarPolicy());
            JLabel hint = component(root, "templateVariableHint", JLabel.class);
            assertEquals(DocViewBundle.message("template.variables.hint"), hint.getText());
            assertEquals(DocViewBundle.message("template.variables.hint.tooltip"), hint.getToolTipText());
            form.getSpringTemplateEditor().getCaretModel().moveToOffset(0);
            insert.doClick();
            assertTrue("Inserting a compactly displayed variable should keep its full Velocity expression",
                    form.getSpringTemplateEditor().getDocument().getText()
                            .startsWith("${DocView.responseParamDataList}"));

            search.setText(DocViewBundle.message("template.variable.requestExample.description"));
            assertEquals("The localized variable description should remain searchable", 1,
                    variables.getModel().getSize());
            item = variables.getModel().getElementAt(0);
            assertEquals("${DocView.requestExample}", item.toString());
            assertTrue(description.getText().contains("${DocView.requestExample}"));
            assertTrue(description.getText().contains(DocViewBundle.message(
                    "template.variable.requestExample.description")));
            assertEquals(DocViewBundle.message("template.variables.description.accessible"),
                    description.getAccessibleContext().getAccessibleName());
            assertTrue("The selected variable explanation should support wrapped multi-line reading",
                    description.getLineWrap() && description.getRows() >= 6);

            form.getSpringTemplateEditor().getCaretModel().moveToOffset(0);
            variables.setSelectedIndex(0);
            insert.doClick();

            assertTrue(form.getSpringTemplateEditor().getDocument().getText()
                    .startsWith("${DocView.requestExample}"));
            toggleVariables.run();
            assertNull("The variable sidebar should collapse on demand",
                    component(root, "templateVariableSplitter", JBSplitter.class));
            assertEquals(DocViewBundle.message("template.variables.show"), TemplateActionTestSupport.presentation(root, "template.variables.show").getText());
            toggleVariables.run();
            JTabbedPane frameworks = component(root, "templateFrameworkTabs", JTabbedPane.class);
            frameworks.setSelectedIndex(1);
            form.getDubboTemplateEditor().getCaretModel().moveToOffset(0);
            insert.doClick();
            assertTrue("The same variable action should target the selected Dubbo editor",
                    form.getDubboTemplateEditor().getDocument().getText().startsWith("${DocView.requestExample}"));
        });
    }

    public void testTemplateGuidanceRemainsVisibleInNarrowViewport() {
        ResourceBundle english = ResourceBundle.getBundle(
                "messages.DocViewBundle", Locale.ROOT, getClass().getClassLoader());
        ResourceBundle simplifiedChinese = ResourceBundle.getBundle(
                "messages.DocViewBundle", Locale.SIMPLIFIED_CHINESE, getClass().getClassLoader());
        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            JTabbedPane frameworks = component(root, "templateFrameworkTabs", JTabbedPane.class);
            JTextArea summary = component(root, "templateSettingsSummary", JTextArea.class);
            JPanel header = component(root, "templateSettingsHeader", JPanel.class);
            ContextHelpLabel help = component(root, "templateHelpLabel", ContextHelpLabel.class);
            assertNotNull(summary);
            assertNotNull(header);
            assertNotNull(help);

            // This layout fixture has no native window/addNotify lifecycle. Populate the platform actions explicitly.
            TemplateActionTestSupport.toolbar(root, "Spring").updateActionsAsync();
            TemplateActionTestSupport.toolbar(root, "Dubbo").updateActionsAsync();
            com.intellij.util.ui.UIUtil.dispatchAllInvocationEvents();
            for (int width : new int[]{900, 640}) {
                for (ResourceBundle locale : new ResourceBundle[]{english, simplifiedChinese}) {
                    summary.setText(locale.getString("template.settings.summary"));
                    root.setSize(width, 700);
                    root.doLayout();
                    for (int frameworkIndex = 0; frameworkIndex < frameworks.getTabCount(); frameworkIndex++) {
                        frameworks.setSelectedIndex(frameworkIndex);
                        layoutRecursively(root);

                        String frameworkName = frameworkIndex == 0 ? "Spring" : "Dubbo";
                        JPanel templatePanel = component(root, "templatePanel" + frameworkName, JPanel.class);
                        JPanel previewControls = component(root, "templatePreviewControls" + frameworkName, JPanel.class);
                        JPanel previewActions = component(root, "previewActions" + frameworkName, JPanel.class);
                        JTextArea fixedSampleHelp = component(root, "fixedSampleHelp" + frameworkName, JTextArea.class);

                        assertNotNull(templatePanel);
                        assertNotNull(previewControls);
                        assertNotNull(previewActions);
                        assertNotNull(fixedSampleHelp);
                        assertEquals(locale.getString("template.settings.summary"), summary.getText());
                        assertTrue("The header summary should wrap and remain read-only", summary.getLineWrap()
                                && !summary.isEditable());
                        assertTrue("The summary must have visible width in the narrow viewport", summary.getWidth() > 0
                                && summary.getWidth() < header.getWidth());
                        assertTrue("The summary must have enough height for its wrapped rows",
                                summary.getHeight() >= summary.getPreferredSize().height
                                        && summary.getY() >= 0
                                        && summary.getY() + summary.getHeight() <= header.getHeight());
                        assertTrue("The context icon should sit beside the summary and remain inside the header",
                                help.getX() >= summary.getX() + summary.getWidth()
                                        && help.getY() >= 0
                                        && help.getY() + help.getHeight() <= header.getHeight()
                                        && help.getX() + help.getWidth() <= header.getWidth());
                        JComponent toolbar = TemplateActionTestSupport.toolbar(root, frameworkName).getComponent();
                        assertTrue("The compact toolbar fits its right-aligned action area: " + toolbar.getWidth() + "/" + previewActions.getWidth(), toolbar.getWidth() > 0
                                && toolbar.getWidth() <= previewActions.getWidth());
                        assertTrue("The header should no longer reserve a second button row",
                                header.getHeight() <= summary.getHeight() + JBUI.scale(8));
                        assertEquals(DocViewBundle.message("template.preview.fixed.sample"), fixedSampleHelp.getText());
                        assertTrue("Fixed-sample guidance should wrap and remain read-only", fixedSampleHelp.getLineWrap()
                                && !fixedSampleHelp.isEditable());
                        assertTrue("The fixed-sample guidance must fit the available width",
                                fixedSampleHelp.getWidth() > 0 && fixedSampleHelp.getWidth() <= previewControls.getWidth());
                        assertTrue("The fixed-sample guidance must have enough height for its wrapped rows",
                                fixedSampleHelp.getHeight() >= fixedSampleHelp.getPreferredSize().height);
                        assertTrue("Compact actions sit to the right of fixed-sample guidance",
                                fixedSampleHelp.getX() + fixedSampleHelp.getWidth() <= previewActions.getX());
                        assertTrue("The preview guidance must remain inside its control area",
                                fixedSampleHelp.getY() + fixedSampleHelp.getHeight() <= previewControls.getHeight()
                                        && previewControls.getY() + previewControls.getHeight() <= templatePanel.getHeight());
                    }
                }
            }
        });
    }

    public void testTemplateHelpUsesContextIconAndToolbarBelongsToEditorWorkspace() {
        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            ContextHelpLabel help = component(root, "templateHelpLabel", ContextHelpLabel.class);

            assertNotNull("Template guidance should be a native context-help icon", help);
            assertEquals(DocViewBundle.message("template.help.open"),
                    help.getAccessibleContext().getAccessibleName());
            assertEquals(DocViewBundle.message("template.help.description"),
                    help.getAccessibleContext().getAccessibleDescription());
            JComponent toolbar = TemplateActionTestSupport.toolbar(root, "Spring").getComponent();
            assertNotNull(toolbar);
            assertNull(component(root, "templateEditorActions", JPanel.class));
            assertNull("The page header should not contain a large help button",
                    component(root, "templateHelpButton", JButton.class));
            assertNull("The page header should not contain a separate actions row",
                    component(root, "templateHeaderActions", JPanel.class));

            JTabbedPane workspaces = component(root, "templateMainTabs", JTabbedPane.class);
            assertTrue("The toolbar should be contained by the editor workspace",
                    isDescendant(workspaces.getComponentAt(0), toolbar));
            assertFalse("The toolbar should not be part of output settings",
                    isDescendant(workspaces.getComponentAt(1), toolbar));
        });
    }

    public void testPreviewStatusDistinguishesInitialSuccessStaleAndReset() throws Exception {
        CountDownLatch previewCompleted = new CountDownLatch(1);
        CountDownLatch draftMarkedStale = new CountDownLatch(1);
        TemplateSettingForm[] formRef = new TemplateSettingForm[1];
        JLabel[] statusRef = new JLabel[1];

        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            JTabbedPane workspaces = component(root, "templateMainTabs", JTabbedPane.class);
            JLabel status = component(root, "previewStatusLabel", JLabel.class);
            formRef[0] = form;
            statusRef[0] = status;
            assertEquals(0, workspaces.getSelectedIndex());
            assertEquals(DocViewBundle.message("template.preview.status.initial"), status.getText());
            status.addPropertyChangeListener("text", event -> {
                if (DocViewBundle.message("template.preview.status.success").equals(event.getNewValue())) {
                    previewCompleted.countDown();
                }
                if (DocViewBundle.message("template.preview.status.stale").equals(event.getNewValue())) {
                    draftMarkedStale.countDown();
                }
            });

            TemplateActionTestSupport.click(root, "template.preview.spring");
            assertEquals("Requesting a preview should stay in its editor workspace", 0,
                    workspaces.getSelectedIndex());
            assertEquals(DocViewBundle.message("template.preview.status.loading"), status.getText());
            workspaces.setSelectedIndex(1);
        });

        assertTrue("A successful fixed-sample preview should report completion",
                awaitUiUpdate(previewCompleted));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(DocViewBundle.message("template.preview.status.success"), statusRef[0].getText());
            JTabbedPane workspaces = component(formRef[0].createCenterPanel(), "templateMainTabs", JTabbedPane.class);
            assertEquals("An async result must not take over a workspace selected by the user", 1,
                    workspaces.getSelectedIndex());
            workspaces.setSelectedIndex(0);
            WriteCommandAction.runWriteCommandAction(project, () ->
                    formRef[0].getSpringTemplateEditor().getDocument().insertString(0, "# draft\n"));
        });
        assertTrue("Editing the template should mark the displayed preview stale",
                awaitUiUpdate(draftMarkedStale));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(DocViewBundle.message("template.preview.status.stale"), statusRef[0].getText());
            formRef[0].reset();
            assertEquals("Reset should return to the unpreviewed state",
                    DocViewBundle.message("template.preview.status.initial"), statusRef[0].getText());
            assertFalse(formRef[0].isModified());
            assertEquals("Reset should leave the selected workspace unchanged", 0,
                    component(formRef[0].createCenterPanel(), "templateMainTabs", JTabbedPane.class).getSelectedIndex());
        });
    }

    public void testEmptyAndFailedPreviewsShowFormStateAndClearPreviousMarkdown() throws Exception {
        CountDownLatch previewCompleted = new CountDownLatch(1);
        CountDownLatch emptyPreviewShown = new CountDownLatch(1);
        CountDownLatch failedPreviewShown = new CountDownLatch(1);
        String errorMessage = DocViewBundle.message("ui.preview.template.syntax.location", "Spring", 2, 5);
        TemplateSettingForm[] formRef = new TemplateSettingForm[1];
        JComponent[] rootRef = new JComponent[1];
        JLabel[] statusRef = new JLabel[1];
        EditorEx[] previewEditorRef = new EditorEx[1];
        JTabbedPane[] workspacesRef = new JTabbedPane[1];

        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            EditorEx previewEditor = previewEditor(form);
            JLabel status = component(root, "previewStatusLabel", JLabel.class);
            JTabbedPane workspaces = component(root, "templateMainTabs", JTabbedPane.class);
            formRef[0] = form;
            rootRef[0] = root;
            statusRef[0] = status;
            previewEditorRef[0] = previewEditor;
            workspacesRef[0] = workspaces;
            status.addPropertyChangeListener("text", event -> {
                if (!(event.getNewValue() instanceof String text)) return;
                if (DocViewBundle.message("template.preview.status.success").equals(text)) {
                    previewCompleted.countDown();
                } else if (DocViewBundle.message("template.preview.status.empty").equals(text)) {
                    emptyPreviewShown.countDown();
                } else if (text.equals(errorMessage)) {
                    failedPreviewShown.countDown();
                }
            });

            TemplateActionTestSupport.click(root, "template.preview.spring");
            assertEquals(0, workspaces.getSelectedIndex());
            assertEquals(DocViewBundle.message("template.preview.status.loading"), status.getText());
        });

        assertTrue("The real form should show a successful preview before the empty/error cases",
                awaitUiUpdate(previewCompleted));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(DocViewBundle.message("template.preview.status.success"), statusRef[0].getText());
            assertTrue(previewEditorRef[0].getDocument().getImmutableCharSequence().toString()
                    .contains("/api/demo/users/{userId}"));

            TemplateActionTestSupport.click(rootRef[0], "template.preview.spring");
            WriteCommandAction.runWriteCommandAction(project,
                    () -> formRef[0].getSpringTemplateEditor().getDocument().setText(""));
            TemplateActionTestSupport.click(rootRef[0], "template.preview.spring");
            assertEquals(0, workspacesRef[0].getSelectedIndex());
        });

        assertTrue("The real form should show its empty-result status",
                awaitUiUpdate(emptyPreviewShown));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(DocViewBundle.message("template.preview.status.empty"), statusRef[0].getText());
            assertEquals("An empty result must clear the prior successful Markdown", "",
                    previewEditorRef[0].getDocument().getImmutableCharSequence().toString());

            TemplateActionTestSupport.click(rootRef[0], "template.preview.spring");
            WriteCommandAction.runWriteCommandAction(project,
                    () -> formRef[0].getSpringTemplateEditor().getDocument()
                            .setText("unfinished\n#if("));
            TemplateActionTestSupport.click(rootRef[0], "template.preview.spring");
            assertEquals(0, workspacesRef[0].getSelectedIndex());
        });

        assertTrue("The real form should expose a rendering failure in its status label",
                awaitUiUpdate(failedPreviewShown));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(errorMessage, statusRef[0].getText());
            assertEquals("A failed render must not leave old Markdown visible", "",
                    previewEditorRef[0].getDocument().getImmutableCharSequence().toString());
            JButton locate = component(rootRef[0], "locateTemplateError", JButton.class);
            assertTrue(locate.isVisible());
            locate.doClick();
            EditorEx editor = formRef[0].getSpringTemplateEditor();
            assertTrue(editor.getComponent().isVisible());
            assertEquals("unfinished\n#if(", editor.getDocument().getText());
            assertEquals(1, editor.getCaretModel().getLogicalPosition().line);
            assertTrue(formRef[0].isModified());
        });
    }

    public void testSampleExecutionErrorHasNoSyntaxNavigationAndDoesNotBlockApply() throws Exception {
        CountDownLatch failed = new CountDownLatch(1);
        String draft = "#evaluate(\"#if(\")";
        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            WriteCommandAction.runWriteCommandAction(project, () -> form.getSpringTemplateEditor().getDocument().setText(draft));
            JLabel status = component(root, "previewStatusLabel", JLabel.class);
            status.addPropertyChangeListener("text", event -> {
                if (DocViewBundle.message("template.preview.sample.failed").equals(event.getNewValue())) failed.countDown();
            });
            TemplateActionTestSupport.click(root, "template.preview.spring");
        });
        assertTrue("A runtime error is separate from invalid draft syntax", awaitUiUpdate(failed));
        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = forms.getFirst();
            assertFalse(component(form.createCenterPanel(), "locateTemplateError", JButton.class).isVisible());
            form.apply();
            assertEquals(draft, settings.getSpringTemplate());
        });
    }

    private static EditorEx previewEditor(TemplateSettingForm form) {
        try {
            var field = TemplateSettingForm.class.getDeclaredField("previewEditor");
            field.setAccessible(true);
            return (EditorEx) field.get(form);
        } catch (ReflectiveOperationException exception) { throw new AssertionError(exception); }
    }

    private static boolean awaitUiUpdate(CountDownLatch update) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (update.getCount() != 0 && System.nanoTime() < deadline) {
            EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllEventsInIdeEventQueue);
            update.await(10, TimeUnit.MILLISECONDS);
        }
        return update.getCount() == 0;
    }

    public void testRestoreDefaultsChangesOnlyDraftUntilApply() throws Exception {
        String savedSpring = "# SAVED_SPRING\n";
        String savedDubbo = "# SAVED_DUBBO\n";
        settings.setSpringTemplate(savedSpring);
        settings.setDubboTemplate(savedDubbo);

        EdtTestUtil.runInEdtAndWait(() -> {
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            TemplateActionTestSupport.restoreDefaults(root);

            assertEquals(DocViewBundle.message("template.spring.init"),
                    form.getSpringTemplateEditor().getDocument().getText());
            assertEquals(DocViewBundle.message("template.dubbo.init"),
                    form.getDubboTemplateEditor().getDocument().getText());
            assertEquals(savedSpring, settings.getSpringTemplate());
            assertEquals(savedDubbo, settings.getDubboTemplate());
            assertTrue(form.isModified());

            form.disposeIfNeeded();
            TemplateSettingForm reopened = createForm();
            reopened.createCenterPanel();
            assertEquals(savedSpring, reopened.getSpringTemplateEditor().getDocument().getText());
            assertEquals(savedDubbo, reopened.getDubboTemplateEditor().getDocument().getText());

            TemplateActionTestSupport.restoreDefaults(reopened.createCenterPanel());
            reopened.apply();
            assertEquals(DocViewBundle.message("template.spring.init"), settings.getSpringTemplate());
            assertEquals(DocViewBundle.message("template.dubbo.init"), settings.getDubboTemplate());
            assertFalse(reopened.isModified());
        });
    }

    public void testFixedSpringAndDubboExamplesRenderMarkdownWithoutProjectPsi() {
        String spring = TemplatePreviewRenderer.render(project,
                DocViewBundle.message("template.spring.init"), FrameworkEnum.SPRING);
        String dubbo = TemplatePreviewRenderer.render(project,
                DocViewBundle.message("template.dubbo.init"), FrameworkEnum.DUBBO);

        assertTrue(spring, spring.contains("PUT"));
        assertTrue(spring.contains(DocViewBundle.message("template.sample.title")));
        assertTrue(spring.contains("/api/demo/users/{userId}"));
        assertTrue(spring.contains("42"));
        assertTrue(dubbo.contains(DocViewBundle.message("template.sample.title")));
        assertTrue(dubbo.contains("com.example.demo.DemoUserService.updateUser"));
        assertFalse(spring.contains("ERROR"));
        assertFalse(dubbo.contains("ERROR"));
    }

    public void testFixedSampleJsonMatchesRequestAndResponseTablesForBothFrameworks() {
        for (FrameworkEnum framework : List.of(FrameworkEnum.SPRING, FrameworkEnum.DUBBO)) {
            String[] sections = TemplatePreviewRenderer.render(project,
                    "$DocView.requestBody@@$DocView.requestExample@@$DocView.responseParam@@$DocView.responseExample",
                    framework).split("@@");
            assertEquals(4, sections.length);
            assertTrue(sections[0], sections[0].contains("displayName") && sections[0].contains("active"));
            assertTrue(sections[1], sections[1].contains("{\"user\":{\"displayName\":\"Alex\",\"active\":true}}"));
            assertTrue(sections[2], sections[2].contains("userId") && sections[2].contains("displayName"));
            assertTrue(sections[3], sections[3].contains("{\"user\":{\"userId\":42,\"displayName\":\"Alex\"}}"));
        }
    }

    public void testAppliedPrefixesRefreshOpenSpringPreview() throws Exception {
        assertOpenPreviewRefreshesOnTableChanges(false);
    }

    public void testAppliedPrefixesRefreshOpenDubboPreview() throws Exception {
        assertOpenPreviewRefreshesOnTableChanges(true);
    }

    private void assertOpenPreviewRefreshesOnTableChanges(boolean dubbo) throws Exception {
        Settings output = Settings.getInstance(project);
        Boolean oldSeparate = output.getSeparateParam();
        Boolean oldMerge = output.getMergeExport();
        String oldPrefix1 = output.getPrefixSymbol1();
        String oldPrefix2 = output.getPrefixSymbol2();
        CountDownLatch original = new CountDownLatch(1);
        CountDownLatch changed = new CountDownLatch(1);
        CountDownLatch separated = new CountDownLatch(1);
        try {
            output.setSeparateParam(false);
            output.setPrefixSymbol1("");
            output.setPrefixSymbol2("-->");
            settings.setSpringTemplate(DocViewBundle.message("template.spring.init"));
            settings.setDubboTemplate(DocViewBundle.message("template.dubbo.init"));
            EdtTestUtil.runInEdtAndWait(() -> {
                TemplateSettingForm form = createForm();
                JComponent root = form.createCenterPanel();
                component(root, "templateFrameworkTabs", JTabbedPane.class).setSelectedIndex(dubbo ? 1 : 0);
                JLabel status = component(root, "previewStatusLabel", JLabel.class);
                status.addPropertyChangeListener("text", event -> {
                    if (!DocViewBundle.message("template.preview.status.success").equals(event.getNewValue())) return;
                    String markdown = previewEditor(form).getDocument().getText();
                    if (markdown.contains("|-->displayName|")) original.countDown();
                    if (markdown.contains("|>>displayName|")) changed.countDown();
                    if (markdown.contains("|displayName|")) separated.countDown();
                });
                TemplateActionTestSupport.click(root, dubbo ? "template.preview.dubbo" : "template.preview.spring");
            });
            assertTrue("Initial preview must show saved field prefixes", awaitUiUpdate(original));
            TemplateSettingForm form = forms.getFirst();
            EdtTestUtil.runInEdtAndWait(() -> {
                JComponent root = form.createCenterPanel();
                JTabbedPane tabs = component(root, "templateMainTabs", JTabbedPane.class);
                tabs.setSelectedIndex(1);
                JTextComponent prefix = component(root, "prefixSymbol2Field", JTextComponent.class);
                JLabel status = component(root, "previewStatusLabel", JLabel.class);
                prefix.setText("  >>  ");
                assertEquals("-->", output.getPrefixSymbol2());
                assertTrue(previewEditor(form).getDocument().getText().contains("|-->displayName|"));
                form.apply();
                assertEquals(">>", output.getPrefixSymbol2());
                assertEquals(DocViewBundle.message("template.preview.status.loading"), status.getText());
                assertEquals("", previewEditor(form).getDocument().getText());
                assertEquals(1, tabs.getSelectedIndex());
            });
            assertTrue("Apply must refresh the preview with the saved prefix", awaitUiUpdate(changed));
            EdtTestUtil.runInEdtAndWait(() -> {
                JComponent root = form.createCenterPanel();
                assertEquals(1, component(root, "templateMainTabs", JTabbedPane.class).getSelectedIndex());
                String markdown = previewEditor(form).getDocument().getText();
                assertTrue(markdown, markdown.contains(dubbo
                        ? "com.example.demo.DemoUserService.updateUser" : "/api/demo/users/{userId}"));
                assertFalse(markdown.contains("-->displayName"));
                component(root, "prefixSymbol2Field", JTextComponent.class).setText(" >> ");
                JCheckBox merge = component(root, "mergeExportCheckBox", JCheckBox.class);
                merge.setSelected(!merge.isSelected());
                form.apply();
                assertEquals("Merge-only changes must leave the rendered sample alone",
                        markdown, previewEditor(form).getDocument().getText());
                component(root, "separateParamCheckBox", JCheckBox.class).setSelected(true);
                form.apply();
                assertEquals("", previewEditor(form).getDocument().getText());
            });
            assertTrue("Separate tables omit prefixes", awaitUiUpdate(separated));
            EdtTestUtil.runInEdtAndWait(() -> {
                JComponent root = form.createCenterPanel();
                assertEquals(dubbo ? 1 : 0, component(root, "templateFrameworkTabs", JTabbedPane.class).getSelectedIndex());
                assertFalse(form.isModified());
                JLabel status = component(root, "previewStatusLabel", JLabel.class);
                form.reset();
                component(root, "separateParamCheckBox", JCheckBox.class).setSelected(false);
                form.apply();
                assertEquals(DocViewBundle.message("template.preview.status.initial"), status.getText());
                assertFalse("Applying in source mode must not reattach a preview", isDescendant(root, status));
            });
        } finally {
            output.setSeparateParam(oldSeparate);
            output.setMergeExport(oldMerge);
            output.setPrefixSymbol1(oldPrefix1);
            output.setPrefixSymbol2(oldPrefix2);
        }
    }

    public void testOnlyLatestPreviewResultIsDeliveredAndFailuresAreVisible() {
        List<Runnable> backgroundTasks = new ArrayList<>();
        List<Runnable> uiTasks = new ArrayList<>();
        List<TemplatePreviewCoordinator.Result> results = new ArrayList<>();
        TemplatePreviewCoordinator coordinator = new TemplatePreviewCoordinator(
                backgroundTasks::add,
                uiTasks::add,
                (template, type) -> {
                    if ("broken".equals(template)) throw new IllegalArgumentException("line 3, column 2: invalid directive");
                    return template + ":" + type;
                });

        coordinator.requestPreview("older", FrameworkEnum.SPRING, results::add);
        backgroundTasks.get(0).run();
        coordinator.requestPreview("latest", FrameworkEnum.DUBBO, results::add);
        backgroundTasks.get(1).run();
        uiTasks.forEach(Runnable::run);

        assertEquals(1, results.size());
        assertEquals("latest:DUBBO", results.get(0).markdown());
        assertTrue(results.get(0).isSuccess());

        coordinator.requestPreview("broken", FrameworkEnum.SPRING, results::add);
        backgroundTasks.get(backgroundTasks.size() - 1).run();
        uiTasks.get(uiTasks.size() - 1).run();
        assertEquals(2, results.size());
        assertFalse(results.get(1).isSuccess());
        assertEquals(DocViewBundle.message("template.preview.sample.failed"), results.get(1).errorMessage());
        assertNull(results.get(1).syntaxError());

        coordinator.dispose();
    }

    public void testInvalidatedQueuedPreviewDoesNotRenderOrDeliver() {
        List<Runnable> backgroundTasks = new ArrayList<>();
        List<Runnable> uiTasks = new ArrayList<>();
        List<TemplatePreviewCoordinator.Result> results = new ArrayList<>();
        int[] renderCalls = {0};
        TemplatePreviewCoordinator coordinator = new TemplatePreviewCoordinator(
                backgroundTasks::add,
                uiTasks::add,
                (template, framework) -> {
                    renderCalls[0]++;
                    return template;
                });

        coordinator.requestPreview("old draft", FrameworkEnum.SPRING, results::add);
        coordinator.invalidate();
        backgroundTasks.get(0).run();
        uiTasks.forEach(Runnable::run);

        assertEquals("An edited draft must invalidate work before its renderer starts", 0, renderCalls[0]);
        assertTrue("An invalidated preview must not be delivered", results.isEmpty());
        coordinator.dispose();
    }

    public void testOutputExamplesReflectOnlyTheLocalDraftAndFitANarrowSettingsPage() {
        EdtTestUtil.runInEdtAndWait(() -> {
            Settings output = Settings.getInstance(project);
            String savedPrefix = output.getPrefixSymbol2();
            Boolean savedSeparate = output.getSeparateParam();
            Boolean savedMerge = output.getMergeExport();
            TemplateSettingForm form = createForm();
            JComponent root = form.createCenterPanel();
            component(root, "templateMainTabs", JTabbedPane.class).setSelectedIndex(1);
            JPanel panel = component(root, "outputSettingsPanel", JPanel.class);
            JCheckBox separate = component(panel, "separateParamCheckBox", JCheckBox.class);
            JCheckBox merge = component(panel, "mergeExportCheckBox", JCheckBox.class);
            JBTextField fixed = component(panel, "prefixSymbol1Field", JBTextField.class);
            JBTextField level = component(panel, "prefixSymbol2Field", JBTextField.class);
            JTextArea sample = component(panel, "fieldNameSample", JTextArea.class);
            JLabel files = component(panel, "exportFileSample", JLabel.class);
            assertNotNull("A draft field example should be visible alongside the settings", sample);
            assertNotNull(files);
            assertFalse(sample.isEditable());
            assertSame(fixed, component(panel, "prefixSymbol1Label", JLabel.class).getLabelFor());
            assertSame(level, component(panel, "prefixSymbol2Label", JLabel.class).getLabelFor());
            assertNotNull(sample.getAccessibleContext().getAccessibleName());
            String savedExample = sample.getText();
            String savedFiles = files.getText();

            separate.setSelected(false);
            fixed.setText(" : ");
            level.setText(" > ");
            assertEquals("user\n:>address\n:>>city", sample.getText());
            separate.setSelected(true);
            assertEquals(DocViewBundle.message("template.output.fields.separate"), sample.getText());
            assertFalse(sample.getText().contains(":>"));
            assertTrue("Custom templates can still read the prefixes", fixed.isEnabled() && level.isEnabled());
            separate.setSelected(false);
            assertEquals("user\n:>address\n:>>city", sample.getText());
            merge.setSelected(true);
            assertEquals("UsersController.md", files.getText());
            merge.setSelected(false);
            assertTrue(files.getText().contains("findUser.md") && files.getText().contains("updateUser.md"));
            fixed.setText("<html>");
            assertEquals("user\n<html>>address\n<html>>>city", sample.getText());
            panel.setSize(JBUI.scale(510), JBUI.scale(445));
            layoutRecursively(panel);
            assertTrue(fixed.getWidth() > 0 && fixed.getWidth() < panel.getWidth() / 2);
            assertEquals(fixed.getX(), level.getX());
            assertTrue(files.getY() > merge.getY() && merge.getY() > level.getY());
            assertTrue(files.getWidth() >= files.getPreferredSize().width);
            assertTrue(files.getY() + files.getHeight() <= panel.getHeight());
            int normalWidth = panel.getPreferredSize().width;
            level.setText(".".repeat(250));
            layoutRecursively(panel);
            assertEquals("A long prefix must not stretch Settings", normalWidth, panel.getPreferredSize().width);
            JBScrollPane scroll = component(panel, "fieldNameSampleScroll", JBScrollPane.class);
            assertTrue(scroll.getHorizontalScrollBar().isVisible());
            assertEquals(savedPrefix, output.getPrefixSymbol2());
            assertEquals(savedSeparate, output.getSeparateParam());
            assertEquals(savedMerge, output.getMergeExport());
            assertTrue(form.isModified());
            form.reset();
            assertEquals(savedExample, sample.getText());
            assertEquals(savedFiles, files.getText());
            assertFalse(form.isModified());
        });
    }

    public void testTemplatePageAppliesAndResetsOnlyItsOutputSettings() throws Exception {
        Settings output = Settings.getInstance(project);
        Boolean oldSeparate = output.getSeparateParam();
        Boolean oldMerge = output.getMergeExport();
        String oldPrefix1 = output.getPrefixSymbol1();
        String oldPrefix2 = output.getPrefixSymbol2();
        Boolean oldLineMarker = output.getLineMarker();
        Boolean oldTitleComment = output.getTitleClassComment();
        String oldSpring = settings.getSpringTemplate();
        String oldDubbo = settings.getDubboTemplate();
        try {
            output.setSeparateParam(false);
            output.setMergeExport(true);
            output.setPrefixSymbol1("");
            output.setPrefixSymbol2("-->");
            output.setLineMarker(false);
            output.setTitleClassComment(false);

            EdtTestUtil.runInEdtAndWait(() -> {
                TemplateSettingForm form = createForm();
                JComponent root = form.createCenterPanel();
                JTabbedPane workspaces = component(root, "templateMainTabs", JTabbedPane.class);
                JPanel outputPanel = component(root, "outputSettingsPanel", JPanel.class);
                JCheckBox separate = component(root, "separateParamCheckBox", JCheckBox.class);
                JCheckBox merge = component(root, "mergeExportCheckBox", JCheckBox.class);
                JTextComponent prefix1 = component(root, "prefixSymbol1Field", JTextComponent.class);
                JTextComponent prefix2 = component(root, "prefixSymbol2Field", JTextComponent.class);
                assertNotNull(separate);
                assertNotNull(merge);
                assertNotNull(prefix1);
                assertNotNull(prefix2);
                assertTrue(outputPanel.getLayout() instanceof GridBagLayout);
                workspaces.setSelectedIndex(1);
                assertEquals(DocViewBundle.message("template.tab.output"), workspaces.getTitleAt(workspaces.getSelectedIndex()));
                GridBagLayout outputLayout = (GridBagLayout) outputPanel.getLayout();
                GridBagConstraints prefix1Label = outputLayout.getConstraints(
                        component(root, "prefixSymbol1Label", JLabel.class));
                GridBagConstraints prefix1Input = outputLayout.getConstraints(component(root, "prefixSymbol1Field", Component.class));
                GridBagConstraints prefix2Label = outputLayout.getConstraints(
                        component(root, "prefixSymbol2Label", JLabel.class));
                GridBagConstraints prefix2Input = outputLayout.getConstraints(component(root, "prefixSymbol2Field", Component.class));
                assertEquals(prefix1Label.gridy, prefix1Input.gridy);
                assertEquals(prefix2Label.gridy, prefix2Input.gridy);
                assertTrue(prefix1Input.gridx > prefix1Label.gridx);
                assertTrue(prefix2Input.gridx > prefix2Label.gridx);
                assertFalse(separate.isSelected());
                assertTrue(merge.isSelected());
                assertEquals("", prefix1.getText());
                assertEquals("-->", prefix2.getText());

                separate.setSelected(true);
                merge.setSelected(false);
                prefix1.setText("  :  ");
                prefix2.setText("  >>  ");
                assertTrue("Output edits should be visible to Settings Apply", form.isModified());
                form.apply();

                assertEquals(Boolean.TRUE, output.getSeparateParam());
                assertEquals(Boolean.FALSE, output.getMergeExport());
                assertEquals(":", output.getPrefixSymbol1());
                assertEquals(">>", output.getPrefixSymbol2());
                assertFalse("Applying output settings must not change the root page option", output.getLineMarker());
                assertFalse("Applying output settings must not change a generation rule", output.getTitleClassComment());
                assertFalse(form.isModified());

                separate.setSelected(false);
                merge.setSelected(true);
                prefix1.setText("draft-1");
                prefix2.setText("draft-2");
                form.reset();
                assertTrue(separate.isSelected());
                assertFalse(merge.isSelected());
                assertEquals(":", prefix1.getText());
                assertEquals(">>", prefix2.getText());
                assertEquals(Boolean.TRUE, output.getSeparateParam());
                assertEquals(Boolean.FALSE, output.getMergeExport());
                assertEquals(":", output.getPrefixSymbol1());
                assertEquals(">>", output.getPrefixSymbol2());
                assertFalse(form.isModified());

                separate.setSelected(false);
                prefix1.setText("cancelled draft");
                form.disposeIfNeeded();
                TemplateSettingForm reopened = createForm();
                JComponent reopenedRoot = reopened.createCenterPanel();
                assertTrue(component(reopenedRoot, "separateParamCheckBox", JCheckBox.class).isSelected());
                assertEquals(":", component(reopenedRoot, "prefixSymbol1Field", JTextComponent.class).getText());
                assertEquals(">>", component(reopenedRoot, "prefixSymbol2Field", JTextComponent.class).getText());
                assertEquals(oldSpring, settings.getSpringTemplate());
                assertEquals(oldDubbo, settings.getDubboTemplate());
            });
        } finally {
            output.setSeparateParam(oldSeparate);
            output.setMergeExport(oldMerge);
            output.setPrefixSymbol1(oldPrefix1);
            output.setPrefixSymbol2(oldPrefix2);
            output.setLineMarker(oldLineMarker);
            output.setTitleClassComment(oldTitleComment);
        }
    }

    private TemplateSettingForm createForm() {
        TemplateSettingForm form = new TemplateSettingForm(project);
        forms.add(form);
        return form;
    }

    private EditorEx editorForComponent(JComponent component) {
        for (Editor editor : EditorFactory.getInstance().getAllEditors()) {
            if (editor.getComponent() == component) {
                assertTrue("The preview editor should be read-only", editor.isViewer());
                return (EditorEx) editor;
            }
        }
        throw new AssertionError("No editor is registered for the preview component");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Component renderSelectedVariable(JList<?> list) {
        ListCellRenderer renderer = list.getCellRenderer();
        return renderer.getListCellRendererComponent((JList) list, list.getSelectedValue(),
                list.getSelectedIndex(), true, false);
    }

    private static <T extends Component> T component(Container root, String name, Class<T> type) {
        if (name.equals(root.getName()) && type.isInstance(root)) return type.cast(root);
        for (Component child : root.getComponents()) {
            if (child.getName() != null && name.equals(child.getName()) && type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container container) {
                T found = component(container, name, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isDescendant(Component root, Component target) {
        if (root == target) return true;
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                if (child == target) return true;
                if (child instanceof Container nested && isDescendant(nested, target)) return true;
            }
        }
        return false;
    }

    private static void layoutRecursively(Container container) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (child instanceof Container nested) {
                layoutRecursively(nested);
            }
        }
    }
}
