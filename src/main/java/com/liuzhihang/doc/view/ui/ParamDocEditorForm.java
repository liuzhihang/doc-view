package com.liuzhihang.doc.view.ui;

import com.intellij.find.editorHeaderActions.Utils;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.*;
import com.intellij.openapi.actionSystem.ex.TooltipDescriptionProvider;
import com.intellij.openapi.actionSystem.toolbarLayout.ToolbarLayoutStrategy;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.ComponentPopupBuilder;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.ui.WindowMoveListener;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.treeStructure.treetable.ListTreeTableModelOnColumns;
import com.intellij.util.ui.JBUI;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.config.SettingsConfigurable;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.DocViewData;
import com.liuzhihang.doc.view.dto.DocViewParamData;
import com.liuzhihang.doc.view.exception.DocViewException;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.ui.treeview.ParamTreeTableView;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import com.liuzhihang.doc.view.utils.DocViewUtils;
import com.liuzhihang.doc.view.utils.GsonFormatUtil;
import com.liuzhihang.doc.view.utils.ParamPsiUtils;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import javax.swing.table.TableCellEditor;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * @author liuzhihang
 * @date 2021/3/31 10:49
 */
public class ParamDocEditorForm {

    private final Project project;
    private final PsiFile psiFile;
    private final Editor editor;
    private final PsiClass psiClass;
    private final String entityName;

    private ParamTreeTableView tableView;
    private List<DocViewParamData> paramDataList = List.of();
    private Map<PsiFile, Long> sourceVersions = Map.of();
    private long outputRequest;
    private volatile boolean closed;
    private volatile ProgressIndicator loading;

    private final JBLabel entityLabel = new JBLabel();
    private final JBLabel draftSummary = new JBLabel();
    private final ActionLink nextChange = new ActionLink();
    private final ActionLink restoreField = new ActionLink();
    private final JPanel draftActions = new JPanel(new FlowLayout(FlowLayout.LEADING, JBUI.scale(10), 0));
    private final JButton retryLoad = new JButton(DocViewBundle.message("ui.preview.retry"), AllIcons.Actions.Refresh);

    private JPanel rootPanel;
    private JPanel headToolbarPanel;
    private JPanel tailToolbarPanel;

    private JScrollPane paramScrollPane;

    private JBPopup popup;

    @NonNls
    public static final String DOC_VIEW_POPUP = "com.intellij.docview.param.editor.popup";
    private static final AtomicBoolean myIsPinned = new AtomicBoolean(true);

    public ParamDocEditorForm(@NotNull Project project, @NotNull PsiFile psiFile,
                              @NotNull Editor editor, @NotNull PsiClass psiClass) {

        this.project = project;
        this.psiFile = psiFile;
        this.editor = editor;
        this.psiClass = psiClass;
        this.entityName = psiClass.getName();

        // UI调整
        initUI();
        initHeadToolbar();
        initTailLeftToolbar();
        initTailRightToolbar();

        initParamTable();
        addMouseListeners();
    }


    @NotNull
    @Contract("_, _, _, _ -> new")
    public static ParamDocEditorForm getInstance(@NotNull Project project, @NotNull PsiFile psiFile,
                                                 @NotNull Editor editor, @NotNull PsiClass psiClass) {
        return new ParamDocEditorForm(project, psiFile, editor, psiClass);
    }


    private void addMouseListeners() {
        WindowMoveListener windowMoveListener = new WindowMoveListener(rootPanel);
        rootPanel.addMouseListener(windowMoveListener);
        rootPanel.addMouseMotionListener(windowMoveListener);

    }

    /**
     * 显示弹窗
     */
    public void popup() {

        // dialog 改成 popup, 第一个为根面板，第二个为焦点面板
        ComponentPopupBuilder popupBuilder = JBPopupFactory.getInstance()
                .createComponentPopupBuilder(rootPanel, paramScrollPane)
                .setProject(project)
                .setResizable(true)
                .setMovable(true)

                .setModalContext(false)
                .setRequestFocus(true)
                .setNormalWindowLevel(true)
                .setBelongsToGlobalPopupStack(true)
                .setDimensionServiceKey(null, DOC_VIEW_POPUP, true)
                .setLocateWithinScreenBounds(false)
                // 鼠标点击外部时是否取消弹窗 外部单击, 未处于 pin 状态则可关闭
                .setCancelOnMouseOutCallback(event -> PopupMouseOutPolicy.shouldCancel(event, rootPanel, myIsPinned.get()))

                // 单击外部时取消弹窗
                .setCancelOnClickOutside(false)
                // 在其他窗口打开时取消
                .setCancelOnOtherWindowOpen(false)
                .setMinSize(new Dimension(600, 380))
                .setCancelOnWindowDeactivation(false);
        configurePopupEscapeHandler(popupBuilder);
        popup = popupBuilder.createPopup();
        Disposer.register(popup, () -> {
            closed = true;
            outputRequest++;
            var active = loading;
            if (active != null) active.cancel();
        });
        registerTableFocusTransferActions(popup);
        popup.showCenteredInCurrentWindow(project);

    }

