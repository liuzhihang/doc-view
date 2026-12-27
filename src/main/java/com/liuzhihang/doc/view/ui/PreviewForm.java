package com.liuzhihang.doc.view.ui;

import com.intellij.find.editorHeaderActions.Utils;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.actionSystem.*;
import com.intellij.openapi.actionSystem.toolbarLayout.ToolbarLayoutStrategy;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.ex.EditorEx;
import com.intellij.openapi.editor.highlighter.EditorHighlighterFactory;
import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.fileTypes.FileTypeManager;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Computable;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.ui.popup.PopupStep;
import com.intellij.openapi.ui.popup.util.BaseListPopupStep;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.ui.*;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBList;
import com.intellij.ui.components.JBPanel;
import com.intellij.ui.jcef.JBCefApp;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.intellij.util.ui.WrapLayout;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.config.SettingsConfigurable;
import com.liuzhihang.doc.view.config.TemplateConfigurable;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.dto.DocViewData;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.exception.DocViewException;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.service.DocViewService;
import com.liuzhihang.doc.view.service.DocViewUploadService;
import com.liuzhihang.doc.view.service.http.HttpRequestService;
import com.liuzhihang.doc.view.utils.DialogUtil;
import com.liuzhihang.doc.view.utils.EditorUtils;
import com.liuzhihang.doc.view.utils.MarkdownPreviewHtml;
import com.liuzhihang.doc.view.utils.ExportUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.velocity.exception.ParseErrorException;
import org.intellij.plugins.markdown.settings.MarkdownSettings;
import org.intellij.plugins.markdown.ui.preview.MarkdownHtmlPanel;
import org.intellij.plugins.markdown.ui.preview.MarkdownHtmlPanelProvider;
import org.intellij.plugins.markdown.ui.preview.html.MarkdownUtil;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.concurrency.CancellablePromise;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 文档预览界面 UI
 *
 * @author liuzhihang
 * @date 2020/2/26 19:40
 */
@Slf4j
public class PreviewForm implements Disposable {

    @NonNls
    public static final String DOC_VIEW_POPUP = "com.intellij.docview.popup";
    private static final AtomicBoolean preferredHtmlPreview = new AtomicBoolean();

    private final AtomicBoolean previewIsHtml = new AtomicBoolean();
    private volatile boolean pinned;
    private JBPopup uploadMenu;
    private ListSpeedSearch<PreviewCatalogItem> catalogSearch;
    private final JButton retryButton = new JButton(DocViewBundle.message("ui.preview.retry"), AllIcons.Actions.Refresh);
    private Runnable retryAction;
    private final ActionLink editTemplateLink = new ActionLink();
    private final JPanel recoveryPanel = new JPanel(new WrapLayout(FlowLayout.LEADING, JBUI.scale(6), JBUI.scale(3)));
    private boolean editingTemplate;

    private Document markdownDocument;

    /**
     * 分割窗口
     */
    private final JBSplitter viewSplitter = new OnePixelSplitter(0.2F);

    /**
     * 左侧目录面板
     */
    private final JBPanel<?> catalogPane = new JBPanel<>(new BorderLayout());

    /**
     * 目录面板
     */
    private final JBList<PreviewCatalogItem> catalogList = new JBList<>() {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };

    /**
     * 目录面板操作栏
     */
    private final JBPanel<?> catalogToolbarPane = new JBPanel<>(new BorderLayout());

    /**
     * 预览面板
     */
    private final JBPanel<?> previewPanel = new JBPanel<>(new BorderLayout());

    /**
     * 预览面板内容
     */
    private final JBPanel<?> previewContentPanel = new JBPanel<>(new BorderLayout());

    /**
     * 预览面板操作栏
     */
    private final JBPanel<?> previewToolbarPanel = new JBPanel<>(new BorderLayout());

    /**
     * Markdown Html 面板
     */
    private MarkdownHtmlPanel markdownHtmlPanel;

    /**
     * 根面板
     */
    private JPanel rootPanel;

    /**
     * 呈现面板
     */
    private JPanel viewPanel;

    /**
     * 工具面板
     */
    private JPanel headToolbarPanel;

    /**
     * 文档名称标签
     */
    private JLabel docNameLabel;


    /**
     * 当前 markdown 编辑器
     */
    private EditorEx markdownEditor;

    /**
     * 当前文本 text
     */
    private String currentMarkdownText;

    /**
     * 当前文档
     */
    private DocView currentDocView;

    /**
     * 弹出窗口
     */
    private JBPopup popup;

    /**
     * 当前类
     */
    private final PsiClass psiClass;

    /**
     * 当前方法
     */
    private final PsiMethod psiMethod;
    private final Project project;
    private String ownerName;
    private String selectedSignature;
    private Integer restoreScroll;

    /**
     * 文档列表
     */
    private List<DocView> docViewList;

    /**
     * Class names captured with read access while loading the list.
     */
    private Map<DocView, String> docViewQualifiedNames = Map.of();
    private Map<DocView, String> docViewClassNames = Map.of();

    private final Map<DocView, CachedMarkdown> markdownCache = new IdentityHashMap<>();

    private record CachedMarkdown(String version, String text) {}
    private final AtomicLong renderRequest = new AtomicLong();
    private final AtomicLong loadRequest = new AtomicLong();
    private long previewHtmlRequest;
    private CancellablePromise<String> previewHtmlPromise;
    private final ConcurrentMap<Long, ProgressIndicator> renderIndicators = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, ProgressIndicator> loadIndicators = new ConcurrentHashMap<>();
    private boolean uiInitialized;
    private volatile boolean disposed;


