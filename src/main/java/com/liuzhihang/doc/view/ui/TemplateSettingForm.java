package com.liuzhihang.doc.view.ui;

import com.intellij.ide.highlighter.HighlighterFactory;
import com.intellij.openapi.application.ReadAction;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.ActionButtonComponent;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.DumbAwareToggleAction;
import com.intellij.openapi.ui.Messages;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import com.intellij.ui.jcef.JBCefApp;
import org.intellij.plugins.markdown.ui.preview.MarkdownHtmlPanel;
import org.intellij.plugins.markdown.ui.preview.MarkdownHtmlPanelProvider;
import org.intellij.plugins.markdown.settings.MarkdownSettings;
import com.liuzhihang.doc.view.utils.MarkdownPreviewHtml;
import java.awt.CardLayout;
import java.util.IdentityHashMap;
import java.util.Map;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.colors.EditorColorsManager;
import com.intellij.openapi.editor.ScrollType;
import com.intellij.openapi.editor.ex.EditorEx;
import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.fileTypes.FileTypeManager;
import com.intellij.openapi.options.ConfigurationException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.ContextHelpLabel;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.IdeBorderFactory;
import com.intellij.ui.TitledSeparator;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.OnePixelSplitter;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.utils.EditorUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JCheckBox;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.KeyboardFocusManager;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Project template editor with variable help and fixed-example Markdown previews. */
public final class TemplateSettingForm extends DialogWrapper {

    private static final List<TemplateVariable> TEMPLATE_VARIABLES = List.of(
            variable("name"), variable("classDesc"), variable("desc"), variable("since"), variable("version"),
            variable("path"), variable("method"),
            variable("requestHeader"), variable("requestParam"), variable("requestBody"),
            variable("requestExample"), variable("responseParam"), variable("responseExample"),
            variable("type"), variable("requestHeaderDataList"), variable("requestParamDataList"),
            variable("requestBodyDataList"), variable("responseParamDataList"));

    private final Project project;
    private final TemplatePreviewCoordinator previewCoordinator;
    private final Disposable documentListenerLifetime = Disposer.newDisposable("Doc View template listeners");

    private JPanel rootPanel;
    private JTabbedPane templateTabledPane;
    private JTabbedPane workspaceTabs;
    private JPanel editorContentPanel;
    private JPanel variablesPanel;
    private JBSplitter variableSplitter;
    private JPanel previewPanel;
    private EditorEx springTemplateEditor;
    private EditorEx dubboTemplateEditor;
    private EditorEx previewEditor;
    private JBTextField variableSearchField;
    private JList<TemplateVariable> variableList;
    private DefaultListModel<TemplateVariable> variableModel;
    private JTextArea variableDescriptionArea;
    private JButton insertVariableButton;
    private JLabel previewStatusLabel;
    private JButton locateTemplateError;
    private TemplateSyntaxError previewSyntaxError;
    private JCheckBox separateParamCheckBox;
    private JCheckBox mergeExportCheckBox;
    private JBTextField prefix1Field;
    private JBTextField prefix2Field;
    private com.intellij.openapi.editor.event.DocumentListener templateChangeListener;
    private boolean suppressPreviewInvalidation;
    private boolean variablesVisible;
    private MarkdownHtmlPanel htmlPreview;
    private EditorEx activePreviewEditor;
    private final Map<EditorEx, JPanel> templateContents = new IdentityHashMap<>();
    private final Map<EditorEx, ActionToolbar> templateActions = new IdentityHashMap<>();

    public TemplateSettingForm(@NotNull Project project) {
        super(project, true);
        this.project = project;
        this.previewCoordinator = new TemplatePreviewCoordinator(
                AppExecutorUtil.getAppExecutorService(),
                action -> ApplicationManager.getApplication().invokeLater(action, ModalityState.any()),
                (template, framework) -> {
                    if (project.isDisposed()) return "";
                    return TemplatePreviewRenderer.render(project, template, framework);
                }, markdown -> ReadAction.computeBlocking(() -> project.isDisposed() ? "" : MarkdownPreviewHtml.render(project, markdown)));
        init();
    }

    @Nullable
    @Override
    public JComponent createCenterPanel() {
        if (rootPanel == null) buildUi();
        return rootPanel;
    }

    public void selectWorkspace(boolean output) {
        workspaceTabs.setSelectedIndex(output ? 1 : 0);
    }

    /** Velocity reports one-based positions and can point just past the end of an incomplete template. */
    public void selectTemplateError(FrameworkEnum framework, int line, int column) {
        selectWorkspace(false);
        boolean dubbo = framework == FrameworkEnum.DUBBO;
        templateTabledPane.setSelectedIndex(dubbo ? 1 : 0);
        showTemplateEditor();
        EditorEx editor = dubbo ? dubboTemplateEditor : springTemplateEditor;
        Document document = editor.getDocument();
        if (line > 0 && column > 0 && document.getTextLength() > 0) {
            int row = Math.min(line, document.getLineCount()) - 1;
            int start = document.getLineStartOffset(row);
            int end = document.getLineEndOffset(row);
            editor.getCaretModel().moveToOffset(start + Math.min(column - 1, end - start));
            editor.getScrollingModel().scrollToCaret(ScrollType.MAKE_VISIBLE);
        }
        editor.getContentComponent().requestFocusInWindow();
    }