    void configurePopupEscapeHandler(@NotNull ComponentPopupBuilder popupBuilder) {
        popupBuilder.setKeyEventHandler(event -> {
            if (event.getID() != KeyEvent.KEY_PRESSED
                    || event.getKeyCode() != KeyEvent.VK_ESCAPE
                    || event.getModifiersEx() != 0) {
                return false;
            }

            ParamTreeTableView currentTable = tableView;
            if (currentTable == null || !currentTable.isEditing()) {
                return false;
            }

            TableCellEditor cellEditor = currentTable.getCellEditor();
            if (cellEditor == null) {
                return false;
            }
            cellEditor.cancelCellEditing();
            return true;
        });
    }


    private void initUI() {
        entityLabel.setText(entityName);
        entityLabel.setIcon(AllIcons.Nodes.Class);
        entityLabel.setBorder(JBUI.Borders.emptyLeft(8));
        headToolbarPanel.add(entityLabel, BorderLayout.CENTER);
        retryLoad.addActionListener(event -> initParamTable());
        rootPanel.setFocusCycleRoot(true);
        rootPanel.setFocusTraversalPolicy(new LayoutFocusTraversalPolicy());
        // 边框
        paramScrollPane.setBackground(null);
        paramScrollPane.setOpaque(false);
        paramScrollPane.setBorder(JBUI.Borders.empty());
    }

    private void registerTableFocusTransferActions(@NotNull Disposable popupLifetime) {
        createTableFocusTransferAction(true).registerCustomShortcutSet(
                CustomShortcutSet.fromString("ctrl TAB"), rootPanel, popupLifetime);
        createTableFocusTransferAction(false).registerCustomShortcutSet(
                CustomShortcutSet.fromString("ctrl shift TAB"), rootPanel, popupLifetime);
    }