    public PreviewForm(@NotNull PsiClass psiClass, PsiMethod psiMethod) {

        this.psiClass = psiClass;
        this.psiMethod = psiMethod;
        this.project = psiClass.getProject();

    }

    /**
     * 鼠标监听
     */
    private void addMouseListeners() {
        WindowMoveListener windowMoveListener = new WindowMoveListener(rootPanel);
        rootPanel.addMouseListener(windowMoveListener);
        rootPanel.addMouseMotionListener(windowMoveListener);
        headToolbarPanel.addMouseListener(windowMoveListener);
        headToolbarPanel.addMouseMotionListener(windowMoveListener);

    }

    @NotNull
    @Contract("_, _ -> new")
    public static PreviewForm getInstance(@NotNull PsiClass psiClass, PsiMethod psiMethod) {
        return new PreviewForm(psiClass, psiMethod);
    }

    /**
     * 弹出窗口
     */
    public void popup() {
        ApplicationManager.getApplication().assertIsDispatchThread();
        if (disposed) {
            return;
        }
        if (popup != null && !popup.isDisposed()) {
            return;
        }

        try {
            initializeUi();
            JComponent focus = psiMethod == null ? catalogList
                    : previewIsHtml.get() ? markdownHtmlPanel.getComponent() : markdownEditor.getContentComponent();
            popup = JBPopupFactory.getInstance()
                    .createComponentPopupBuilder(rootPanel, focus)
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
                    .setCancelOnMouseOutCallback(event -> PopupMouseOutPolicy.shouldCancel(event, rootPanel,
                            pinned || uploadMenu != null || editingTemplate))
                    // 单击外部时取消弹窗
                    .setCancelOnClickOutside(false)
                    .setCancelOnOtherWindowOpen(false)
                    .setCancelOnWindowDeactivation(false)
                    .createPopup();
            Disposer.register(popup, this);
            popup.showCenteredInCurrentWindow(project);
            if (!disposed && !popup.isDisposed()) {
                buildDoc();
            }
        } catch (RuntimeException | Error exception) {
            try {
                if (popup != null && !popup.isDisposed()) {
                    popup.cancel();
                }
            } finally {
                dispose();
            }
            throw exception;
        }
    }

    private void initializeUi() {
        ApplicationManager.getApplication().assertIsDispatchThread();
        if (uiInitialized || disposed) {
            return;
        }

        try {
            markdownDocument = EditorFactory.getInstance().createDocument("");
            layout();
            addMouseListeners();
            uiInitialized = true;
        } catch (RuntimeException | Error exception) {
            dispose();
            throw exception;
        }
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        setRetryAction(null);
        if (catalogSearch != null) catalogSearch.hidePopup();
        if (uploadMenu != null) uploadMenu.cancel();
        loadRequest.incrementAndGet();
        renderRequest.incrementAndGet();
        invalidatePreviewHtml();
        cancelIndicators(loadIndicators);
        cancelIndicators(renderIndicators);
        markdownCache.clear();
        previewContentPanel.removeAll();

        if (markdownEditor != null && !markdownEditor.isDisposed()) {
            EditorFactory.getInstance().releaseEditor(markdownEditor);
            markdownEditor = null;
        }
        if (markdownHtmlPanel != null) {
            Disposer.dispose(markdownHtmlPanel);
            markdownHtmlPanel = null;
        }

        currentMarkdownText = null;
        currentDocView = null;
        docViewList = null;
        docViewQualifiedNames = Map.of();
        docViewClassNames = Map.of();
    }

    private static void cancelIndicators(@NotNull ConcurrentMap<Long, ProgressIndicator> indicators) {
        indicators.values().forEach(ProgressIndicator::cancel);
    }


    /**
     * 根面板：界面布局
     */
    private void layout() {

        // 目录面板：左侧
        layoutCatalogPane();
        layoutPreviewPanel();
        layoutHeadToolbar();

        viewPanel.setLayout(new BorderLayout());
        viewPanel.setBorder(JBUI.Borders.empty());

        // 不为空说明指向的是当前方法
        if (psiMethod != null) {
            viewPanel.add(previewPanel, BorderLayout.CENTER);
        } else {
            // 将分割窗口插入
            viewPanel.add(viewSplitter, BorderLayout.CENTER);

            // 记录当前俩个组件的比例，存放到map中，key即为该值
            viewSplitter.setSplitterProportionKey("docViewPreviewProportionKey");
            // 填充分割面板
            viewSplitter.setFirstComponent(catalogPane);
            viewSplitter.setSecondComponent(previewPanel);
            viewSplitter.setBorder(JBUI.Borders.empty());
        }

        // 顶部文字边距
        docNameLabel.setBorder(JBUI.Borders.emptyLeft(5));
    }

    /**
     * 右边预览面板
     */
    private void layoutPreviewPanel() {
        previewPanel.setMinimumSize(new Dimension(150, 0));
        previewPanel.setPreferredSize(new Dimension(0, 0));
        // 预览面板
        previewPanel.add(previewContentPanel, BorderLayout.CENTER);
        previewPanel.add(previewToolbarPanel, BorderLayout.SOUTH);
        previewToolbarPanel.setBorder(JBUI.Borders.empty());
        previewPanel.setBorder(JBUI.Borders.empty());

        // 右侧 Markdown 源码面板
        markdownSourcePanel();
        if (preferredHtmlPreview.get() && JBCefApp.isSupported()) {
            setHtmlPreview(true);
        } else {
            choosePreviewPanel();
        }
        // 预览面板操作栏
        previewLeftToolbar();
        // 预览面板右侧操作栏
        previewRightToolbar();
        setRetryAction(null);
        retryButton.addActionListener(event -> {
            if (retryAction != null && !disposed && !project.isDisposed()) retryAction.run();
        });
        previewPanel.add(recoveryPanel, BorderLayout.NORTH);
    }