    private void buildUi() {
        rootPanel = new JPanel(new BorderLayout(JBUI.scale(0), JBUI.scale(6)));
        rootPanel.setBorder(JBUI.Borders.empty(8, 12));

        JPanel header = new JPanel(new GridBagLayout());
        header.setName("templateSettingsHeader");
        JTextArea summary = wrappedHint(DocViewBundle.message("template.settings.summary"), "templateSettingsSummary");
        GridBagConstraints summaryConstraints = new GridBagConstraints();
        summaryConstraints.gridx = 0;
        summaryConstraints.gridy = 0;
        summaryConstraints.weightx = 1;
        summaryConstraints.fill = GridBagConstraints.HORIZONTAL;
        summaryConstraints.anchor = GridBagConstraints.LINE_START;
        summaryConstraints.insets = new Insets(0, 0, 0, JBUI.scale(6));
        header.add(summary, summaryConstraints);

        ContextHelpLabel helpLabel = SettingsGuideHelp.create(project, "templateHelpLabel",
                "template.help.description", "template.help.open", "/docs/user-guide/templates.md");
        GridBagConstraints helpConstraints = new GridBagConstraints();
        helpConstraints.gridx = 1;
        helpConstraints.gridy = 0;
        helpConstraints.weightx = 0;
        helpConstraints.anchor = GridBagConstraints.CENTER;
        header.add(helpLabel, helpConstraints);
        rootPanel.add(header, BorderLayout.NORTH);

        FileType markdown = FileTypeManager.getInstance().getFileTypeByExtension("md");
        TemplateSettings settings = TemplateSettings.getInstance(project);
        springTemplateEditor = createEditor(settings.getSpringTemplate(), markdown, false);
        dubboTemplateEditor = createEditor(settings.getDubboTemplate(), markdown, false);
        previewEditor = createEditor("", markdown, true);

        templateTabledPane = new JTabbedPane();
        templateTabledPane.setName("templateFrameworkTabs");
        templateTabledPane.addTab("Spring", templatePanel(springTemplateEditor, FrameworkEnum.SPRING));
        templateTabledPane.addTab("Dubbo", templatePanel(dubboTemplateEditor, FrameworkEnum.DUBBO));
        templateTabledPane.addChangeListener(event -> {
            showTemplateEditor();
            updateInsertButton();
        });
        templateTabledPane.setBorder(JBUI.Borders.empty(4, 0, 0, 0));

        variablesPanel = createVariablesPanel();
        editorContentPanel = new JPanel(new BorderLayout());
        editorContentPanel.add(templateTabledPane, BorderLayout.CENTER);
        editorContentPanel.setPreferredSize(new Dimension(JBUI.scale(900), JBUI.scale(450)));

        JPanel editorPage = new JPanel(new BorderLayout(JBUI.scale(0), JBUI.scale(4)));
        editorPage.add(editorContentPanel, BorderLayout.CENTER);

        previewPanel = new JPanel(new BorderLayout(JBUI.scale(4), JBUI.scale(4)));
        previewPanel.setName("templatePreviewPage");
        JPanel previewHeader = new JPanel(new BorderLayout(JBUI.scale(8), 0));
        previewHeader.add(new JBLabel(DocViewBundle.message("template.preview.output")), BorderLayout.WEST);
        previewStatusLabel = new JBLabel(DocViewBundle.message("template.preview.status.initial"));
        previewStatusLabel.setName("previewStatusLabel");
        previewHeader.add(previewStatusLabel, BorderLayout.CENTER);
        locateTemplateError = new JButton(DocViewBundle.message("template.syntax.locate"));
        locateTemplateError.setName("locateTemplateError");
        locateTemplateError.setVisible(false);
        locateTemplateError.addActionListener(event -> {
            TemplateSyntaxError error = previewSyntaxError;
            if (error != null) selectTemplateError(error.framework(), error.line(), error.column());
        });
        previewHeader.add(locateTemplateError, BorderLayout.EAST);
        previewPanel.add(previewHeader, BorderLayout.NORTH);
        previewPanel.add(previewEditor.getComponent(), BorderLayout.CENTER);
        if (JBCefApp.isSupported()) {
            htmlPreview = MarkdownHtmlPanelProvider.createFromInfo(MarkdownSettings.getDefaultProviderInfo()).createHtmlPanel();
            previewPanel.remove(previewEditor.getComponent());
            previewPanel.add(htmlPreview.getComponent(), BorderLayout.CENTER);
        }
        previewPanel.setBorder(BorderFactory.createEmptyBorder(JBUI.scale(4), 0, 0, 0));

        JPanel firstContent = templateContents.get(springTemplateEditor);
        firstContent.add(previewPanel, "preview");
        ((CardLayout) firstContent.getLayout()).show(firstContent, "editor");
        workspaceTabs = new JTabbedPane();
        workspaceTabs.setName("templateMainTabs");
        workspaceTabs.addTab(DocViewBundle.message("template.tab.editor"), editorPage);
        workspaceTabs.addTab(DocViewBundle.message("template.tab.output"), createOutputSettingsPanel());
        workspaceTabs.setSelectedIndex(0);
        rootPanel.add(workspaceTabs, BorderLayout.CENTER);
        watchTemplateChanges();
        updateInsertButton();
    }