    private AnAction createTableFocusTransferAction(boolean forward) {
        return new DumbAwareAction() {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                if (!isTableFocusContext(e) || tableView == null) {
                    return;
                }
                if (tableView.isEditing()) {
                    TableCellEditor cellEditor = tableView.getCellEditor();
                    if (cellEditor == null || !cellEditor.stopCellEditing()) {
                        return;
                    }
                }
                if (forward) {
                    tableView.transferFocus();
                } else {
                    tableView.transferFocusBackward();
                }
            }

            @Override
            public void update(@NotNull AnActionEvent e) {
                e.getPresentation().setEnabled(isTableFocusContext(e));
            }

            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.EDT;
            }
        };
    }

    private boolean isTableFocusContext(@NotNull AnActionEvent e) {
        Component contextComponent = e.getData(PlatformCoreDataKeys.CONTEXT_COMPONENT);
        return tableView != null && contextComponent != null
                && SwingUtilities.isDescendingFrom(contextComponent, tableView);
    }

    /**
     * 初始化头部工具栏
     */
    private void initHeadToolbar() {
        DefaultActionGroup group = new DefaultActionGroup();

        group.add(new AnAction(DocViewBundle.message("action.settings"),
                DocViewBundle.message("action.settings.description"), AllIcons.General.Settings) {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                ShowSettingsUtil.getInstance().showSettingsDialog(e.getProject(), SettingsConfigurable.class);
            }
        });

        group.addSeparator();

        group.add(new ToggleAction(DocViewBundle.message("action.pin"),
                DocViewBundle.message("action.pin.description"), AllIcons.General.Pin) {

            @Override
            public boolean isDumbAware() {
                return true;
            }

            @Override
            public boolean isSelected(@NotNull AnActionEvent e) {
                return myIsPinned.get();
            }

            @Override
            public void setSelected(@NotNull AnActionEvent e, boolean state) {
                myIsPinned.set(state);
            }

            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.BGT;
            }

        });

        group.add(DumbAwareAction.create(DocViewBundle.message("param.editor.close"), AllIcons.Actions.Close,
                event -> {
                    if (isOpen()) popup.cancel();
                }));

        ActionToolbar toolbar = ActionManager.getInstance()
                .createActionToolbar("ParamDocParamEditorHeadToolbar", group, true);
        toolbar.setTargetComponent(headToolbarPanel);

        keepToolbarPreferredMinimumSize(toolbar);
        Utils.setSmallerFontForChildren(toolbar.getComponent());
        enableToolbarActionKeyboardFocus(toolbar);

        headToolbarPanel.add(toolbar.getComponent(), BorderLayout.EAST);
    }

    private static void enableToolbarActionKeyboardFocus(@NotNull ActionToolbar toolbar) {
        JComponent toolbarComponent = toolbar.getComponent();
        toolbarComponent.addContainerListener(new ContainerAdapter() {
            @Override
            public void componentAdded(ContainerEvent event) {
                makeActionButtonFocusable(event.getChild());
            }
        });
        for (Component component : toolbarComponent.getComponents()) {
            makeActionButtonFocusable(component);
        }
    }

    private static void makeActionButtonFocusable(@NotNull Component component) {
        if (component instanceof ActionButtonComponent) {
            component.setFocusable(true);
        }
    }

    private static void keepToolbarPreferredMinimumSize(@NotNull ActionToolbar toolbar) {
        ToolbarLayoutStrategy delegate = toolbar.getLayoutStrategy();
        toolbar.setLayoutStrategy(new ToolbarLayoutStrategy() {
            @Override
            public @NotNull List<Rectangle> calculateBounds(@NotNull ActionToolbar actionToolbar) {
                return delegate.calculateBounds(actionToolbar);
            }

            @Override
            public @NotNull Dimension calcPreferredSize(@NotNull ActionToolbar actionToolbar) {
                return delegate.calcPreferredSize(actionToolbar);
            }

            @Override
            public @NotNull Dimension calcMinimumSize(@NotNull ActionToolbar actionToolbar) {
                return delegate.calcPreferredSize(actionToolbar);
            }
        });
    }

    private abstract static class ActionWithTooltipDescription extends AnAction implements TooltipDescriptionProvider {
        private ActionWithTooltipDescription(String text, String description, Icon icon) {
            super(text, description, icon);
        }
    }

    /**
     * 底部 右侧 主要是提交
     */
    private void initTailRightToolbar() {

        DefaultActionGroup rightGroup = new DefaultActionGroup();

        rightGroup.add(outputAction("action.copy.json", AllIcons.FileTypes.Json, false, () -> copy(true)));
        rightGroup.add(outputAction("action.copy.markdown", AllIcons.FileTypes.Markdown, true, () -> copy(false)));
        rightGroup.add(outputAction("action.apply.source", AllIcons.Actions.Checked, false, this::requestApply));

        // init toolbar
        ActionToolbar toolbar = ActionManager.getInstance()
                .createActionToolbar("ParamDocParamEditorTailRightToolbar", rightGroup, true);
        toolbar.setTargetComponent(tailToolbarPanel);

        keepToolbarPreferredMinimumSize(toolbar);
        Utils.setSmallerFontForChildren(toolbar.getComponent());
        enableToolbarActionKeyboardFocus(toolbar);

        tailToolbarPanel.add(toolbar.getComponent(), BorderLayout.EAST);

    }

    private void initTailLeftToolbar() {
        draftActions.add(draftSummary);
        nextChange.setText(DocViewBundle.message("param.draft.next"));
        nextChange.addActionListener(event -> {
            if (commitCell()) tableView.selectNextChange();
        });
        restoreField.setText(DocViewBundle.message("param.draft.restore"));
        restoreField.addActionListener(event -> {
            if (commitCell()) tableView.restoreSelected();
        });
        tailToolbarPanel.add(draftActions, BorderLayout.CENTER);
    }

    private void updateDraftActions() {
        int count = tableView.getModifiedMap().size();
        String hint = tableView.isEditingDescription()
                ? DocViewBundle.message("param.draft.editing", SystemInfo.isMac ? "⌘" : "Ctrl+")
                : DocViewBundle.message("param.draft.hint");
        draftSummary.setText(count == 0 ? hint : DocViewBundle.message("param.draft.count", count));
        draftSummary.setToolTipText(hint);
        if (count > 0 && nextChange.getParent() == null) {
            draftActions.add(nextChange);
            draftActions.add(restoreField);
        } else if (count == 0 && nextChange.getParent() != null) {
            draftActions.remove(nextChange);
            draftActions.remove(restoreField);
        }
        restoreField.setEnabled(tableView.canRestoreSelected());
        draftActions.revalidate();
        draftActions.repaint();
    }

    private boolean isOpen() {
        return !closed && !project.isDisposed() && popup != null && !popup.isDisposed();
    }

    private boolean commitCell() {
        if (!isOpen() || tableView == null) return false;
        if (!tableView.isEditing()) return true;
        var editor = tableView.getCellEditor();
        return editor != null && editor.stopCellEditing();
    }

    private AnAction outputAction(String key, Icon icon, boolean dumbAware, Runnable perform) {
        return new ActionWithTooltipDescription(DocViewBundle.message(key), DocViewBundle.message(key + ".description"), icon) {
            private boolean available() {
                return isOpen() && tableView != null && !paramDataList.isEmpty()
                        && (dumbAware || !DumbService.isDumb(project));
            }

            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                if (available() && commitCell()) perform.run();
            }

            @Override
            public void update(@NotNull AnActionEvent e) {
                e.getPresentation().setEnabled(available());
            }

            @Override
            public boolean isDumbAware() {
                return dumbAware;
            }

            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.EDT;
            }
        };
    }

    private void requestApply() {
        long request = ++outputRequest;
        // An accessibility action may reach the EDT outside a write-safe transaction.
        ApplicationManager.getApplication().invokeLater(() -> {
            if (request != outputRequest || !isOpen() || DumbService.isDumb(project)) return;
            applyChanges();
        }, ModalityState.nonModal(), project.getDisposed());
    }

    private void applyChanges() {
        var edits = tableView.getModifiedMap();
        var manager = PsiDocumentManager.getInstance(project);
        for (var element : edits.keySet()) {
            PsiFile file = element.isValid() ? element.getContainingFile() : null;
            var document = file == null ? null : manager.getCachedDocument(file);
            if (file == null || !Objects.equals(sourceVersions.get(file), file.getModificationStamp())
                    || document != null && !manager.isCommitted(document)
                    || !(element instanceof PsiField field)
                    || !tableView.matchesOriginal(field, DocViewUtils.isRequired(field), DocViewUtils.fieldDesc(field))) {
                DocViewNotification.notifyWarn(project, DocViewBundle.message("param.draft.stale"));
                return;
            }
        }
        try {
            DocViewUtils.writeComment(project, edits);
            popup.cancel();
        } catch (DocViewException exception) {
            DocViewNotification.notifyError(project, exception.getMessage());
        }
    }

    private void copy(boolean json) {
        long request = ++outputRequest;
        // The Markdown copy owns a PSI-free snapshot of the draft, including the last cell edit.
        var snapshot = json ? List.<DocViewParamData>of() : snapshotParamData(paramDataList);
        boolean separate = Boolean.TRUE.equals(Settings.getInstance(project).getSeparateParam());
        DocViewBackgroundTasks.runReadTask(project,
                DocViewBundle.message(json ? "task.docview.json" : "task.docview.markdown"), true,
                indicator -> {
                    if (json) {
                        if (!psiClass.isValid() || DumbService.isDumb(project)) throw new DocViewException();
                        return GsonFormatUtil.gsonFormat(ParamPsiUtils.getFieldsAndDefaultValue(psiClass, null));
                    }
                    return DocViewData.bodyMarkdown(snapshot, separate);
                },
                text -> {
                    if (request != outputRequest || !isOpen() || text.isBlank()) return;
                    CopyPasteManager.getInstance().setContents(new StringSelection(text));
                    DocViewNotification.notifyInfo(project,
                            DocViewBundle.message(json ? "param.copy.success" : "notify.copy.success", entityName));
                    popup.cancel();
                },
                failure -> {
                    if (request == outputRequest && isOpen()) {
                        DocViewNotification.notifyError(project, DocViewBundle.message("param.copy.failed"));
                    }
                });
    }

    private static List<DocViewParamData> snapshotParamData(List<DocViewParamData> source) {
        List<DocViewParamData> snapshot = new ArrayList<>(source.size());
        for (DocViewParamData data : source) {
            DocViewParamData copy = new DocViewParamData();
            copy.setName(data.getName());
            copy.setType(data.getType());
            copy.setRequired(data.getRequired());
            copy.setExample(data.getExample());
            copy.setDesc(data.getDesc());
            copy.setSince(data.getSince());
            copy.setVersion(data.getVersion());
            copy.setPrefixSymbol1(data.getPrefixSymbol1());
            copy.setPrefixSymbol2(data.getPrefixSymbol2());
            copy.setCollection(data.isCollection());
            copy.setMap(data.isMap());
            if (data.getChildList() != null && !data.getChildList().isEmpty()) {
                copy.setChildList(snapshotParamData(data.getChildList()));
            }
            snapshot.add(copy);
        }
        return snapshot;
    }


    private record LoadedFields(List<DocViewParamData> rows, DefaultMutableTreeNode root, Map<PsiFile, Long> versions) {}

    private void initParamTable() {
        if (closed || project.isDisposed()) return;
        paramScrollPane.setViewportView(new JBLabel(DocViewBundle.message("task.docview.parameters"), SwingConstants.CENTER));
        new Task.Backgroundable(project, DocViewBundle.message("task.docview.parameters"), true) {
            private LoadedFields result;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                loading = indicator;
                try {
                    result = ReadAction.computeBlocking(() -> {
                        indicator.checkCanceled();
                        if (closed || project.isDisposed()) throw new ProcessCanceledException();
                        if (!psiClass.isValid() || DumbService.isDumb(project)) throw new DocViewException();
                        Body body = new Body();
                        body.setQualifiedNameForClassType(psiClass.getQualifiedName());
                        ParamPsiUtils.buildBodyList(psiClass, null, body);
                        var rows = DocViewData.buildBodyDataList(body.getChildList());
                        var root = new DefaultMutableTreeNode();
                        Map<PsiFile, Long> versions = new IdentityHashMap<>();
                        prepareNodes(root, rows, versions, indicator);
                        return new LoadedFields(rows, root, versions);
                    });
                } finally {
                    loading = null;
                }
            }

            @Override
            public void onSuccess() {
                if (closed || project.isDisposed()) return;
                if (result.rows().isEmpty()) {
                    paramScrollPane.setViewportView(new JBLabel(DocViewBundle.message("param.load.empty"), SwingConstants.CENTER));
                    return;
                }
                applyParamTable(result);
            }

            @Override
            public void onCancel() {
                showRecovery("param.load.cancelled");
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                showRecovery("param.load.failed");
            }
        }.queue();
    }

    private void showRecovery(String key) {
        if (closed || project.isDisposed()) return;
        var panel = new JPanel(new GridBagLayout());
        var group = Box.createVerticalBox();
        var label = new JBLabel(DocViewBundle.message(key));
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        group.add(label);
        group.add(Box.createVerticalStrut(JBUI.scale(8)));
        retryLoad.setAlignmentX(Component.CENTER_ALIGNMENT);
        group.add(retryLoad);
        panel.add(group);
        paramScrollPane.setViewportView(panel);
    }

    private void applyParamTable(LoadedFields loaded) {
        paramDataList = loaded.rows();
        sourceVersions = loaded.versions();
        var model = new ListTreeTableModelOnColumns(loaded.root(), ParamTreeTableView.COLUMN_INFOS);
        tableView = new ParamTreeTableView(model);
        tableView.getAccessibleContext().setAccessibleName(entityName);
        tableView.addPropertyChangeListener(ParamTreeTableView.DRAFT_CHANGED, event -> {
            outputRequest++;
            updateDraftActions();
        });
        tableView.addPropertyChangeListener("tableCellEditor", event -> {
            if (event.getNewValue() != null) outputRequest++;
            updateDraftActions();
        });
        tableView.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) restoreField.setEnabled(tableView.canRestoreSelected());
        });
        updateDraftActions();
        paramScrollPane.setViewportView(tableView);
    }

    // Resolve writability once under read access. A structural or library row carries no write target.
    private static void prepareNodes(DefaultMutableTreeNode root, List<DocViewParamData> rows,
                                     Map<PsiFile, Long> versions, ProgressIndicator indicator) {
        for (DocViewParamData data : rows) {
            indicator.checkCanceled();
            if (data.getPsiElement() instanceof PsiField field && DocViewUtils.isWritableField(field)) {
                PsiFile file = field.getContainingFile();
                versions.putIfAbsent(file, file.getModificationStamp());
            } else {
                data.setPsiElement(null);
            }
            var node = new DefaultMutableTreeNode(data);
            root.add(node);
            if (data.getChildList() != null) prepareNodes(node, data.getChildList(), versions, indicator);
        }
    }
}