    /**
     * 目录面板渲染，左侧面板
     */
    private void layoutCatalogPane() {
        catalogPane.setMinimumSize(new Dimension(150, 0));
        catalogPane.setPreferredSize(new Dimension(150, 0));
        // 目录面板
        JScrollPane scrollPane = ScrollPaneFactory.createScrollPane(catalogList);
        scrollPane.setBorder(JBUI.Borders.empty());

        catalogPane.add(scrollPane, BorderLayout.CENTER);
        catalogPane.add(catalogToolbarPane, BorderLayout.SOUTH);

        catalogPane.setBorder(JBUI.Borders.emptyLeft(5));
        catalogList.setBorder(JBUI.Borders.empty());
        catalogList.setCellRenderer(new PreviewCatalogItem.Renderer());
        if (psiMethod == null) {
            String hint = DocViewBundle.message("ui.preview.catalog");
            catalogList.setToolTipText(hint);
            catalogList.getAccessibleContext().setAccessibleName(hint);
            catalogSearch = ListSpeedSearch.installOn(catalogList, PreviewCatalogItem::searchText);
        }
        catalogList.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        catalogList.addListSelectionListener(event -> {
            if (event.getValueIsAdjusting() || docViewList == null) return;
            int selectedIndex = catalogList.getSelectedIndex();
            if (selectedIndex < 0 && currentDocView != null) {
                // A modifier-click can deselect the only active row. Keep the action target visible.
                for (int i = 0; i < docViewList.size(); i++) {
                    if (docViewList.get(i) == currentDocView) {
                        catalogList.setSelectedIndex(i);
                        break;
                    }
                }
                return;
            }
            if (selectedIndex < 0 || selectedIndex >= docViewList.size()) return;
            DocView selected = docViewList.get(selectedIndex);
            if (selected == currentDocView) return;
            String signature = catalogList.getSelectedValue().signature();
            if (!Objects.equals(selectedSignature, signature)) restoreScroll = null;
            selectedSignature = signature;
            currentDocView = selected;
            docNameLabel.setText(docViewQualifiedNames.get(selected));
            renderMarkdown(selected);
        });
        catalogList.setBackground(UIUtil.getTextFieldBackground());

        // 目录面板操作栏
        catalogPanelToolbar();
    }

    private void layoutHeadToolbar() {
        DefaultActionGroup group = new DefaultActionGroup();

        group.add(new DumbAwareAction(DocViewBundle.message("ui.preview.refresh"),
                DocViewBundle.message("ui.preview.refresh.description"), AllIcons.Actions.Refresh) {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                buildDoc();
            }
        });