    private JPanel createOutputSettingsPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setName("outputSettingsPanel");
        panel.setBorder(JBUI.Borders.emptyTop(6));
        addOutputRow(panel, new TitledSeparator(DocViewBundle.message("template.output.settings")), 0);

        separateParamCheckBox = new JCheckBox(DocViewBundle.message("settings.doc.setting.param.separate"));
        separateParamCheckBox.setName("separateParamCheckBox");
        separateParamCheckBox.setToolTipText(DocViewBundle.message("settings.doc.setting.param.separate.tip"));
        addOutputRow(panel, separateParamCheckBox, 1);

        JLabel prefix1Label = new JBLabel(DocViewBundle.message("settings.doc.prefix.symbol1"));
        prefix1Label.setName("prefixSymbol1Label");
        prefix1Field = new JBTextField(12);
        prefix1Field.setName("prefixSymbol1Field");
        prefix1Field.setToolTipText(DocViewBundle.message("settings.doc.prefix.symbol.tip1"));
        prefix1Label.setLabelFor(prefix1Field);
        addOutputRow(panel, prefix1Label, prefix1Field, 2);

        JLabel prefix2Label = new JBLabel(DocViewBundle.message("settings.doc.prefix.symbol2"));
        prefix2Label.setName("prefixSymbol2Label");
        prefix2Field = new JBTextField(12);
        prefix2Field.setName("prefixSymbol2Field");
        prefix2Field.setToolTipText(DocViewBundle.message("settings.doc.prefix.symbol.tip2"));
        prefix2Label.setLabelFor(prefix2Field);
        addOutputRow(panel, prefix2Label, prefix2Field, 3);
        addFieldNameSample(panel);

        addOutputRow(panel, new TitledSeparator(DocViewBundle.message("template.output.batch")), 6);
        mergeExportCheckBox = new JCheckBox(DocViewBundle.message("settings.doc.export.merge"));
        mergeExportCheckBox.setName("mergeExportCheckBox");
        mergeExportCheckBox.setToolTipText(DocViewBundle.message("settings.doc.export.merge.tip"));
        addOutputRow(panel, mergeExportCheckBox, 7);

        JLabel files = new JBLabel();
        files.setName("exportFileSample");
        JLabel filesLabel = new JBLabel(DocViewBundle.message("template.output.files"));
        filesLabel.setLabelFor(files);
        addOutputRow(panel, filesLabel, files, 8);
        addOutputRow(panel, wrappedHint(DocViewBundle.message("template.output.files.hint"), "exportFileHint"), 9);

        resetOutputSettings(Settings.getInstance(project));
        files.setText(exportFileSample());
        mergeExportCheckBox.addItemListener(event -> files.setText(exportFileSample()));