        group.add(new AnAction(DocViewBundle.message("action.settings"),
                DocViewBundle.message("action.settings.description"), AllIcons.General.Settings) {
            @Override
            public void actionPerformed(@NotNull AnActionEvent e) {
                popup.cancel();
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
                return pinned;
            }

            @Override
            public void setSelected(@NotNull AnActionEvent e, boolean state) {
                pinned = state;
            }

            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.BGT;
            }

        });

        group.add(DumbAwareAction.create(DocViewBundle.message("action.preview.close"), AllIcons.Actions.Close, event -> {
            if (popup != null && !popup.isDisposed()) popup.cancel();
        }));

        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("DocViewRootToolbar", group, true);
        toolbar.setTargetComponent(headToolbarPanel);

        keepToolbarPreferredMinimumSize(toolbar);
        Utils.setSmallerFontForChildren(toolbar.getComponent());

        headToolbarPanel.add(toolbar.getComponent(), BorderLayout.EAST);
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


    /**
     * 初始化 Markdown 源码面板
     */
    private void markdownSourcePanel() {

        markdownEditor = (EditorEx) EditorFactory.getInstance().createViewer(markdownDocument, project, EditorKind.UNTYPED);

        FileType fileType = FileTypeManager.getInstance().getFileTypeByExtension("md");
        markdownEditor.setHighlighter(EditorHighlighterFactory.getInstance().createEditorHighlighter(project, fileType));

        EditorUtils.renderMarkdownEditor(markdownEditor);

        markdownEditor.setBorder(JBUI.Borders.emptyLeft(5));
    }

    private void choosePreviewPanel() {
        JComponent content = previewIsHtml.get()
                ? markdownHtmlPanel.getComponent()
                : markdownEditor.getComponent();
        previewContentPanel.removeAll();
        previewContentPanel.add(content, BorderLayout.CENTER);
        previewContentPanel.revalidate();
        previewContentPanel.repaint();
    }

    private void setHtmlPreview(boolean showHtml) {
        if (disposed || previewIsHtml.get() == showHtml) {
            return;
        }

        boolean firstHtmlPreview = showHtml && markdownHtmlPanel == null;
        if (firstHtmlPreview) {
            if (!JBCefApp.isSupported()) {
                DocViewNotification.notifyInfo(project, DocViewBundle.message("notify.not.support.jcef"));
                return;
            }
            MarkdownHtmlPanelProvider provider =
                    MarkdownHtmlPanelProvider.createFromInfo(MarkdownSettings.getDefaultProviderInfo());
            markdownHtmlPanel = provider.createHtmlPanel();
        }

        previewIsHtml.set(showHtml);
        try {
            choosePreviewPanel();
        } catch (RuntimeException exception) {
            previewIsHtml.set(!showHtml);
            if (firstHtmlPreview) {
                MarkdownHtmlPanel panel = markdownHtmlPanel;
                markdownHtmlPanel = null;
                if (panel != null) {
                    Disposer.dispose(panel);
                }
            }
            throw exception;
        }

        preferredHtmlPreview.set(showHtml);
        if (firstHtmlPreview && markdownDocument.getTextLength() > 0) {
            queuePreviewHtml(markdownDocument.getText(), currentMarkdownText != null);
        }
    }

    /**
     * 预览面板左侧操作栏
     */
    private void previewLeftToolbar() {

        DefaultActionGroup leftGroup = new DefaultActionGroup();

        leftGroup.add(new ToggleAction(DocViewBundle.message("action.preview"),
                DocViewBundle.message("action.preview.markdown.description"), AllIcons.Actions.Preview) {

            @Override
            public boolean isDumbAware() {
                return true;
            }

            @Override
            public boolean isSelected(@NotNull AnActionEvent e) {
                return previewIsHtml.get();
            }

            @Override
            public void setSelected(@NotNull AnActionEvent e, boolean state) {
                setHtmlPreview(state);
            }

            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.BGT;
            }

        });

        leftGroup.addSeparator();
        leftGroup.add(sourceAction(false));
        leftGroup.add(sourceAction(true));
        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("DocViewEditorLeftToolbar", leftGroup, true);
        toolbar.setTargetComponent(previewToolbarPanel);
        toolbar.getComponent().setBackground(UIUtil.getPanelBackground());

        Utils.setSmallerFontForChildren(toolbar.getComponent());

        previewToolbarPanel.setBackground(UIUtil.getPanelBackground());
        // Use the native overflow menu when the splitter leaves little space beside the export actions.
        previewToolbarPanel.add(toolbar.getComponent(), BorderLayout.CENTER);
    }

    private AnAction sourceAction(boolean http) {
        String title = DocViewBundle.message(http ? "search.http" : "search.source");
        return new DumbAwareAction(title, title, http ? AllIcons.FileTypes.Http : AllIcons.Actions.EditSource) {
            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.EDT;
            }

            @Override
            public void update(@NotNull AnActionEvent event) {
                var presentation = event.getPresentation();
                presentation.setVisible(!http || currentDocView != null && currentDocView.getType() == FrameworkEnum.SPRING);
                PsiMethod method = selectedMethod(http);
                boolean indexing = method != null && DumbService.isDumb(method.getProject());
                boolean missingClient = http && !HttpRequestService.isHttpClientAvailable();
                presentation.setEnabled(method != null && !indexing && !missingClient);
                presentation.setDescription(indexing ? DocViewBundle.message("search.source.indexing")
                        : missingClient ? DocViewBundle.message("http.request.unavailable.client") : title);
            }

            @Override
            public void actionPerformed(@NotNull AnActionEvent event) {
                PsiMethod method = selectedMethod(http);
                if (method == null || DumbService.isDumb(method.getProject())) return;
                if (http) {
                    HttpRequestService.getInstance(method.getProject()).generate(method);
                } else if (method.canNavigate()) {
                    if (!pinned && popup != null) popup.cancel();
                    method.navigate(true);
                }
            }
        };
    }

    private @Nullable PsiMethod selectedMethod(boolean http) {
        if (disposed || currentDocView == null || !psiClass.isValid()
                || http && currentDocView.getType() != FrameworkEnum.SPRING) return null;
        PsiMethod method = currentDocView.getPsiMethod();
        if (method == null || !method.isValid() || method.getProject() != project
                || method.getProject().isDisposed()) return null;
        return method;
    }

    /**
     * 预览面板右侧操作栏
     */
    private void previewRightToolbar() {
        DefaultActionGroup rightGroup = new DefaultActionGroup();

        rightGroup.add(previewAction("action.upload", "action.upload.documents.description", AllIcons.Actions.Upload,
                () -> currentDocView != null, event -> {
                    DocView selected = currentDocView;
                    showUploadMenu(event, previewToolbarPanel, platform ->
                            DocViewUploadService.getInstance(platform).upload(project, selected));
                }));
        rightGroup.addSeparator();
        rightGroup.add(previewAction("action.export", "action.export.markdown.description", AllIcons.ToolbarDecorator.Export,
                this::hasBody, event -> {
                    SingleExportSnapshot snapshot = captureSingleExport();
                    if (snapshot == null) return;
                    ExportUtils.exportMarkdown(project, rootPanel, snapshot.fileName(), snapshot.markdownText());
                }));
        rightGroup.add(previewAction("action.copy", "action.copy.clipboard.description", AllIcons.Actions.Copy,
                this::hasBody, event -> {
                    StringSelection selection = new StringSelection(currentMarkdownText);
                    Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
                    clipboard.setContents(selection, selection);
                    DocViewNotification.notifyInfo(project,
                            DocViewBundle.message("notify.copy.success", currentDocView.getName()));
                }));

        // init toolbar
        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("DocViewEditorRightToolbar", rightGroup, true);
        toolbar.setTargetComponent(previewToolbarPanel);
        toolbar.getComponent().setBackground(UIUtil.getPanelBackground());

        keepToolbarPreferredMinimumSize(toolbar);
        Utils.setSmallerFontForChildren(toolbar.getComponent());

        previewToolbarPanel.setBackground(UIUtil.getPanelBackground());
        previewToolbarPanel.add(toolbar.getComponent(), BorderLayout.EAST);

    }

    /**
     * 构建目录
     */
    private void catalogPanelToolbar() {

        DefaultActionGroup menuGroup = new DefaultActionGroup();

        menuGroup.add(previewAction("action.export.all", "action.export.markdown.description", AllIcons.ToolbarDecorator.Export,
                this::hasCatalog, event -> {
                    AllExportSnapshot snapshot = captureAllExport();
                    if (snapshot == null) return;
                    ExportUtils.batchExportMarkdown(project, rootPanel, snapshot.className(), snapshot::docViews);
                }));
        menuGroup.addSeparator();
        menuGroup.add(previewAction("action.upload.all", "action.upload.all.description", AllIcons.Actions.Upload,
                this::hasCatalog, event -> {
                    List<DocView> selected = docViewList;
                    showUploadMenu(event, catalogToolbarPane, platform -> {
                        DocViewUploadService.getInstance(platform).upload(project, selected);
                        if (selected.size() > 1) DialogUtil.restorePreviewFocus(project, rootPanel);
                    });
                }));

        // init toolbar
        ActionToolbar toolbar = ActionManager.getInstance().createActionToolbar("DocViewMenuToolbar", menuGroup, true);
        toolbar.setTargetComponent(catalogToolbarPane);
        toolbar.getComponent().setBackground(UIUtil.getTextFieldBackground());

        keepToolbarPreferredMinimumSize(toolbar);
        Utils.setSmallerFontForChildren(toolbar.getComponent());

        catalogToolbarPane.setBackground(UIUtil.getTextFieldBackground());
        catalogToolbarPane.add(toolbar.getComponent(), BorderLayout.WEST);

    }

    private boolean hasBody() {
        return currentDocView != null && currentMarkdownText != null;
    }

    private boolean hasCatalog() {
        return currentDocView != null && docViewList != null && !docViewList.isEmpty();
    }

    private AnAction previewAction(String title, String description, Icon icon, BooleanSupplier available,
                                   Consumer<AnActionEvent> perform) {
        return new AnAction(DocViewBundle.message(title), DocViewBundle.message(description), icon) {
            @Override
            public @NotNull ActionUpdateThread getActionUpdateThread() {
                return ActionUpdateThread.EDT;
            }

            @Override
            public void update(@NotNull AnActionEvent event) {
                event.getPresentation().setEnabled(!disposed && available.getAsBoolean());
            }

            @Override
            public void actionPerformed(@NotNull AnActionEvent event) {
                if (!disposed && available.getAsBoolean()) perform.accept(event);
            }
        };
    }

    private void showUploadMenu(AnActionEvent event, JComponent toolbar, Consumer<UploadPlatform> upload) {
        if (uploadMenu != null || !toolbar.isShowing()) return;
        long generation = loadRequest.get();
        DocView selection = currentDocView;
        JBPopup menu = JBPopupFactory.getInstance().createListPopup(new BaseListPopupStep<>(null, DocViewUploadService.UPLOAD_OPTIONS) {
            @Override
            public @NotNull String getTextFor(UploadPlatform value) {
                return DocViewBundle.message("action.upload.platform", value.getDisplayName());
            }

            @Override
            public @Nullable PopupStep<?> onChosen(UploadPlatform platform, boolean finalChoice) {
                if (isCurrentLoad(generation) && selection != null && selection == currentDocView) upload.accept(platform);
                return FINAL_CHOICE;
            }
        });
        uploadMenu = menu;
        Disposer.register(menu, () -> uploadMenu = null);
        Component source = event.getInputEvent() == null ? null : event.getInputEvent().getComponent();
        try {
            menu.showUnderneathOf(source != null && source.isShowing() && SwingUtilities.isDescendingFrom(source, toolbar)
                    ? source : toolbar);
        } catch (RuntimeException | Error failure) {
            Disposer.dispose(menu);
            throw failure;
        }
    }

    /**
     * 构造文档
     */
    private void buildDoc() {
        if (disposed || project.isDisposed()) return;
        if (hasBody() && !previewIsHtml.get() && markdownEditor != null) {
            restoreScroll = markdownEditor.getScrollingModel().getVerticalScrollOffset();
        }
        long requestId = loadRequest.incrementAndGet();
        renderRequest.incrementAndGet();
        cancelIndicators(loadIndicators);
        cancelIndicators(renderIndicators);
        if (uploadMenu != null) uploadMenu.cancel();
        if (catalogSearch != null) catalogSearch.hidePopup();
        currentDocView = null;
        docViewList = null;
        docViewQualifiedNames = Map.of();
        docViewClassNames = Map.of();
        markdownCache.clear();
        catalogList.setListData(new PreviewCatalogItem[0]);
        docNameLabel.setText("");
        if (showIndexingStatus()) return;
        showPreviewStatus(DocViewBundle.message("ui.preview.loading"));
        PsiDocumentManager.getInstance(project).performWhenAllCommitted(() -> queueLoad(requestId));
    }

    private void queueLoad(long requestId) {
        if (!isCurrentLoad(requestId) || showIndexingStatus()) return;
        String target = selectedSignature;
        String owner = ownerName;
        AtomicReference<PreviewListSnapshot> result = new AtomicReference<>();
        new Task.Backgroundable(project, DocViewBundle.message("task.docview.preview"), true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                indicator.setIndeterminate(true);
                trackIndicator(loadIndicators, requestId, indicator, loadRequest, project);
                try {
                    // Use the task's own indicator so cancellation during parsing cannot restart generation.
                    result.set(ApplicationManager.getApplication().runReadAction((Computable<PreviewListSnapshot>) () -> {
                        indicator.checkCanceled();
                        if (DumbService.isDumb(project)) throw new ProcessCanceledException();
                        if (!psiClass.isValid() || owner != null && !owner.equals(psiClass.getQualifiedName())) {
                            return null;
                        }
                        List<DocView> docViews = loadDocuments(target, indicator);
                        Map<DocView, String> qualifiedNames = new IdentityHashMap<>();
                        Map<DocView, String> classNames = new IdentityHashMap<>();
                        for (DocView docView : docViews) {
                            indicator.checkCanceled();
                            PsiClass declaringClass = docView.getPsiClass();
                            qualifiedNames.put(docView, declaringClass == null ? null : declaringClass.getQualifiedName());
                            classNames.put(docView, declaringClass == null ? "DocView" : declaringClass.getName());
                        }
                        return new PreviewListSnapshot(psiClass.getQualifiedName(), docViews, qualifiedNames, classNames,
                                PreviewCatalogItem.capture(docViews));
                    }));
                } finally {
                    loadIndicators.remove(requestId, indicator);
                }
            }

            @Override
            public void onSuccess() {
                if (isCurrentLoad(requestId) && !showIndexingStatus()) {
                    try {
                        PreviewListSnapshot snapshot = result.get();
                        if (snapshot == null) {
                            showPreviewStatus(DocViewBundle.message("ui.preview.refresh.unavailable"), PreviewForm.this::buildDoc);
                            return;
                        }
                        ownerName = snapshot.ownerName();
                        docViewClassNames = snapshot.classNames();
                        applyDocViewList(snapshot.documents(), snapshot.qualifiedNames(), snapshot.items(), requestId);
                    } catch (RuntimeException exception) {
                        handleLoadFailure(requestId, exception);
                    }
                }
            }

            @Override
            public void onCancel() {
                handleLoadCancellation(requestId);
            }

            @Override
            public void onThrowable(@NotNull Throwable throwable) {
                handleLoadFailure(requestId, throwable);
            }
        }.queue();
    }

    private boolean showIndexingStatus() {
        if (!DumbService.isDumb(project)) return false;
        showPreviewStatus(DocViewBundle.message("ui.preview.refresh.indexing"), this::buildDoc);
        return true;
    }

    private List<DocView> loadDocuments(String target, ProgressIndicator indicator) {
        DocViewService service;
        try {
            service = DocViewService.getInstance(project, psiClass);
        } catch (DocViewException unsupported) {
            if (target != null) return List.of();
            throw unsupported;
        }
        if (psiMethod == null) return service.buildDoc(psiClass, null);
        if (target == null) return psiMethod.isValid() ? service.buildDoc(psiClass, psiMethod) : List.of();

        PsiMethod match = null;
        for (PsiMethod candidate : psiClass.getMethods()) {
            indicator.checkCanceled();
            if (!target.startsWith(candidate.getName() + "(")
                    || !target.equals(PreviewCatalogItem.signature(candidate))) continue;
            if (match != null) return List.of();
            match = candidate;
        }
        return match != null && service.checkMethod(match) ? service.buildDoc(psiClass, match) : List.of();
    }

    private int restoredIndex(List<PreviewCatalogItem> items) {
        if (selectedSignature == null) return items.isEmpty() ? -1 : 0;
        int index = -1;
        for (int i = 0; i < items.size(); i++) {
            if (!selectedSignature.equals(items.get(i).signature())) continue;
            if (index >= 0) return -1;
            index = i;
        }
        return index;
    }

    private void applyDocViewList(@NotNull List<DocView> loadedDocViewList,
                                  @NotNull Map<DocView, String> qualifiedNames,
                                  @NotNull List<PreviewCatalogItem> items,
                                  long requestId) {
        if (!isCurrentLoad(requestId)) {
            return;
        }

        docViewList = List.copyOf(loadedDocViewList);
        docViewQualifiedNames = Collections.unmodifiableMap(new IdentityHashMap<>(qualifiedNames));

        markdownCache.clear();
        currentDocView = null;
        catalogList.setListData(items.toArray(PreviewCatalogItem[]::new));

        int index = restoredIndex(items);
        if (index >= 0) {
            catalogList.setSelectedIndex(index);
            catalogList.ensureIndexIsVisible(index);
        } else if (selectedSignature != null || psiMethod != null) {
            showPreviewStatus(DocViewBundle.message(items.isEmpty()
                    ? "ui.preview.refresh.unavailable" : "ui.preview.refresh.missing"), this::buildDoc);
        } else {
            showPreviewStatus(DocViewBundle.message("ui.preview.empty"));
        }
    }

    private void renderMarkdown(@NotNull DocView docView) {
        if (disposed) {
            return;
        }
        long requestId = renderRequest.incrementAndGet();
        cancelIndicators(renderIndicators);
        currentMarkdownText = null;
        showPreviewStatus(DocViewBundle.message("ui.preview.rendering"));

        String cacheKey = markdownCacheKey();
        CachedMarkdown cached = markdownCache.get(docView);
        String cachedMarkdown = cached != null && cached.version().equals(cacheKey) ? cached.text() : null;

        boolean generateHtml = markdownHtmlPanel != null;
        AtomicReference<RenderResult> result = new AtomicReference<>();
        new Task.Backgroundable(project, DocViewBundle.message("task.docview.markdown"), true) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (ApplicationManager.getApplication().isDispatchThread()) {
                    throw new AssertionError("Markdown preview generation must run outside the dispatch thread");
                }
                indicator.setIndeterminate(true);
                trackIndicator(renderIndicators, requestId, indicator, renderRequest, project);
                try {
                    result.set(ApplicationManager.getApplication().runReadAction((Computable<RenderResult>) () -> {
                        indicator.checkCanceled();
                        if (ApplicationManager.getApplication().isDispatchThread()) {
                            throw new AssertionError("Markdown preview generation must run outside the dispatch thread");
                        }
                        String markdownText = cachedMarkdown != null
                                ? cachedMarkdown
                                : DocViewData.markdownText(project, docView);
                        indicator.checkCanceled();
                        String htmlText = generateHtml
                                ? MarkdownPreviewHtml.render(project, markdownText)
                                : null;
                        indicator.checkCanceled();
                        return new RenderResult(markdownText, htmlText);
                    }));
                } finally {
                    renderIndicators.remove(requestId, indicator);
                }
            }

            @Override
            public void onSuccess() {
                if (isCurrentRender(requestId, docView)) {
                    RenderResult rendered = result.get();
                    try {
                        markdownCache.put(docView, new CachedMarkdown(cacheKey, rendered.markdownText()));
                        applyMarkdown(docView, rendered.markdownText(), rendered.htmlText(), requestId);
                    } catch (RuntimeException exception) {
                        handleRenderFailure(requestId, exception);
                    }
                }
            }

            @Override
            public void onCancel() {
                handleRenderCancellation(requestId);
            }

            @Override
            public void onThrowable(@NotNull Throwable throwable) {
                handleRenderFailure(requestId, throwable);
            }
        }.queue();
    }

    private void applyMarkdown(@NotNull DocView docView,
                               @NotNull String markdownText,
                               @Nullable String htmlText,
                               long requestId) {
        ApplicationManager.getApplication().assertIsDispatchThread();
        if (!isCurrentRender(requestId, docView)) {
            return;
        }

        invalidatePreviewHtml();
        setRetryAction(null);
        currentMarkdownText = markdownText;

        if (markdownHtmlPanel != null) {
            if (htmlText != null) {
                markdownHtmlPanel.setHtml(htmlText, 0);
            } else {
                // The user opened HTML while this source-only render was still in flight.
                queuePreviewHtml(markdownText, true);
            }
        }

        setMarkdownText(markdownText);
        if (restoreScroll != null && markdownEditor != null) {
            markdownEditor.getScrollingModel().scrollVertically(restoreScroll);
            restoreScroll = null;
        }
    }

    private void setRetryAction(@Nullable Runnable action) {
        retryAction = action;
        // A hidden Swing child can still be listed by native accessibility clients.
        recoveryPanel.removeAll();
        if (action != null) recoveryPanel.add(retryButton);
        recoveryPanel.setVisible(action != null);
        retryButton.setVisible(action != null);
        editTemplateLink.setVisible(false);
        editTemplateLink.setAction(null);
    }

    private void showPreviewStatus(@NotNull String message) {
        showPreviewStatus(message, null);
    }

    private void showPreviewStatus(@NotNull String message, @Nullable Runnable retry) {
        ApplicationManager.getApplication().assertIsDispatchThread();
        if (disposed) {
            return;
        }
        invalidatePreviewHtml();
        setRetryAction(retry);
        currentMarkdownText = null;
        setMarkdownText(message);
        queuePreviewHtml(message, false);
    }

    private void queuePreviewHtml(@NotNull String text, boolean documentBody) {
        if (markdownHtmlPanel == null || project.isDisposed()) {
            return;
        }

        long requestId = previewHtmlRequest;
        CancellablePromise<String> promise = ReadAction.nonBlocking(() -> {
                    if (project.isDisposed() || disposed) {
                        throw new ProcessCanceledException();
                    }
                    if (documentBody || !psiClass.isValid()) {
                        return MarkdownPreviewHtml.render(project, text);
                    }
                    VirtualFile sourceFile = psiClass.getContainingFile().getVirtualFile();
                    if (sourceFile == null || !sourceFile.isValid()) {
                        throw new ProcessCanceledException();
                    }
                    return MarkdownUtil.INSTANCE.generateMarkdownHtml(sourceFile, text, project);
                })
                .expireWith(project)
                .expireWith(this)
                .finishOnUiThread(ModalityState.any(), html -> {
                    if (!isCurrentPreviewHtml(requestId, project)) {
                        return;
                    }
                    MarkdownHtmlPanel panel = markdownHtmlPanel;
                    if (panel != null) {
                        panel.setHtml(html, 0);
                    }
                })
                .submit(AppExecutorUtil.getAppExecutorService());
        previewHtmlPromise = promise;
        promise.onError(failure -> {
            if (shouldLogPreviewHtmlFailure(promise, failure)) {
                log.warn("Unable to refresh Doc View HTML preview", failure);
            }
        });
    }

    static boolean shouldLogPreviewHtmlFailure(@NotNull CancellablePromise<?> promise,
                                              @NotNull Throwable failure) {
        return !promise.isCancelled() && !(failure instanceof ProcessCanceledException);
    }

    private void invalidatePreviewHtml() {
        previewHtmlRequest++;
        CancellablePromise<String> promise = previewHtmlPromise;
        previewHtmlPromise = null;
        if (promise != null) {
            promise.cancel();
        }
    }

    private boolean isCurrentPreviewHtml(long requestId, @NotNull Project project) {
        return !disposed && !project.isDisposed() && requestId == previewHtmlRequest;
    }

    private void handleLoadCancellation(long requestId) {
        if (isCurrentLoad(requestId) && !showIndexingStatus()) {
            showPreviewStatus(DocViewBundle.message("ui.preview.load.cancelled"), this::buildDoc);
        }
    }

    private void handleLoadFailure(long requestId, @NotNull Throwable throwable) {
        if (!isCurrentLoad(requestId) || showIndexingStatus()) {
            return;
        }
        showPreviewStatus(DocViewBundle.message("ui.preview.load.failed"), this::buildDoc);
        if (requestId == 1) DocViewNotification.notifyError(project, errorMessage(throwable));
    }

    private void handleRenderCancellation(long requestId) {
        if (isCurrentRender(requestId, currentDocView)) {
            showPreviewStatus(DocViewBundle.message("ui.preview.render.cancelled"), () -> renderMarkdown(currentDocView));
        }
    }

    private void handleRenderFailure(long requestId, @NotNull Throwable throwable) {
        if (!isCurrentRender(requestId, currentDocView)) {
            return;
        }
        if (throwable instanceof ParseErrorException syntax) {
            showTemplateError(requestId, currentDocView, syntax.getLineNumber(), syntax.getColumnNumber());
            return;
        }
        showPreviewStatus(DocViewBundle.message("ui.preview.render.failed"), () -> renderMarkdown(currentDocView));
        if (loadRequest.get() == 1) DocViewNotification.notifyError(project, errorMessage(throwable));
    }

    private void showTemplateError(long requestId, DocView selected, int line, int column) {
        FrameworkEnum framework = selected.getType();
        String name = framework == FrameworkEnum.DUBBO ? "Dubbo" : "Spring";
        String message = line > 0 && column > 0
                ? DocViewBundle.message("ui.preview.template.syntax.location", name, line, column)
                : DocViewBundle.message("ui.preview.template.syntax", name);
        showPreviewStatus(message, () -> renderMarkdown(selected));
        editTemplateLink.setAction(new AbstractAction(DocViewBundle.message("template.preview.edit")) {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (editingTemplate || !isCurrentRender(requestId, selected)) return;
                var configurable = new TemplateConfigurable(project);
                boolean accepted;
                editingTemplate = true;
                try {
                    accepted = ShowSettingsUtil.getInstance().editConfigurable(rootPanel, configurable,
                            () -> configurable.selectTemplateError(framework, line, column));
                } finally {
                    editingTemplate = false;
                }
                if (accepted && isCurrentRender(requestId, selected)) renderMarkdown(selected);
            }
        });
        recoveryPanel.add(editTemplateLink, 0);
        editTemplateLink.setVisible(true);
    }

    private static String errorMessage(@NotNull Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank()
                ? DocViewBundle.message("ui.preview.operation.failed") : message;
    }

    private boolean isCurrentLoad(long requestId) {
        return !disposed && !project.isDisposed() && requestId == loadRequest.get();
    }

    private boolean isCurrentRender(long requestId, @Nullable DocView docView) {
        return !disposed && !project.isDisposed()
                && docView != null && requestId == renderRequest.get() && currentDocView == docView;
    }

    private static void trackIndicator(@NotNull ConcurrentMap<Long, ProgressIndicator> indicators,
                                       long requestId,
                                       @NotNull ProgressIndicator indicator,
                                       @NotNull AtomicLong currentRequest,
                                       @NotNull Project project) {
        indicators.put(requestId, indicator);
        if (requestId != currentRequest.get() || project.isDisposed()) {
            indicator.cancel();
        }
    }

    private void setMarkdownText(@NotNull String markdownText) {
        if (disposed || markdownDocument == null) {
            return;
        }
        WriteCommandAction.runWriteCommandAction(project, () -> {
            // 光标放在顶部
            markdownDocument.setText(markdownText);
        });
    }

    private @Nullable SingleExportSnapshot captureSingleExport() {
        if (!hasBody()) {
            return null;
        }
        return new SingleExportSnapshot(currentDocView.getName(), currentMarkdownText);
    }

    private @Nullable AllExportSnapshot captureAllExport() {
        if (!hasCatalog()) {
            return null;
        }
        return new AllExportSnapshot(Objects.requireNonNullElse(docViewClassNames.get(currentDocView), "DocView"), List.copyOf(docViewList));
    }

    private record RenderResult(@NotNull String markdownText, @Nullable String htmlText) {
    }

    private record PreviewListSnapshot(@Nullable String ownerName,
                                       @NotNull List<DocView> documents,
                                       @NotNull Map<DocView, String> qualifiedNames,
                                       @NotNull Map<DocView, String> classNames,
                                       @NotNull List<PreviewCatalogItem> items) {
        private PreviewListSnapshot {
            documents = List.copyOf(documents);
            qualifiedNames = Collections.unmodifiableMap(new IdentityHashMap<>(qualifiedNames));
            classNames = Collections.unmodifiableMap(new IdentityHashMap<>(classNames));
        }
    }

    private record SingleExportSnapshot(@NotNull String fileName, @NotNull String markdownText) {
    }

    private record AllExportSnapshot(@NotNull String className, @NotNull List<DocView> docViews) {
    }

    private String markdownCacheKey() {
        Settings settings = Settings.getInstance(project);
        TemplateSettings templateSettings = TemplateSettings.getInstance(project);
        long modificationCount = PsiModificationTracker.getInstance(project).getModificationCount();
        int versionHash = Objects.hash(
                settings.getSeparateParam(),
                settings.getPrefixSymbol1(),
                settings.getPrefixSymbol2(),
                templateSettings.getSpringTemplate(),
                templateSettings.getDubboTemplate()
        );
        return modificationCount + ":" + versionHash;
    }
}