        GridBagConstraints filler = new GridBagConstraints();
        filler.gridy = 10;
        filler.weighty = 1;
        panel.add(Box.createVerticalGlue(), filler);
        return panel;
    }

    private String exportFileSample() {
        return mergeExportCheckBox.isSelected() ? "UsersController.md" : "findUser.md  ·  updateUser.md";
    }

    private void addFieldNameSample(JPanel panel) {
        JLabel label = new JBLabel(DocViewBundle.message("template.output.fields"));
        JBTextArea sample = new JBTextArea();
        sample.setName("fieldNameSample");
        sample.setEditable(false);
        sample.setRows(3);
        sample.setColumns(20);
        sample.setFont(new Font(Font.MONOSPACED, Font.PLAIN, label.getFont().getSize()));
        sample.setBorder(JBUI.Borders.empty(5, 8));
        sample.getAccessibleContext().setAccessibleName(label.getText());
        label.setLabelFor(sample);
        JBScrollPane scroll = new JBScrollPane(sample);
        scroll.setName("fieldNameSampleScroll");
        scroll.setBorder(JBUI.Borders.empty());
        addOutputRow(panel, label, scroll, 4);

        JBTextArea hint = wrappedHint("", "fieldNameHint");
        addOutputRow(panel, hint, 5);
        Runnable update = () -> {
            String fixed = prefix1Field.getText().trim();
            String level = prefix2Field.getText().trim();
            boolean separate = separateParamCheckBox.isSelected();
            sample.setText(separate ? DocViewBundle.message("template.output.fields.separate")
                    : "user\n" + fixed + level + "address\n" + fixed + level + level + "city");
            sample.setCaretPosition(0);
            hint.setText(DocViewBundle.message(separate
                    ? "template.output.fields.separate.hint" : "template.output.fields.hint"));
        };
        DocumentAdapter prefixes = new DocumentAdapter() {
            @Override
            protected void textChanged(@NotNull DocumentEvent event) {
                update.run();
            }
        };
        prefix1Field.getDocument().addDocumentListener(prefixes);
        prefix2Field.getDocument().addDocumentListener(prefixes);
        separateParamCheckBox.addItemListener(event -> update.run());
        update.run();
    }

    private static void addOutputRow(JPanel panel, JComponent component, int row) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.gridwidth = 2;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.anchor = GridBagConstraints.LINE_START;
        constraints.insets = JBUI.insets(4, 8);
        panel.add(component, constraints);
    }

    private static void addOutputRow(JPanel panel, JLabel label, JComponent field, int row) {
        GridBagConstraints cell = new GridBagConstraints();
        cell.gridx = 0;
        cell.gridy = row;
        cell.anchor = field instanceof JBScrollPane ? GridBagConstraints.FIRST_LINE_START : GridBagConstraints.LINE_START;
        cell.insets = JBUI.insets(4, 8, 4, 12);
        panel.add(label, cell);

        cell.gridx = 1;
        cell.weightx = 1;
        cell.fill = field instanceof JBTextField ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        cell.insets = JBUI.insets(4, 0, 4, 8);
        panel.add(field, cell);
    }

    private void setVariablesVisible(boolean visible) {
        if (variablesVisible == visible || editorContentPanel == null) return;
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        boolean restoreToolbarFocus = focusOwner instanceof ActionButtonComponent;
        variablesVisible = visible;
        editorContentPanel.removeAll();
        if (visible) {
            templateTabledPane.setMinimumSize(new Dimension(JBUI.scale(360), 0));
            variablesPanel.setMinimumSize(new Dimension(JBUI.scale(240), 0));
            variableSplitter = new OnePixelSplitter(false, 0.75f);
            variableSplitter.setName("templateVariableSplitter");
            variableSplitter.setHonorComponentsMinimumSize(true);
            variableSplitter.setFirstComponent(templateTabledPane);
            variableSplitter.setSecondComponent(variablesPanel);
            variableSplitter.setBorder(JBUI.Borders.empty());
            editorContentPanel.add(variableSplitter, BorderLayout.CENTER);
        } else {
            variableSplitter = null;
            templateTabledPane.setMinimumSize(new Dimension(0, 0));
            editorContentPanel.add(templateTabledPane, BorderLayout.CENTER);
        }
        refreshTemplateActions();
        editorContentPanel.revalidate();
        editorContentPanel.repaint();
        if (restoreToolbarFocus && focusOwner.isShowing()) focusOwner.requestFocusInWindow();
    }

    private void resetOutputSettings(Settings settings) {
        separateParamCheckBox.setSelected(Boolean.TRUE.equals(settings.getSeparateParam()));
        mergeExportCheckBox.setSelected(Boolean.TRUE.equals(settings.getMergeExport()));
        prefix1Field.setText(trimToEmpty(settings.getPrefixSymbol1()));
        prefix2Field.setText(trimToEmpty(settings.getPrefixSymbol2()));
    }

    private JPanel templatePanel(EditorEx editor, FrameworkEnum framework) {
        JPanel panel = new JPanel(new BorderLayout(JBUI.scale(4), JBUI.scale(4)));
        String frameworkName = framework == FrameworkEnum.SPRING ? "Spring" : "Dubbo";
        panel.setName("templatePanel" + frameworkName);
        JPanel controls = new JPanel(new BorderLayout(0, JBUI.scale(4)));
        controls.setName("templatePreviewControls" + frameworkName);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setName("previewActions" + frameworkName);
        ActionToolbar toolbar = createTemplateToolbar(editor, framework, panel);
        toolbar.getComponent().setName("templateActions" + frameworkName);
        templateActions.put(editor, toolbar);
        actions.add(toolbar.getComponent());
        controls.add(actions, BorderLayout.EAST);
        JBTextArea fixedSampleHelp = wrappedHint(DocViewBundle.message("template.preview.fixed.sample"),
                "fixedSampleHelp" + frameworkName);
        fixedSampleHelp.setRows(1);
        controls.add(fixedSampleHelp, BorderLayout.CENTER);
        panel.add(controls, BorderLayout.NORTH);
        JPanel content = new JPanel(new CardLayout());
        content.setName("templateContent" + frameworkName);
        content.add(editor.getComponent(), "editor");
        templateContents.put(editor, content);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private ActionToolbar createTemplateToolbar(EditorEx editor, FrameworkEnum framework, JPanel target) {
        String previewText = DocViewBundle.message(framework == FrameworkEnum.SPRING
                ? "template.preview.spring" : "template.preview.dubbo");
        DefaultActionGroup actions = new DefaultActionGroup();
        actions.add(new DumbAwareToggleAction(previewText, previewText, AllIcons.Actions.Preview) {
            @Override public boolean isSelected(@NotNull AnActionEvent event) { return activePreviewEditor == editor; }
            @Override public void setSelected(@NotNull AnActionEvent event, boolean state) {
                if (state) showPreview(editor); else showTemplateEditor();
            }
            @Override public void update(@NotNull AnActionEvent event) {
                super.update(event);
                String text = activePreviewEditor == editor ? DocViewBundle.message("template.preview.edit") : previewText;
                event.getPresentation().setText(text);
                event.getPresentation().setDescription(text);
                event.getPresentation().setIcon(activePreviewEditor == editor ? AllIcons.Actions.Edit : AllIcons.Actions.Preview);
            }
            @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.EDT; }
        });
        actions.add(new DumbAwareToggleAction(DocViewBundle.message("template.variables.show"),
                DocViewBundle.message("template.variables.show"), AllIcons.Nodes.Variable) {
            @Override public boolean isSelected(@NotNull AnActionEvent event) { return variablesVisible; }
            @Override public void setSelected(@NotNull AnActionEvent event, boolean state) { setVariablesVisible(state); }
            @Override public void update(@NotNull AnActionEvent event) {
                super.update(event);
                String text = DocViewBundle.message(variablesVisible ? "template.variables.hide" : "template.variables.show");
                event.getPresentation().setText(text);
                event.getPresentation().setDescription(text);
            }
            @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.EDT; }
        });
        DefaultActionGroup more = new DefaultActionGroup(DocViewBundle.message("template.actions.more"), true);
        more.getTemplatePresentation().setDescription(DocViewBundle.message("template.actions.more"));
        more.getTemplatePresentation().setIcon(AllIcons.Actions.More);
        more.add(restoreAction(false));
        more.add(restoreAction(true));
        actions.add(more);
        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("DocViewTemplateActions", actions, true);
        toolbar.setTargetComponent(target);
        toolbar.setMinimumButtonSize(JBUI.size(26));
        toolbar.setReservePlaceAutoPopupIcon(false);
        toolbar.getComponent().setBorder(JBUI.Borders.empty());
        toolbar.getComponent().addContainerListener(new ContainerAdapter() {
            @Override public void componentAdded(ContainerEvent event) {
                if (event.getChild() instanceof ActionButtonComponent) event.getChild().setFocusable(true);
            }
        });
        return toolbar;
    }

    private void refreshTemplateActions() {
        templateActions.values().stream()
                .filter(toolbar -> toolbar.getComponent().isShowing())
                .forEach(ActionToolbar::updateActionsAsync);
    }

    private static JBTextArea wrappedHint(String text, String name) {
        JBTextArea help = new JBTextArea(text);
        help.setName(name);
        help.setEditable(false);
        help.setFocusable(false);
        help.setOpaque(false);
        help.setLineWrap(true);
        help.setWrapStyleWord(true);
        help.setRows(2);
        help.setFont(JBUI.Fonts.smallFont());
        help.setForeground(UIUtil.getContextHelpForeground());
        help.setBorder(JBUI.Borders.empty(2, 0, 0, 0));
        return help;
    }

    private void watchTemplateChanges() {
        templateChangeListener = new com.intellij.openapi.editor.event.DocumentListener() {
            @Override
            public void documentChanged(com.intellij.openapi.editor.event.DocumentEvent event) {
                invalidatePreviewForDraftChange();
            }
        };
        springTemplateEditor.getDocument().addDocumentListener(templateChangeListener, documentListenerLifetime);
        dubboTemplateEditor.getDocument().addDocumentListener(templateChangeListener, documentListenerLifetime);
    }

    private void invalidatePreviewForDraftChange() {
        if (suppressPreviewInvalidation) return;
        clearSyntaxError();
        long invalidation = previewCoordinator.invalidate();
        ApplicationManager.getApplication().invokeLater(() -> {
            if (!previewCoordinator.isCurrent(invalidation) || isDisposed() || project.isDisposed()
                    || previewEditor == null || previewStatusLabel == null) {
                return;
            }
            setPreviewText("");
            previewStatusLabel.setText(DocViewBundle.message("template.preview.status.stale"));
        }, ModalityState.any());
    }

    private JPanel createVariablesPanel() {
        JPanel panel = new JPanel(new BorderLayout(JBUI.scale(4), JBUI.scale(4)));
        panel.setBorder(IdeBorderFactory.createTitledBorder(DocViewBundle.message("template.variables.title")));
        variableSearchField = new JBTextField();
        variableSearchField.setName("variableSearchField");
        variableSearchField.getEmptyText().setText(DocViewBundle.message("template.variables.search"));
        variableSearchField.getAccessibleContext().setAccessibleName(
                DocViewBundle.message("template.variables.search.accessible"));
        variableModel = new DefaultListModel<>();
        variableList = new JList<>(variableModel);
        variableList.setName("variableList");
        variableList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        variableList.setCellRenderer((list, value, index, selected, focused) -> {
            JPanel row = new JPanel(new GridLayout(2, 1));
            row.setName("templateVariableRow");
            row.setOpaque(true);
            row.setBorder(JBUI.Borders.empty(3, 6));
            row.setToolTipText(value.expression() + " — " + value.displayName());

            JLabel propertyName = new JBLabel(variablePropertyName(value));
            propertyName.setName("templateVariablePropertyName");
            JLabel displayName = new JBLabel(value.displayName());
            displayName.setName("templateVariableDisplayName");
            propertyName.setFont(list.getFont().deriveFont(java.awt.Font.BOLD));
            displayName.setFont(list.getFont());
            row.add(propertyName);
            row.add(displayName);

            Color background = selected ? list.getSelectionBackground() : list.getBackground();
            Color foreground = selected ? list.getSelectionForeground() : list.getForeground();
            row.setBackground(background);
            propertyName.setForeground(foreground);
            displayName.setForeground(selected ? foreground : UIUtil.getContextHelpForeground());
            return row;
        });
        variableList.addListSelectionListener(event -> {
            updateInsertButton();
            updateVariableDescription();
        });
        variableSearchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                filterVariables();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                filterVariables();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                filterVariables();
            }
        });

        insertVariableButton = new JButton(DocViewBundle.message("template.variables.insert"));
        insertVariableButton.setName("insertVariableButton");
        insertVariableButton.addActionListener(event -> insertSelectedVariable());

        JPanel searchActions = new JPanel(new BorderLayout(JBUI.scale(4), 0));
        searchActions.add(variableSearchField, BorderLayout.CENTER);
        searchActions.add(insertVariableButton, BorderLayout.EAST);
        panel.add(searchActions, BorderLayout.NORTH);
        panel.add(new JBScrollPane(variableList), BorderLayout.CENTER);

        variableDescriptionArea = new JTextArea(6, 20);
        variableDescriptionArea.setName("variableDescription");
        variableDescriptionArea.setEditable(false);
        variableDescriptionArea.setLineWrap(true);
        variableDescriptionArea.setWrapStyleWord(true);
        variableDescriptionArea.setOpaque(false);
        variableDescriptionArea.setBorder(JBUI.Borders.empty(2, 4));
        variableDescriptionArea.getAccessibleContext().setAccessibleName(
                DocViewBundle.message("template.variables.description.accessible"));
        JBScrollPane descriptionScroll = new JBScrollPane(variableDescriptionArea);
        descriptionScroll.setName("variableDescriptionScroll");
        descriptionScroll.setVerticalScrollBarPolicy(JBScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED);
        descriptionScroll.setHorizontalScrollBarPolicy(JBScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        descriptionScroll.setPreferredSize(new Dimension(JBUI.scale(120), JBUI.scale(120)));
        descriptionScroll.setBorder(JBUI.Borders.empty());
        JPanel details = new JPanel(new BorderLayout(JBUI.scale(4), JBUI.scale(2)));
        details.setBorder(IdeBorderFactory.createTitledBorder(
                DocViewBundle.message("template.variables.description.title")));
        details.add(descriptionScroll, BorderLayout.CENTER);
        JBLabel hint = new JBLabel(DocViewBundle.message("template.variables.hint"));
        hint.setName("templateVariableHint");
        hint.setToolTipText(DocViewBundle.message("template.variables.hint.tooltip"));
        details.add(hint, BorderLayout.SOUTH);
        panel.add(details, BorderLayout.SOUTH);
        filterVariables();
        return panel;
    }

    private void updateVariableDescription() {
        if (variableDescriptionArea == null || variableList == null) return;
        TemplateVariable variable = variableList.getSelectedValue();
        variableDescriptionArea.setText(variable == null ? ""
                : variable.expression() + "\n" + variable.displayName() + "\n" + variable.description());
        variableDescriptionArea.setCaretPosition(0);
    }

    private static String variablePropertyName(TemplateVariable variable) {
        String expression = variable.expression();
        String prefix = "${DocView.";
        if (expression.startsWith(prefix) && expression.endsWith("}")) {
            return expression.substring(prefix.length(), expression.length() - 1);
        }
        return expression;
    }

    private EditorEx createEditor(String text, FileType fileType, boolean viewer) {
        Document document = EditorFactory.getInstance().createDocument(text);
        EditorEx editor = (EditorEx) EditorFactory.getInstance().createEditor(document, project, fileType, viewer);
        EditorUtils.renderMarkdownEditor(editor);
        editor.setHighlighter(HighlighterFactory.createHighlighter(
                fileType, EditorColorsManager.getInstance().getGlobalScheme(), project));
        if (!viewer) TemplateSyntaxHighlighting.install(editor, documentListenerLifetime);
        return editor;
    }

    private void filterVariables() {
        if (variableModel == null) return;
        String query = variableSearchField.getText().trim().toLowerCase(Locale.ROOT);
        variableModel.clear();
        for (TemplateVariable variable : TEMPLATE_VARIABLES) {
            String searchable = (variable.expression() + " " + variable.displayName() + " " + variable.description())
                    .toLowerCase(Locale.ROOT);
            if (query.isEmpty() || searchable.contains(query)) variableModel.addElement(variable);
        }
        if (!variableModel.isEmpty()) variableList.setSelectedIndex(0);
        updateInsertButton();
    }

    private void updateInsertButton() {
        if (insertVariableButton != null && variableList != null) {
            insertVariableButton.setEnabled(variableList.getSelectedValue() != null);
        }
    }

    private void insertSelectedVariable() {
        TemplateVariable variable = variableList.getSelectedValue();
        if (variable == null) return;
        showTemplateEditor();
        EditorEx editor = selectedTemplateEditor();
        boolean selected = editor.getSelectionModel().hasSelection();
        int start = selected ? editor.getSelectionModel().getSelectionStart() : editor.getCaretModel().getOffset();
        int end = selected ? editor.getSelectionModel().getSelectionEnd() : start;
        WriteCommandAction.runWriteCommandAction(project, () ->
                editor.getDocument().replaceString(start, end, variable.expression()));
        editor.getCaretModel().moveToOffset(start + variable.expression().length());
        editor.getContentComponent().requestFocusInWindow();
    }

    private EditorEx selectedTemplateEditor() {
        return templateTabledPane.getSelectedIndex() == 1 ? dubboTemplateEditor : springTemplateEditor;
    }

    private DumbAwareAction restoreAction(boolean all) {
        String title = DocViewBundle.message(all ? "template.restore.defaults" : "template.restore.current");
        String help = DocViewBundle.message(all ? "template.restore.defaults.help" : "template.restore.current.help");
        return new DumbAwareAction(title, help, AllIcons.Actions.Rollback) {
            @Override public void actionPerformed(@NotNull AnActionEvent event) {
                EditorEx current = selectedTemplateEditor();
                String message = all ? DocViewBundle.message("template.restore.confirm.message")
                        : DocViewBundle.message("template.restore.current.confirm",
                        current == springTemplateEditor ? "Spring" : "Dubbo");
                if (Messages.showOkCancelDialog(project, message, title, DocViewBundle.message("template.restore.confirm.action"),
                        Messages.getCancelButton(), Messages.getQuestionIcon()) != Messages.OK) return;
                showTemplateEditor();
                WriteCommandAction.runWriteCommandAction(project, () -> {
                    if (all || current == springTemplateEditor) {
                        springTemplateEditor.getDocument().setText(DocViewBundle.message("template.spring.init"));
                    }
                    if (all || current == dubboTemplateEditor) {
                        dubboTemplateEditor.getDocument().setText(DocViewBundle.message("template.dubbo.init"));
                    }
                });
            }
            @Override public @NotNull ActionUpdateThread getActionUpdateThread() { return ActionUpdateThread.EDT; }
        };
    }

    private void showPreview(EditorEx editor) {
        if (isDisposed() || project.isDisposed()) return;
        showTemplateEditor();
        activePreviewEditor = editor;
        JPanel content = templateContents.get(editor);
        content.add(previewPanel, "preview");
        ((CardLayout) content.getLayout()).show(content, "preview");
        refreshTemplateActions();
        content.revalidate();
        content.repaint();
        refreshActivePreview();
    }

    private void refreshActivePreview() {
        EditorEx editor = activePreviewEditor;
        if (editor == null || isDisposed() || project.isDisposed()) return;
        FrameworkEnum framework = editor == dubboTemplateEditor ? FrameworkEnum.DUBBO : FrameworkEnum.SPRING;
        clearSyntaxError();
        setPreviewText("");
        previewStatusLabel.setText(DocViewBundle.message("template.preview.status.loading"));
        previewCoordinator.requestPreview(documentText(editor), framework, result -> {
            if (isDisposed()) return;
            if (!result.isSuccess()) {
                setPreviewText("");
                previewSyntaxError = result.syntaxError();
                locateTemplateError.setVisible(previewSyntaxError != null);
                previewStatusLabel.setText(result.errorMessage());
            } else if (result.markdown().isEmpty()) {
                setPreviewText("");
                previewStatusLabel.setText(DocViewBundle.message("template.preview.status.empty"));
            } else {
                setPreviewText(result.markdown());
                if (htmlPreview != null) htmlPreview.setHtml(result.html(), 0);
                previewStatusLabel.setText(DocViewBundle.message("template.preview.status.success"));
            }
        });
    }

    private void clearSyntaxError() {
        previewSyntaxError = null;
        locateTemplateError.setVisible(false);
    }

    private void showTemplateEditor() {
        previewCoordinator.invalidate();
        if (activePreviewEditor == null) return;
        clearSyntaxError();
        EditorEx editor = activePreviewEditor;
        JPanel content = templateContents.get(editor);
        ((CardLayout) content.getLayout()).show(content, "editor");
        content.remove(previewPanel);
        activePreviewEditor = null;
        refreshTemplateActions();
        content.revalidate();
        content.repaint();
    }

    private void setPreviewText(String text) {
        if (previewEditor == null || project.isDisposed()) return;
        WriteCommandAction.runWriteCommandAction(project, () -> previewEditor.getDocument().setText(text));
        if (htmlPreview != null && text.isEmpty()) htmlPreview.setHtml("<body md-src-pos=\"0..0\"><p md-src-pos=\"0..0\"></p></body>", 0);
    }

    private static String documentText(EditorEx editor) {
        return editor.getDocument().getImmutableCharSequence().toString();
    }

    @NotNull
    public static List<TemplateVariable> getTemplateVariables() {
        return TEMPLATE_VARIABLES;
    }

    private static TemplateVariable variable(String property) {
        return new TemplateVariable("${DocView." + property + "}",
                DocViewBundle.message("template.variable." + property),
                DocViewBundle.message("template.variable." + property + ".description"));
    }

    public boolean isModified() {
        if (springTemplateEditor == null || dubboTemplateEditor == null || separateParamCheckBox == null
                || mergeExportCheckBox == null || prefix1Field == null || prefix2Field == null) return false;
        TemplateSettings settings = TemplateSettings.getInstance(project);
        Settings outputSettings = Settings.getInstance(project);
        return !settings.getSpringTemplate().equals(documentText(springTemplateEditor))
                || !settings.getDubboTemplate().equals(documentText(dubboTemplateEditor))
                || mergeExportCheckBox.isSelected() != Boolean.TRUE.equals(outputSettings.getMergeExport())
                || tableOptionsModified(outputSettings);
    }

    private boolean tableOptionsModified(Settings outputSettings) {
        return separateParamCheckBox.isSelected() != Boolean.TRUE.equals(outputSettings.getSeparateParam())
                || !Objects.equals(trimToEmpty(outputSettings.getPrefixSymbol1()), prefix1Field.getText().trim())
                || !Objects.equals(trimToEmpty(outputSettings.getPrefixSymbol2()), prefix2Field.getText().trim());
    }

    public void apply() throws ConfigurationException {
        if (springTemplateEditor == null || dubboTemplateEditor == null || separateParamCheckBox == null
                || mergeExportCheckBox == null || prefix1Field == null || prefix2Field == null) return;
        String spring = documentText(springTemplateEditor);
        String dubbo = documentText(dubboTemplateEditor);
        TemplateSyntaxError error = TemplateSyntaxError.first(project, spring, dubbo);
        if (isDisposed() || project.isDisposed() || !spring.equals(documentText(springTemplateEditor))
                || !dubbo.equals(documentText(dubboTemplateEditor))) {
            throw new ConfigurationException(DocViewBundle.message("template.syntax.changed"));
        }
        if (error != null) {
            selectTemplateError(error.framework(), error.line(), error.column());
            throw new ConfigurationException(error.message());
        }
        TemplateSettings settings = TemplateSettings.getInstance(project);
        settings.setSpringTemplate(spring);
        settings.setDubboTemplate(dubbo);
        Settings outputSettings = Settings.getInstance(project);
        boolean refreshTables = tableOptionsModified(outputSettings);
        outputSettings.setSeparateParam(separateParamCheckBox.isSelected());
        outputSettings.setMergeExport(mergeExportCheckBox.isSelected());
        outputSettings.setPrefixSymbol1(prefix1Field.getText().trim());
        outputSettings.setPrefixSymbol2(prefix2Field.getText().trim());
        prefix1Field.setText(outputSettings.getPrefixSymbol1());
        prefix2Field.setText(outputSettings.getPrefixSymbol2());
        if (refreshTables) refreshActivePreview();
    }

    public void reset() {
        if (springTemplateEditor == null || dubboTemplateEditor == null || separateParamCheckBox == null
                || mergeExportCheckBox == null || prefix1Field == null || prefix2Field == null) return;
        TemplateSettings settings = TemplateSettings.getInstance(project);
        Settings outputSettings = Settings.getInstance(project);
        resetOutputSettings(outputSettings);
        showTemplateEditor();
        suppressPreviewInvalidation = true;
        try {
            WriteCommandAction.runWriteCommandAction(project, () -> {
                springTemplateEditor.getDocument().setText(settings.getSpringTemplate());
                dubboTemplateEditor.getDocument().setText(settings.getDubboTemplate());
            });
        } finally {
            suppressPreviewInvalidation = false;
        }
        setPreviewText("");
        previewStatusLabel.setText(DocViewBundle.message("template.preview.status.initial"));
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    public EditorEx getSpringTemplateEditor() {
        return springTemplateEditor;
    }

    public EditorEx getDubboTemplateEditor() {
        return dubboTemplateEditor;
    }

    @Override
    protected void dispose() {
        previewCoordinator.dispose();
        if (htmlPreview != null) { Disposer.dispose(htmlPreview); htmlPreview = null; }
        templateContents.clear();
        templateActions.clear();
        activePreviewEditor = null;
        Disposer.dispose(documentListenerLifetime);
        templateChangeListener = null;
        Editor[] editors = {springTemplateEditor, dubboTemplateEditor, previewEditor};
        springTemplateEditor = null;
        dubboTemplateEditor = null;
        previewEditor = null;
        rootPanel = null;
        templateTabledPane = null;
        workspaceTabs = null;
        editorContentPanel = null;
        variablesPanel = null;
        variableSplitter = null;
        previewPanel = null;
        try {
            for (Editor editor : editors) {
                if (editor != null && !editor.isDisposed()) {
                    EditorFactory.getInstance().releaseEditor(editor);
                }
            }
        } finally {
            super.dispose();
        }
    }

    public record TemplateVariable(String expression, String displayName, String description) {
        @Override
        public String toString() {
            return expression;
        }
    }
}
