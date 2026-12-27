package com.liuzhihang.doc.view.ui.window;

import com.intellij.diff.DiffManager;
import com.intellij.diff.requests.SimpleDiffRequest;
import com.intellij.ide.ActivityTracker;
import com.intellij.ide.util.treeView.AbstractTreeStructure;
import com.intellij.ide.util.treeView.NodeRenderer;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.CustomShortcutSet;
import com.intellij.openapi.actionSystem.DataSink;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.ComboBox;
import com.intellij.openapi.ui.SimpleToolWindowPanel;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.pom.Navigatable;
import com.intellij.psi.PsiElement;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.PopupHandler;
import com.intellij.ui.ScrollPaneFactory;
import com.intellij.ui.SearchTextField;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.TreeSpeedSearch;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import com.intellij.ui.tree.AsyncTreeModel;
import com.intellij.ui.tree.StructureTreeModel;
import com.intellij.ui.treeStructure.SimpleNode;
import com.intellij.ui.treeStructure.SimpleTree;
import com.intellij.ui.treeStructure.SimpleTreeStructure;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.ui.JBUI;
import com.intellij.util.Alarm;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.action.toolbar.window.ProjectDocumentExportAction;
import com.liuzhihang.doc.view.data.DocViewDataKeys;
import com.liuzhihang.doc.view.ui.window.ProjectSearchResultRenderer.Row;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexListener;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexMarkdownResult;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexStatus;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQuery;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.http.HttpRequestService;
import com.liuzhihang.doc.view.utils.FileEditorOpenSupport;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryResult;
import com.liuzhihang.doc.view.service.document.ProjectDocumentMarkdownResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.datatransfer.StringSelection;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ItemEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseListener;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The Doc View tool window and its project-document search surface. */
public class DocViewWindowPanel extends SimpleToolWindowPanel implements Disposable {

    private static final String TOOL_WINDOW_ID = "Doc View";
    private static final String CATALOG_CARD = "catalog";
    private static final String SEARCH_CARD = "search";

    private volatile RootNode rootNode = new RootNode();

    private final Project project;
    private final SimpleTree catalogTree;
    private final TreeSpeedSearch catalogTreeSpeedSearch;
    private final ToolWindow toolWindow;
    private final StructureTreeModel<AbstractTreeStructure> treeModel;
    private final JLabel inlineStatus = new JBLabel();
    private final DocumentButton generateProjectDocsButton = new DocumentButton(AllIcons.Actions.AddFile,
            DocViewBundle.message("project.library.generate.short"), DocViewBundle.message("project.library.generate"));
    private final DocumentButton searchProjectDocsButton = new DocumentButton(AllIcons.Actions.Find,
            DocViewBundle.message("project.library.search.short"),
            DocViewBundle.message("action.liuzhihang.doc.tool.window.toolbar.action.project.search.text"));
    private final ComboBox<SearchFilter> searchFilter = new ComboBox<>();
    private final JPanel centerCards = new JPanel(new CardLayout());
    private DefaultListModel<Row> searchResultsModel = new DefaultListModel<>();
    private final SearchTextField searchField = new SearchTextField(false) {
        @Override
        protected boolean toClearTextOnEscape() {
            return false; // Esc returns to the catalog. The native clear icon resets the query.
        }
    };
    private final JButton backToCatalogButton = new JButton();
    private final DocumentButton compareSelectedButton = new DocumentButton(AllIcons.Actions.Diff,
            DocViewBundle.message("search.compare.short"), DocViewBundle.message("search.compare.action"));
    private final DocumentButton openSelectedButton = new DocumentButton(AllIcons.FileTypes.Markdown,
            DocViewBundle.message("project.library.open.markdown"));
    private final DocumentButton nextPageButton = new DocumentButton(AllIcons.General.ArrowDown,
            DocViewBundle.message("project.library.search.more"));
    private final JButton clearModuleButton = new JButton();
    private String searchModule;
    private final JButton resetSearchButton = new JButton();
    private final JPanel noMatches = new JPanel(new java.awt.GridBagLayout());
    private final JPanel searchBody = new JPanel(new BorderLayout());
    private final JPanel selectedActions = new JPanel(new BorderLayout(JBUI.scale(6), 0));
    private final JPanel searchActions = new JPanel(new BorderLayout(JBUI.scale(6), 0)) {
        @Override
        public void doLayout() {
            if (getWidth() > 0 && selectedActions.getParent() == this) {
                // Reserve an icon for every action before allocating space for captions.
                boolean paged = nextPageButton.getParent() == this;
                int space = getWidth() - JBUI.scale(paged ? 12 : 6);
                int compare = compareSelectedButton.iconWidth();
                space -= openSelectedButton.fit(space - compare - (paged ? nextPageButton.iconWidth() : 0));
                if (paged) space -= nextPageButton.fit(space - compare);
                compareSelectedButton.fit(space);
            }
            super.doLayout();
        }
    };
    private final JList<Row> searchResults = new JList<>(searchResultsModel) {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    private final JScrollPane searchScroll = ScrollPaneFactory.createScrollPane(searchResults);
    private final JPanel searchCard;
    private final Alarm projectStatusRefreshAlarm;
    private final Alarm liveSearchAlarm = new Alarm(Alarm.ThreadToUse.SWING_THREAD, this);

    private volatile long refreshGeneration;
    private volatile boolean disposed;
    private volatile ProgressIndicator refreshIndicator;
    private volatile long documentStatusGeneration;
    private volatile ProgressIndicator documentStatusIndicator;
    private volatile long documentActionGeneration;
    private volatile ProgressIndicator documentActionIndicator;
    private volatile CompletableFuture<?> documentOpenFuture;
    private long openingIndexRequest = -1;
    private boolean statusRefreshDeferred;
    private volatile String catalogStatusText = "";
    private volatile ProjectStatusText projectStatusText = new ProjectStatusText("");
    private volatile ProjectStatusText projectStatusDetail = new ProjectStatusText("");
    private volatile ProjectDocumentIndexStatus currentDocumentStatus;
    private volatile String announcedCommit;
    private volatile String commitAtSearch;
    private volatile String searchSnapshotId;
    private volatile long rowActionRequest = -1;
    private long selectionRevision;
    private String searchCursor;
    private SearchPosition previousSearch;
    private boolean firstSearchPagePending;
    private boolean nextSearchPagePending;
    private JComponent focusResultsFrom;

    public DocViewWindowPanel(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        super(Boolean.TRUE, Boolean.TRUE);
        this.project = project;
        this.toolWindow = toolWindow;
        projectStatusRefreshAlarm = new Alarm(Alarm.ThreadToUse.POOLED_THREAD, this);

        final ActionManager actionManager = ActionManager.getInstance();
        ActionToolbar actionToolbar = actionManager.createActionToolbar(ActionPlaces.TOOLWINDOW_TOOLBAR_BAR,
                (DefaultActionGroup) actionManager.getAction("liuzhihang.doc.tool.window.toolbar.action"),
                true);
        actionToolbar.setTargetComponent(this);
        setToolbar(actionToolbar.getComponent());

        treeModel = new StructureTreeModel<>(new SimpleTreeStructure() {
            @NotNull
            @Override
            public Object getRootElement() {
                return rootNode;
            }
        }, null, this);
        catalogTree = new SimpleTree(new AsyncTreeModel(treeModel, this));
        initCatalogTree();

        centerCards.add(ScrollPaneFactory.createScrollPane(catalogTree), CATALOG_CARD);
        searchCard = createSearchCard();
        centerCards.add(searchCard, SEARCH_CARD);

        JPanel content = new JPanel(new BorderLayout());
        content.add(createStatusStrip(), BorderLayout.NORTH);
        content.add(centerCards, BorderLayout.CENTER);
        setContent(content);

        catalogTreeSpeedSearch = TreeSpeedSearch.installOn(catalogTree, false,
                TreeSpeedSearch.NODE_PRESENTATION_FUNCTION);
        project.getMessageBus().connect(this).subscribe(ProjectDocumentIndexListener.TOPIC,
                (inputEpoch, committedSnapshotId) -> {
                    // A completed read may already be queued on the EDT ahead of this notification.
                    announcedCommit = committedSnapshotId;
                    ApplicationManager.getApplication().invokeLater(() -> {
                        if (!isUsable()) return;
                        long match = projectStatusDetail.comparisonEpoch();
                        if (match >= 0 && inputEpoch > match) updateProjectStatusDetail("");
                        if (!hasCurrentRows()) {
                            cancelRowAction();
                            updateSearchSelectionState();
                        }
                        scheduleProjectDocumentStatusRefresh();
                    });
                });
        updateCatalogTree();
        refreshProjectDocumentStatus();
    }

    /** Keeps the same button and keyboard bindings when the tool window is resized. */
    private static final class DocumentButton extends JButton {
        private String caption;
        private int expandedWidth;

        private DocumentButton(Icon icon, String text) {
            this(icon, text, text);
        }

        private DocumentButton(Icon icon, String text, String description) {
            super(icon);
            describe(text, description);
        }

        private void describe(String text, String description) {
            if (!text.equals(caption)) {
                caption = text;
                setText(text);
            }
            setToolTipText(description);
            getAccessibleContext().setAccessibleName(description);
        }

        private int iconWidth() {
            return super.getPreferredSize().height;
        }

        private int fit(int available) {
            if (!getText().isEmpty()) expandedWidth = super.getPreferredSize().width;
            String text = available >= expandedWidth ? caption : "";
            if (!text.equals(getText())) setText(text);
            return getPreferredSize().width;
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return "".equals(getText()) ? new Dimension(size.height, size.height) : size;
        }
    }

    private JPanel createStatusStrip() {
        inlineStatus.setBorder(JBUI.Borders.empty(4, 8));
        generateProjectDocsButton.setVisible(false);
        generateProjectDocsButton.addActionListener(event -> ProjectDocumentExportAction.generateProject(project));
        searchProjectDocsButton.setVisible(false);
        searchProjectDocsButton.addActionListener(event -> showProjectSearch());
        initSearchFilter();
        JPanel actions = new JPanel(new BorderLayout());
        actions.add(generateProjectDocsButton, BorderLayout.WEST);
        actions.add(searchProjectDocsButton, BorderLayout.EAST);
        actions.add(searchFilter, BorderLayout.CENTER);
        actions.setBorder(JBUI.Borders.emptyRight(4));
        var layout = new BorderLayout(JBUI.scale(8), 0);
        JPanel strip = new JPanel(layout) {
            private boolean stacked;

            @Override
            public void doLayout() {
                if (getWidth() > 0) {
                    int space = getWidth() - JBUI.scale(4);
                    if (searchFilter.isVisible()) space -= searchFilter.getPreferredSize().width;
                    if (generateProjectDocsButton.isVisible()) {
                        int reserve = searchProjectDocsButton.isVisible() ? searchProjectDocsButton.iconWidth() : 0;
                        space -= generateProjectDocsButton.fit(space - reserve);
                    }
                    if (searchProjectDocsButton.isVisible()) space -= searchProjectDocsButton.fit(space);
                    // Keep the status readable even when Update and the filter are both present.
                    boolean wrap = inlineStatus.isVisible() && space < JBUI.scale(92);
                    if (stacked != wrap) {
                        stacked = wrap;
                        layout.removeLayoutComponent(actions);
                        layout.addLayoutComponent(actions, wrap ? BorderLayout.SOUTH : BorderLayout.EAST);
                        revalidate();
                    }
                }
                super.doLayout();
            }
        };
        strip.add(inlineStatus, BorderLayout.CENTER);
        strip.add(actions, BorderLayout.EAST);
        return strip;
    }

    private record SearchFilter(String label, String framework, String method) {
        @Override public String toString() { return label; }
    }

    private void initSearchFilter() {
        String label = DocViewBundle.message("project.library.search.filter");
        searchFilter.setToolTipText(label);
        searchFilter.getAccessibleContext().setAccessibleName(label);
        searchFilter.addItem(new SearchFilter(DocViewBundle.message("project.library.search.all"), null, null));
        for (String method : List.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "TRACE", "CONNECT")) {
            searchFilter.addItem(new SearchFilter(method, null, method));
        }
        searchFilter.addItem(new SearchFilter("Spring", "spring", null));
        searchFilter.addItem(new SearchFilter("Feign", "feign", null));
        searchFilter.addItem(new SearchFilter("Dubbo", "dubbo", null));
        searchFilter.addItem(new SearchFilter(DocViewBundle.message("project.library.search.interface"), "interface", null));
        searchFilter.setMaximumRowCount(searchFilter.getItemCount());
        searchFilter.setVisible(false);
        searchFilter.addItemListener(event -> {
            if (event.getStateChange() != ItemEvent.SELECTED) return;
            previousSearch = null;
            searchDocuments(null, false);
        });
    }

    private JPanel createSearchCard() {
        JPanel card = new JPanel(new BorderLayout(JBUI.scale(6), JBUI.scale(6)));
        card.setBorder(JBUI.Borders.empty(6));

        String backLabel = DocViewBundle.message("project.library.back.catalog");
        backToCatalogButton.setIcon(AllIcons.Actions.Back);
        int backSize = backToCatalogButton.getPreferredSize().height;
        backToCatalogButton.setPreferredSize(new Dimension(backSize, backSize));
        backToCatalogButton.setToolTipText(backLabel);
        backToCatalogButton.getAccessibleContext().setAccessibleName(backLabel);
        backToCatalogButton.addActionListener(event -> showCatalog());
        JBTextField editor = searchField.getTextEditor();
        editor.getAccessibleContext().setAccessibleName(DocViewBundle.message("project.library.search.query"));
        editor.setToolTipText(DocViewBundle.message("project.library.search.query"));
        editor.getEmptyText().setText(DocViewBundle.message("project.library.search.placeholder"));
        searchField.addDocumentListener(new DocumentAdapter() {
            @Override
            protected void textChanged(@NotNull DocumentEvent event) {
                searchDocuments(null, true);
            }
        });

        JPanel queryRow = new JPanel(new BorderLayout(JBUI.scale(6), 0));
        queryRow.add(backToCatalogButton, BorderLayout.WEST);
        queryRow.add(searchField, BorderLayout.CENTER);
        JPanel header = new JPanel(new BorderLayout());
        header.add(queryRow, BorderLayout.NORTH);
        clearModuleButton.setVisible(false);
        clearModuleButton.addActionListener(event -> filterByModule(null));
        header.add(clearModuleButton, BorderLayout.SOUTH);
        card.add(header, BorderLayout.NORTH);

        searchResults.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        searchResults.addListSelectionListener(event -> {
            selectionRevision++;
            cancelRowAction();
            if (nextSearchPagePending) focusResultsFrom = null;
            if (!event.getValueIsAdjusting()) updateSearchSelectionState();
        });
        searchResults.setCellRenderer(new ProjectSearchResultRenderer());
        searchResults.getAccessibleContext().setAccessibleName(DocViewBundle.message("project.library.search.results"));
        searchResults.setToolTipText("");
        // Handle Up before the IDE's list navigation consumes it at the first row.
        DumbAwareAction.create(event -> {
            int selected = searchResults.getSelectedIndex();
            if (selected <= 0) searchField.requestFocusInWindow();
            else focusSearchResult(selected - 1);
        }).registerCustomShortcutSet(CustomShortcutSet.fromString("UP"), searchResults, this);
        DumbAwareAction.create(event -> {
            int next = searchResults.getSelectedIndex() + 1;
            if (next < searchResultsModel.size()) focusSearchResult(next);
            else if (searchCursor != null) searchDocuments(searchResults, false);
        }).registerCustomShortcutSet(CustomShortcutSet.fromString("DOWN"), searchResults, this);
        editor.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "focus-results");
        var cancelFocusTransfer = new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent event) {
                if (event.getComponent() == focusResultsFrom) focusResultsFrom = null;
            }
        };
        editor.addFocusListener(cancelFocusTransfer);
        searchResults.addFocusListener(cancelFocusTransfer);
        nextPageButton.addFocusListener(cancelFocusTransfer);
        editor.getActionMap().put("focus-results", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (firstSearchPagePending) {
                    focusResultsFrom = editor;
                } else if (noMatches.getParent() != null) {
                    resetSearchButton.requestFocusInWindow();
                } else if (searchSnapshotId != null && !searchResultsModel.isEmpty()) {
                    focusSearchResult(Math.max(searchResults.getSelectedIndex(), 0));
                }
            }
        });
        searchResults.addMouseListener(new PopupHandler() {
            @Override
            public void invokePopup(Component component, int x, int y) {
                int index = searchResults.locationToIndex(new Point(x, y));
                if (index < 0 || !searchResults.getCellBounds(index, index).contains(x, y)) return;
                searchResults.setSelectedIndex(index);
                showResultActions(x, y);
            }
        });
        DumbAwareAction.create(event -> {
            int index = searchResults.getSelectedIndex();
            if (index < 0) return;
            searchResults.ensureIndexIsVisible(index);
            var bounds = searchResults.getCellBounds(index, index);
            showResultActions(bounds.x, bounds.y + bounds.height);
        }).registerCustomShortcutSet(CustomShortcutSet.fromString("shift F10", "CONTEXT_MENU"), searchResults, this);
        searchResults.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    int index = searchResults.locationToIndex(event.getPoint());
                    if (index >= 0 && searchResults.getCellBounds(index, index).contains(event.getPoint())) {
                        searchResults.setSelectedIndex(index);
                        openSelectedMarkdown();
                    }
                }
            }
        });
        searchResults.getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open-project-markdown");
        searchResults.getActionMap().put("open-project-markdown", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                openSelectedMarkdown();
            }
        });
        searchBody.add(searchScroll, BorderLayout.CENTER);
        Box recovery = Box.createVerticalBox();
        var hint = new JBLabel(DocViewBundle.message("project.library.search.adjust"));
        hint.setAlignmentX(Component.CENTER_ALIGNMENT);
        resetSearchButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        resetSearchButton.setAction(new AbstractAction(DocViewBundle.message("project.library.search.reset")) {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                searchField.requestFocusInWindow();
                if (searchField.getText().isEmpty() && searchFilter.getSelectedIndex() == 0) {
                    filterByModule(null); // The only remaining condition produced no matches.
                    return;
                }
                searchModule = null;
                clearModuleButton.setVisible(false);
                // A filter change cancels the debounced text query and loads the unfiltered first page.
                searchField.setText("");
                searchFilter.setSelectedIndex(0);
            }
        });
        resetSearchButton.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "clear-search");
        resetSearchButton.getActionMap().put("clear-search", resetSearchButton.getAction());
        resetSearchButton.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), "focus-query");
        resetSearchButton.getActionMap().put("focus-query", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                searchField.requestFocusInWindow();
            }
        });
        recovery.add(hint);
        recovery.add(Box.createVerticalStrut(JBUI.scale(8)));
        recovery.add(resetSearchButton);
        noMatches.setBorder(JBUI.Borders.emptyTop(12));
        noMatches.add(recovery);
        card.add(searchBody, BorderLayout.CENTER);

        AbstractAction back = new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (searchFilter.isPopupVisible()) searchFilter.hidePopup();
                else showCatalog();
            }
        };
        // Keep Escape scoped to the focusable search controls.
        KeyStroke escape = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        for (JComponent control : List.of(editor, searchResults, searchFilter, backToCatalogButton,
                nextPageButton, compareSelectedButton, openSelectedButton, resetSearchButton, clearModuleButton)) {
            control.getInputMap(JComponent.WHEN_FOCUSED).put(escape, "back-to-catalog");
            control.getActionMap().put("back-to-catalog", back);
        }

        compareSelectedButton.addActionListener(event -> readSelectedMarkdown(MarkdownAction.COMPARE));
        openSelectedButton.addActionListener(event -> openSelectedMarkdown());
        nextPageButton.addActionListener(event -> searchDocuments(nextPageButton, false));
        selectedActions.add(compareSelectedButton, BorderLayout.WEST);
        selectedActions.add(openSelectedButton, BorderLayout.EAST);
        card.add(searchActions, BorderLayout.SOUTH);
        updateSearchControls(false);
        return card;
    }

    /** Initializes the project-document search view without generating or scanning source files. */
    public void showProjectSearch() {
        if (!isUsable()) return;
        rememberSearchPosition();
        getToolbar().setVisible(false);
        ((CardLayout) centerCards.getLayout()).show(centerCards, SEARCH_CARD);
        ActivityTracker.getInstance().inc();
        searchField.requestFocusInWindow();
        searchDocuments(null, false);
    }

    /** Returns to the live API catalog and prevents late search results from changing the panel. */
    public void showCatalog() {
        if (!isUsable()) return;
        cancelDocumentAction();
        rememberSearchPosition();
        clearSearchPage();
        ((CardLayout) centerCards.getLayout()).show(centerCards, CATALOG_CARD);
        getToolbar().setVisible(true);
        // Accessible button presses can skip the input event that invalidates cached action data.
        ActivityTracker.getInstance().inc();
        updateProjectStatusDetail("");
        catalogTree.requestFocusInWindow();
    }

    private record SearchPosition(ProjectDocumentQuery query, String snapshotId, String cursor, DefaultListModel<Row> rows,
                                  int selection, Point scroll) {}

    private void rememberSearchPosition() {
        if (searchSnapshotId == null || searchResultsModel.isEmpty()) return;
        previousSearch = new SearchPosition(currentQuery(null), searchSnapshotId, searchCursor,
                searchResultsModel, searchResults.getSelectedIndex(), searchScroll.getViewport().getViewPosition());
    }

    private void clearSearchPage() {
        searchSnapshotId = null;
        searchCursor = null;
        updateSearchControls(false);
        // Detach loaded pages in constant time. They stay inaccessible until a fresh read verifies the snapshot.
        if (!searchResultsModel.isEmpty()) {
            searchResultsModel = new DefaultListModel<>();
            searchResults.setModel(searchResultsModel);
        }
    }

    /** Opens the verified, on-disk Markdown directory index for the current committed snapshot. */
    public void openProjectDocs() {
        if (!isUsable()) return;
        long request = beginDocumentAction(DocViewBundle.message("project.library.open.pending"));
        openingIndexRequest = request;
        ProgressManager.getInstance().run(new Task.Backgroundable(project,
                DocViewBundle.message("task.project.docs.open"), true) {
            private ProjectDocumentIndexStatus status;
            private ProjectDocumentIndexMarkdownResult result;
            private VirtualFile file;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!registerDocumentAction(request, indicator)) return;
                ProjectDocumentIndexService service = ProjectDocumentIndexService.getInstance(project);
                status = service.status(indicator);
                if (status.indexState() != ProjectDocumentIndexStatus.IndexState.READY
                        || status.snapshotId() == null) return;
                result = service.getIndexMarkdown(status.snapshotId(), indicator);
                file = findVerifiedFile(result.relativePath());
                if (file == null) {
                    throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.IO_ERROR,
                            "The verified project index is not available in the IDE file system",
                            result.relativePath());
                }
            }

            @Override
            public void onSuccess() {
                if (!isCurrentDocumentAction(request)) return;
                documentActionIndicator = null;
                if (result == null) {
                    finishIndexOpen();
                    projectStatusDetail = new ProjectStatusText("");
                    applyDocumentStatus(status);
                    return;
                }
                openVerifiedFile(file, request, result.relativePath(), status);
            }

            @Override
            public void onCancel() {
                if (isCurrentDocumentAction(request)) {
                    documentActionIndicator = null;
                    showQueryError(new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.CANCELLED,
                            "Opening project documentation was cancelled"));
                }
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                if (isCurrentDocumentAction(request)) {
                    documentActionIndicator = null;
                    showQueryError(error);
                }
            }
        });
    }

    CompletableFuture<?> requestEditorOpen(VirtualFile file) {
        return FileEditorOpenSupport.openFocused(project, file);
    }

    private void openVerifiedFile(VirtualFile file, long request, String relativePath,
                                  @Nullable ProjectDocumentIndexStatus openedIndex) {
        if (!isCurrentDocumentAction(request) || file == null) return;
        try {
            var openResult = requestEditorOpen(file);
            documentOpenFuture = openResult;
            FileEditorOpenSupport.whenOpened(project, openResult,
                    () -> isCurrentDocumentAction(request),
                    opened -> {
                        documentOpenFuture = null;
                        String summary = DocViewBundle.message("project.library.opened.short");
                        projectStatusDetail = new ProjectStatusText(
                                DocViewBundle.message("project.library.opened", relativePath), summary, summary);
                        if (openedIndex != null) {
                            finishIndexOpen();
                            applyDocumentStatus(openedIndex);
                        } else {
                            renderInlineStatus();
                        }
                    },
                    error -> {
                        documentOpenFuture = null;
                        showQueryError(new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.IO_ERROR,
                                "The verified Markdown document could not be opened", relativePath));
                    }, this::editorOpenCancelled);
        } catch (RuntimeException error) {
            if (!isCurrentDocumentAction(request)) return;
            if (FileEditorOpenSupport.isCancellation(error)) {
                editorOpenCancelled();
                return;
            }
            showQueryError(new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.IO_ERROR,
                    "The verified Markdown document could not be opened", relativePath));
        }
    }

    private void editorOpenCancelled() {
        documentOpenFuture = null;
        finishIndexOpen();
        updateProjectStatusDetail(DocViewBundle.message("project.library.status.cancelled"));
    }

    private void focusSearchResult(int index) {
        searchResults.setSelectedIndex(index);
        searchResults.ensureIndexIsVisible(index);
        searchResults.requestFocusInWindow();
    }

    private ProjectDocumentQuery currentQuery(String cursor) {
        SearchFilter filter = searchFilter.getItemAt(searchFilter.getSelectedIndex());
        return new ProjectDocumentQuery(searchField.getText(), searchModule, filter.framework(), filter.method(),
                ProjectDocumentQuery.DEFAULT_LIMIT, cursor);
    }

    private void updateSearchControls(boolean offerReset) {
        searchScroll.setVisible(!offerReset);
        showSearchControl(searchBody, noMatches, BorderLayout.NORTH, offerReset);
        showSearchControl(searchActions, nextPageButton, BorderLayout.WEST, !offerReset && searchCursor != null);
        showSearchControl(searchActions, selectedActions, BorderLayout.EAST, !offerReset);
    }

    // Hidden Swing controls can still be announced by native accessibility clients.
    private static void showSearchControl(JPanel parent, JComponent control, String position, boolean visible) {
        if (visible == (control.getParent() == parent)) return;
        if (visible) parent.add(control, position);
        else parent.remove(control);
        parent.revalidate();
        parent.repaint();
    }

    private void searchDocuments(@Nullable JComponent pageSource, boolean afterTyping) {
        if (!isUsable() || !searchCard.isVisible()) return;
        if (pageSource != null && (searchCursor == null || nextSearchPagePending)) return;
        String cursor = pageSource == null ? null : searchCursor;
        ProjectDocumentQuery requestedQuery = currentQuery(cursor);
        if (afterTyping) previousSearch = null;
        if (cursor == null) clearSearchPage();
        long request = beginDocumentAction(DocViewBundle.message("project.library.search.pending"));
        firstSearchPagePending = cursor == null;
        nextSearchPagePending = cursor != null;
        focusResultsFrom = pageSource != null && pageSource.isFocusOwner() ? pageSource : null;
        if (afterTyping) {
            liveSearchAlarm.addRequest(() -> loadSearchPage(request, requestedQuery), 200);
        } else {
            loadSearchPage(request, requestedQuery);
        }
    }

    private void loadSearchPage(long request, ProjectDocumentQuery requestedQuery) {
        if (!isCurrentDocumentAction(request)) return;
        String cursor = requestedQuery.cursor();
        String commitBeforeRead = announcedCommit;
        ProgressManager.getInstance().run(new Task.Backgroundable(project,
                DocViewBundle.message("task.project.docs.search"), true) {
            private ProjectDocumentQueryResult result;
            private List<Row> rows;
            private ProjectDocumentQueryException failure;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!registerDocumentAction(request, indicator)) return;
                try {
                    ProjectDocumentIndexService service = ProjectDocumentIndexService.getInstance(project);
                    result = service.search(requestedQuery, indicator);
                    rows = ProjectSearchResultRenderer.rows(result.items(), requestedQuery.query(), indicator);
                } catch (ProjectDocumentQueryException exception) {
                    failure = exception;
                }
            }

            @Override
            public void onSuccess() {
                if (!isCurrentDocumentAction(request)) return;
                documentActionIndicator = null;
                JComponent origin = focusResultsFrom;
                boolean enterResults = origin != null && origin.isFocusOwner();
                resetSearchNavigation();
                if (failure != null) {
                    if (cursor != null && failure.code() == ProjectDocumentQueryException.Code.CURSOR_STALE) {
                        if (enterResults && origin == nextPageButton) searchField.requestFocusInWindow();
                        searchDocuments(null, false);
                    } else {
                        showQueryError(failure);
                    }
                    return;
                }
                if (result == null) {
                    showQueryError(new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.IO_ERROR,
                            "Project document search returned no result"));
                    return;
                }
                searchSnapshotId = result.indexStatus().snapshotId();
                commitAtSearch = commitBeforeRead;
                if (!hasCurrentRows()) {
                    searchDocuments(null, false);
                    return;
                }
                searchCursor = result.nextCursor();
                boolean advancePage = cursor != null && enterResults && (origin == nextPageButton
                        || searchResults.getSelectedIndex() == searchResultsModel.size() - 1);
                int firstAddedRow = searchResultsModel.size();
                SearchPosition saved = previousSearch;
                previousSearch = null;
                if (cursor == null && saved != null && saved.query().equals(requestedQuery)
                        && saved.snapshotId().equals(searchSnapshotId)) {
                    searchCursor = saved.cursor();
                    searchResultsModel = saved.rows();
                    searchResults.setModel(searchResultsModel);
                    if (saved.selection() >= 0) searchResults.setSelectedIndex(saved.selection());
                    searchScroll.getViewport().setViewPosition(saved.scroll());
                } else {
                    searchResultsModel.addAll(rows);
                }
                updateSearchControls(result.totalMatched() == 0 && (!requestedQuery.query().isBlank()
                        || requestedQuery.module() != null || requestedQuery.framework() != null || requestedQuery.httpMethod() != null));
                String searchMessage = result.totalMatched() == 0
                        ? DocViewBundle.message("project.library.search.no.results")
                        : DocViewBundle.message("project.library.search.ready",
                                searchResultsModel.size(), result.totalMatched());
                applyDocumentStatus(result.indexStatus());
                updateProjectStatusDetail(searchMessage);
                if (!rows.isEmpty() && (advancePage
                        || (cursor == null && enterResults))) {
                    focusSearchResult(advancePage ? firstAddedRow : Math.max(searchResults.getSelectedIndex(), 0));
                }
            }

            @Override
            public void onCancel() {
                if (isCurrentDocumentAction(request)) {
                    documentActionIndicator = null;
                    resetSearchNavigation();
                    showQueryError(new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.CANCELLED,
                            "Project document search was cancelled"));
                }
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                if (isCurrentDocumentAction(request)) {
                    documentActionIndicator = null;
                    resetSearchNavigation();
                    showQueryError(error);
                }
            }
        });
    }

    private void filterByModule(@Nullable String name) {
        previousSearch = null;
        searchModule = name;
        clearModuleButton.setVisible(name != null);
        if (name != null) clearModuleButton.setText(DocViewBundle.message("search.module.clear", name));
        searchField.requestFocusInWindow();
        searchDocuments(null, false);
    }

    private void showResultActions(int x, int y) {
        var group = resultActions();
        if (group == null) return;
        ActionManager.getInstance().createActionPopupMenu(ActionPlaces.TOOLWINDOW_CONTENT, group)
                .getComponent().show(searchResults, x, y);
    }

    @Nullable DefaultActionGroup resultActions() {
        Row row = searchResults.getSelectedValue();
        if (!isUsable() || !hasCurrentRows() || row == null) return null;
        var group = new DefaultActionGroup();
        var entry = row.entry();
        addResultAction(group, row, "project.library.open.markdown", AllIcons.FileTypes.Markdown, this::openSelectedMarkdown);
        addResultAction(group, row, "search.compare.action", AllIcons.Actions.Diff,
                () -> readSelectedMarkdown(MarkdownAction.COMPARE));
        addResultAction(group, row, "search.source", AllIcons.Actions.EditSource, () -> useSource(row, false));
        if ("spring".equals(entry.framework()) || "feign".equals(entry.framework())) {
            addResultAction(group, row, "search.http", AllIcons.FileTypes.Http, () -> useSource(row, true));
        }
        group.addSeparator();
        if (entry.httpPath() != null && !entry.httpPath().isBlank()) {
            addResultAction(group, row, "search.copy.path", AllIcons.Actions.Copy, () -> {
                cancelDocumentAction();
                copyText(entry.httpPath());
            });
        }
        addResultAction(group, row, "search.copy.markdown", AllIcons.Actions.Copy, () -> readSelectedMarkdown(MarkdownAction.COPY));
        if (searchModule == null) {
            group.addSeparator();
            addResultAction(group, row, "search.module.only", AllIcons.Nodes.Module, () -> filterByModule(entry.identity().module()));
        }
        return group;
    }

    private void addResultAction(DefaultActionGroup group, Row row, String key, Icon icon, Runnable action) {
        long revision = selectionRevision;
        group.add(DumbAwareAction.create(DocViewBundle.message(key), icon, event -> {
            if (isUsable() && revision == selectionRevision && hasCurrentRows()
                    && row == searchResults.getSelectedValue()) action.run();
        }));
    }

    private void useSource(Row row, boolean http) {
        if (DumbService.isDumb(project)) {
            updateProjectStatusDetail(DocViewBundle.message("search.source.indexing"));
            return;
        }
        long request = beginRowAction("");
        ReadAction.nonBlocking(() -> ProjectSearchSource.resolve(project, row.entry()))
                .withDocumentsCommitted(project)
                .expireWith(this)
                .expireWhen(() -> !isCurrentDocumentAction(request))
                .finishOnUiThread(ModalityState.defaultModalityState(), method -> {
                    if (!isCurrentDocumentAction(request) || row != searchResults.getSelectedValue()) return;
                    if (DumbService.isDumb(project)) {
                        updateProjectStatusDetail(DocViewBundle.message("search.source.indexing"));
                    } else if (method == null || !method.isValid() || !method.canNavigate()) {
                        updateProjectStatusDetail(DocViewBundle.message("search.source.missing"));
                    } else if (http) {
                        HttpRequestService.getInstance(project).generate(method);
                    } else {
                        method.navigate(true);
                    }
                }).submit(AppExecutorUtil.getAppExecutorService());
    }

    private void copyText(String text) {
        CopyPasteManager.getInstance().setContents(new StringSelection(text));
        updateProjectStatusDetail(DocViewBundle.message("search.copied"));
    }

    private void openSelectedMarkdown() {
        readSelectedMarkdown(MarkdownAction.OPEN);
    }

    private enum MarkdownAction { OPEN, COPY, COMPARE }

    private void readSelectedMarkdown(MarkdownAction action) {
        if (!isUsable() || !searchResults.isEnabled() || !hasCurrentRows()) return;
        Row selected = searchResults.getSelectedValue();
        String expectedSnapshot = searchSnapshotId;
        if (selected == null || expectedSnapshot == null) {
            updateProjectStatusDetail(DocViewBundle.message("project.library.search.select.result"));
            return;
        }
        if (action == MarkdownAction.COMPARE && DumbService.isDumb(project)) {
            beginRowAction(DocViewBundle.message("search.source.indexing"));
            return;
        }
        String apiId = selected.entry().apiId();
        String label = DocViewBundle.message(switch (action) {
            case OPEN -> "task.project.docs.open";
            case COPY -> "search.copy.markdown";
            case COMPARE -> "search.compare.action";
        });
        long request = beginRowAction(action == MarkdownAction.OPEN
                ? DocViewBundle.message("project.library.open.pending") : label);
        ProgressManager.getInstance().run(new Task.Backgroundable(project, label, true) {
            private ProjectDocumentMarkdownResult result;
            private ProjectSearchComparison comparison;
            private long inputEpoch;
            private VirtualFile file;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!registerDocumentAction(request, indicator)) return;
                var index = ProjectDocumentIndexService.getInstance(project);
                if (action == MarkdownAction.COMPARE) {
                    String current = ReadAction.nonBlocking(() -> {
                                inputEpoch = index.captureInputEpoch();
                                var method = ProjectSearchSource.resolve(project, selected.entry());
                                return ProjectSearchSource.markdown(method);
                            })
                            .withDocumentsCommitted(project).expireWith(DocViewWindowPanel.this)
                            .expireWhen(() -> !isCurrentDocumentAction(request))
                            .wrapProgress(indicator).executeSynchronously();
                    indicator.checkCanceled();
                    // Recheck the selected snapshot after waiting for PSI and rendering. The page
                    // can change outside this IDE without advancing the project's input epoch.
                    var verified = index.getMarkdown(apiId, expectedSnapshot, indicator);
                    String snapshot = ProjectSearchComparison.snapshot(project, selected.entry(), verified);
                    if (current != null) comparison = new ProjectSearchComparison(snapshot, current);
                    return;
                }
                result = index.getMarkdown(apiId, expectedSnapshot, indicator);
                if (action == MarkdownAction.COPY) return;
                file = findVerifiedFile(result.relativePath());
                if (file == null) {
                    throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.IO_ERROR,
                            "The verified API Markdown is not available in the IDE file system",
                            result.relativePath());
                }
            }

            @Override
            public void onSuccess() {
                if (!isCurrentDocumentAction(request)) return;
                documentActionIndicator = null;
                if (selected != searchResults.getSelectedValue()) {
                    updateProjectStatusDetail("");
                } else if (action == MarkdownAction.COPY) {
                    copyText(result.markdown());
                } else if (action == MarkdownAction.COMPARE) {
                    if (DumbService.isDumb(project)) {
                        updateProjectStatusDetail(DocViewBundle.message("search.source.indexing"));
                    } else if (comparison == null
                            || !ProjectDocumentIndexService.getInstance(project).isInputEpochCurrent(inputEpoch)) {
                        updateProjectStatusDetail(DocViewBundle.message("search.compare.unavailable"));
                    } else if (comparison.snapshot().equals(comparison.current())) {
                        String full = DocViewBundle.message("search.compare.same");
                        projectStatusDetail = new ProjectStatusText(full, full,
                                DocViewBundle.message("search.compare.same.short"), inputEpoch);
                        renderInlineStatus();
                    } else {
                        updateProjectStatusDetail("");
                        var diff = comparison.request(project, selected.entry().identity().fullSignature());
                        if (isCurrentDocumentAction(request)) showComparison(diff);
                    }
                } else {
                    openVerifiedFile(file, request, result.relativePath(), null);
                }
            }

            @Override
            public void onCancel() {
                if (isCurrentDocumentAction(request)) {
                    documentActionIndicator = null;
                    if (action == MarkdownAction.COMPARE) {
                        updateProjectStatusDetail(DocViewBundle.message("search.compare.cancelled"));
                    } else {
                        showQueryError(new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.CANCELLED,
                                "Opening API Markdown was cancelled"));
                    }
                }
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                if (isCurrentDocumentAction(request)) {
                    documentActionIndicator = null;
                    if (action != MarkdownAction.COMPARE) {
                        showQueryError(error);
                    } else if (error instanceof ProjectDocumentQueryException) {
                        updateProjectStatusDetail(queryErrorMessage(error));
                    } else {
                        updateProjectStatusDetail(DocViewBundle.message(DumbService.isDumb(project)
                                ? "search.source.indexing" : "search.compare.unavailable"));
                    }
                }
            }
        });
    }

    void showComparison(SimpleDiffRequest request) {
        DiffManager.getInstance().showDiff(project, request);
    }

    private VirtualFile findVerifiedFile(String relativePath) {
        String basePath = project.getBasePath();
        if (basePath == null || relativePath == null || relativePath.isBlank()) return null;
        Path documentRoot = Path.of(basePath).resolve(ProjectDocumentIndexService.DOCUMENT_ROOT).normalize();
        Path target = documentRoot.resolve(relativePath).normalize();
        if (!target.startsWith(documentRoot)) {
            throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.INDEX_INCONSISTENT,
                    "The verified document path leaves the project document root", relativePath);
        }
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target);
    }

    private void resetSearchNavigation() {
        firstSearchPagePending = false;
        nextSearchPagePending = false;
        focusResultsFrom = null;
    }

    private void finishIndexOpen() {
        openingIndexRequest = -1;
        if (statusRefreshDeferred) {
            statusRefreshDeferred = false;
            scheduleProjectDocumentStatusRefresh();
        }
    }

    // Input edits and cache changes also publish the last local commit. A fresh disk read
    // can legitimately show another snapshot, so only a different, later commit supersedes it.
    private boolean hasCurrentRows() {
        String commit = announcedCommit;
        String snapshot = searchSnapshotId;
        return snapshot != null && (Objects.equals(commit, commitAtSearch) || snapshot.equals(commit));
    }

    private long beginRowAction(String detail) {
        rowActionRequest = beginDocumentAction(detail);
        return rowActionRequest;
    }

    private void cancelRowAction() {
        if (rowActionRequest != documentActionGeneration) return;
        cancelDocumentAction();
        updateProjectStatusDetail("");
    }

    private long beginDocumentAction(String detail) {
        long request = cancelDocumentAction();
        updateProjectStatusDetail(detail);
        return request;
    }

    private synchronized boolean registerDocumentAction(long request, ProgressIndicator indicator) {
        if (!isCurrentDocumentAction(request)) {
            indicator.cancel();
            return false;
        }
        documentActionIndicator = indicator;
        return true;
    }

    private boolean isCurrentDocumentAction(long request) {
        return isUsable() && request == documentActionGeneration
                && (request != rowActionRequest || hasCurrentRows());
    }

    private long cancelDocumentAction() {
        finishIndexOpen();
        resetSearchNavigation();
        liveSearchAlarm.cancelAllRequests();
        long request = ++documentActionGeneration;
        cancelPendingEditorOpen();
        ProgressIndicator previous = documentActionIndicator;
        documentActionIndicator = null;
        if (previous != null) previous.cancel();
        return request;
    }

    private void cancelPendingEditorOpen() {
        CompletableFuture<?> pending = documentOpenFuture;
        documentOpenFuture = null;
        if (pending != null) pending.cancel(true);
    }

    private void refreshProjectDocumentStatus() {
        if (!isUsable()) return;
        String commitBeforeRead = announcedCommit;
        long request = ++documentStatusGeneration;
        ProgressIndicator previous = documentStatusIndicator;
        documentStatusIndicator = null;
        if (previous != null) previous.cancel();
        if (currentDocumentStatus == null) {
            projectStatusText = new ProjectStatusText(DocViewBundle.message("project.library.status.loading"));
            renderInlineStatus();
        }
        ProgressManager.getInstance().run(new Task.Backgroundable(project,
                DocViewBundle.message("task.project.docs.status"), true) {
            private ProjectDocumentIndexStatus result;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!registerStatusIndicator(request, indicator)) return;
                result = ProjectDocumentIndexService.getInstance(project).status(indicator);
            }

            @Override
            public void onSuccess() {
                if (!isCurrentStatusRequest(request)) return;
                documentStatusIndicator = null;
                if (result != null && searchSnapshotId != null && searchSnapshotId.equals(result.snapshotId())) {
                    commitAtSearch = commitBeforeRead;
                }
                applyDocumentStatus(result);
            }

            @Override
            public void onCancel() {
                if (isCurrentStatusRequest(request)) {
                    documentStatusIndicator = null;
                    projectStatusText = new ProjectStatusText(DocViewBundle.message("project.library.status.cancelled"));
                    renderInlineStatus();
                }
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                if (isCurrentStatusRequest(request)) {
                    documentStatusIndicator = null;
                    projectStatusText = new ProjectStatusText(queryErrorMessage(error));
                    renderInlineStatus();
                }
            }
        });
    }

    private void scheduleProjectDocumentStatusRefresh() {
        if (!isUsable()) return;
        projectStatusRefreshAlarm.cancelAllRequests();
        projectStatusRefreshAlarm.addRequest(() -> ApplicationManager.getApplication().invokeLater(() -> {
            if (isUsable()) refreshProjectDocumentStatus();
        }), 150);
    }

    private synchronized boolean registerStatusIndicator(long request, ProgressIndicator indicator) {
        if (!isCurrentStatusRequest(request)) {
            indicator.cancel();
            return false;
        }
        documentStatusIndicator = indicator;
        return true;
    }

    private boolean isCurrentStatusRequest(long request) {
        return isUsable() && request == documentStatusGeneration;
    }

    private void applyDocumentStatus(ProjectDocumentIndexStatus status) {
        if (!isUsable() || status == null) return;
        // Refreshing search uses the same action slot as Open Project Docs. Never cancel that explicit open.
        if (openingIndexRequest == documentActionGeneration) {
            statusRefreshDeferred = true;
            return;
        }
        boolean wasUnavailable = currentDocumentStatus != null && currentDocumentStatus.snapshotId() == null;
        currentDocumentStatus = status;
        boolean notGenerated = status.indexState() == ProjectDocumentIndexStatus.IndexState.NOT_GENERATED;
        boolean stale = status.indexState() == ProjectDocumentIndexStatus.IndexState.READY
                && status.freshness() == ProjectDocumentIndexStatus.Freshness.STALE;
        generateProjectDocsButton.setVisible(notGenerated || stale);
        generateProjectDocsButton.describe(DocViewBundle.message(stale ? "search.update" : "project.library.generate.short"),
                DocViewBundle.message(stale ? "action.liuzhihang.doc.tool.window.toolbar.action.project.export.text"
                        : "project.library.generate"));
        String base = switch (status.indexState()) {
            case NOT_GENERATED -> DocViewBundle.message("project.library.status.not.generated");
            case UNSUPPORTED_SCHEMA -> DocViewBundle.message("project.library.status.unsupported");
            case INVALID -> DocViewBundle.message("project.library.status.invalid");
            case INCONSISTENT -> DocViewBundle.message("project.library.status.inconsistent");
            case READY -> switch (status.freshness()) {
                case CURRENT -> DocViewBundle.message("project.library.status.current");
                case STALE -> DocViewBundle.message("project.library.status.stale");
                case UNKNOWN -> DocViewBundle.message("project.library.status.unknown");
            };
        };
        String compact = status.indexState() == ProjectDocumentIndexStatus.IndexState.READY
                ? DocViewBundle.message(switch (status.freshness()) {
                    case CURRENT -> "project.library.search.freshness.current";
                    case STALE -> "project.library.search.freshness.stale";
                    case UNKNOWN -> "project.library.search.freshness.unknown";
                })
                : base;
        String total = status.entryCount() == null ? ""
                : DocViewBundle.message("project.library.status.entries", status.entryCount());
        String unsaved = Boolean.TRUE.equals(status.hasUnsavedDocuments())
                ? DocViewBundle.message("project.library.status.unsaved") : "";
        String full = joinStatus(base, total, unsaved);
        String catalog = status.indexState() == ProjectDocumentIndexStatus.IndexState.READY
                ? joinStatus(total, compact, unsaved) : full;
        projectStatusText = new ProjectStatusText(full, catalog, compact);
        if (previousSearch != null && !previousSearch.snapshotId().equals(status.snapshotId())) previousSearch = null;
        if (searchCard.isVisible() && searchSnapshotId != null && !searchSnapshotId.equals(status.snapshotId())) {
            if (status.snapshotId() != null) {
                searchDocuments(null, false);
                return;
            }
            cancelDocumentAction();
            clearSearchPage();
            projectStatusDetail = new ProjectStatusText("");
        } else if (searchCard.isVisible() && wasUnavailable && status.snapshotId() != null
                && searchSnapshotId == null && !firstSearchPagePending) {
            searchDocuments(null, false);
            return;
        }
        renderInlineStatus();
    }

    private void showQueryError(Throwable error) {
        if (!isUsable()) return;
        finishIndexOpen();
        previousSearch = null;
        if (error instanceof ProjectDocumentQueryException query) {
            if (query.code() == ProjectDocumentQueryException.Code.SNAPSHOT_CHANGED && searchSnapshotId != null) {
                searchDocuments(null, false);
                return;
            }
            var unavailable = switch (query.code()) {
                case INDEX_NOT_FOUND -> ProjectDocumentIndexStatus.IndexState.NOT_GENERATED;
                case INDEX_INVALID -> ProjectDocumentIndexStatus.IndexState.INVALID;
                case UNSUPPORTED_SCHEMA -> ProjectDocumentIndexStatus.IndexState.UNSUPPORTED_SCHEMA;
                default -> null;
            };
            if (unavailable != null) {
                projectStatusDetail = new ProjectStatusText("");
                applyDocumentStatus(new ProjectDocumentIndexStatus(unavailable, ProjectDocumentIndexStatus.Freshness.UNKNOWN,
                        null, null, null, null, query.code().name()));
                return;
            }
        }
        updateProjectStatusDetail(queryErrorMessage(error));
    }

    private String queryErrorMessage(Throwable error) {
        if (error instanceof ProjectDocumentQueryException query) {
            return switch (query.code()) {
                case INDEX_NOT_FOUND -> DocViewBundle.message("project.library.status.not.generated");
                case UNSUPPORTED_SCHEMA -> DocViewBundle.message("project.library.status.unsupported");
                case INDEX_INVALID -> DocViewBundle.message("project.library.status.invalid");
                case INDEX_INCONSISTENT -> DocViewBundle.message("project.library.status.inconsistent");
                case BUSY -> DocViewBundle.message("project.export.already.running");
                case CANCELLED -> DocViewBundle.message("project.library.status.cancelled");
                case TIMEOUT -> DocViewBundle.message("project.library.status.timeout");
                case SNAPSHOT_CHANGED, CURSOR_STALE -> DocViewBundle.message("project.library.status.snapshot.changed");
                case API_NOT_FOUND -> DocViewBundle.message("project.library.status.api.missing");
                case LIMIT_EXCEEDED -> DocViewBundle.message("project.library.status.limit");
                case IO_ERROR -> DocViewBundle.message("project.library.open.failed");
                case INVALID_ARGUMENT, PROJECT_NOT_OPEN -> DocViewBundle.message("project.library.status.failed");
            };
        }
        return DocViewBundle.message("project.library.status.failed");
    }

    private void updateProjectStatusDetail(String text) {
        projectStatusDetail = new ProjectStatusText(text == null ? "" : text);
        renderInlineStatus();
    }

    private void renderInlineStatus() {
        if (!SwingUtilities.isEventDispatchThread()) {
            ApplicationManager.getApplication().invokeLater(this::renderInlineStatus);
            return;
        }
        ProjectStatusText status = projectStatusText;
        ProjectStatusText detail = projectStatusDetail;
        // A failed row read can also set the index status. Keep the version with counts in the tooltip.
        if (!detail.full().isEmpty() && detail.full().equals(status.search())) {
            detail = new ProjectStatusText("");
        }
        boolean searching = searchCard.isVisible();
        searchFilter.setVisible(searching && (currentDocumentStatus == null
                || currentDocumentStatus.indexState() != ProjectDocumentIndexStatus.IndexState.NOT_GENERATED));
        searchProjectDocsButton.setVisible(!searching && currentDocumentStatus != null
                && currentDocumentStatus.snapshotId() != null);
        String fullText = searching
                ? joinStatus(detail.full(), status.full())
                : joinStatus(catalogStatusText, detail.full(), status.full());
        String visibleText = searching
                ? joinStatus(detail.search(), status.search())
                : joinStatus(catalogStatusText, detail.catalog(), status.catalog());
        inlineStatus.setText(visibleText);
        inlineStatus.setToolTipText(fullText.isEmpty() ? null : fullText);
        inlineStatus.getAccessibleContext().setAccessibleDescription(inlineStatus.getToolTipText());
        inlineStatus.setVisible(!visibleText.isEmpty() || generateProjectDocsButton.isVisible());
        updateSearchSelectionState();
    }

    private static String joinStatus(String... parts) {
        return Stream.of(parts).filter(part -> !part.isBlank()).distinct().collect(Collectors.joining(" · "));
    }

    private record ProjectStatusText(String full, String catalog, String search, long comparisonEpoch) {
        private ProjectStatusText(String full, String catalog, String search) {
            this(full, catalog, search, -1);
        }

        private ProjectStatusText(String text) {
            this(text, text, text);
        }
    }

    private void updateSearchSelectionState() {
        if (openSelectedButton == null) return;
        searchResults.setEnabled(hasCurrentRows());
        boolean selected = isUsable() && searchResults.isEnabled() && searchResults.getSelectedValue() != null;
        compareSelectedButton.setEnabled(selected);
        openSelectedButton.setEnabled(selected);
        nextPageButton.setEnabled(isUsable() && searchCursor != null);
    }

    private boolean isUsable() {
        return !disposed && !project.isDisposed() && !toolWindow.isDisposed();
    }

    private static final class CatalogRenderer extends NodeRenderer {
        @Override
        public void append(@NotNull String text, @NotNull SimpleTextAttributes attributes, boolean mainText) {
            if (mySelected && (attributes == SimpleTextAttributes.GRAYED_ATTRIBUTES
                    || attributes == SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)) {
                attributes = new SimpleTextAttributes(attributes.getStyle(), null);
            }
            super.append(text, attributes, mainText);
        }
    }

    private void initCatalogTree() {
        catalogTree.setCellRenderer(new CatalogRenderer());
        catalogTree.setRootVisible(false);
        catalogTree.setShowsRootHandles(true);
        catalogTree.getEmptyText().clear();
        catalogTree.setBorder(BorderFactory.createEmptyBorder());
        catalogTree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        PopupHandler.installPopupMenu(catalogTree, "liuzhihang.doc.tool.window.catalog.action", ActionPlaces.TOOLWINDOW_CONTENT);
    }

    public void updateCatalogTree() {
        if (!isUsable()) return;
        long request = beginRefresh();
        DumbService.getInstance(project).smartInvokeLater(() -> {
            if (isCurrentRefresh(request)) doUpdateCatalogTree(request);
        });
    }

    private synchronized long beginRefresh() {
        long request = ++refreshGeneration;
        ProgressIndicator previous = refreshIndicator;
        refreshIndicator = null;
        if (previous != null) previous.cancel();
        setCatalogStatus(DocViewBundle.message(DumbService.isDumb(project)
                ? "catalog.status.indexing" : "catalog.status.searching"));
        return request;
    }

    private boolean isCurrentRefresh(long request) {
        return isUsable() && request == refreshGeneration;
    }

    private synchronized boolean registerRefreshIndicator(long request, ProgressIndicator indicator) {
        if (!isCurrentRefresh(request)) {
            indicator.cancel();
            return false;
        }
        refreshIndicator = indicator;
        return true;
    }

    private void doUpdateCatalogTree(long request) {
        setCatalogStatus(DocViewBundle.message("catalog.status.searching"));
        ProgressManager.getInstance().run(new Task.Backgroundable(project,
                DocViewBundle.message("task.catalog.search"), true) {
            private RootNode result;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!registerRefreshIndicator(request, indicator)) return;
                result = ApplicationManager.getApplication().runReadAction((com.intellij.openapi.util.Computable<RootNode>) () -> {
                    indicator.checkCanceled();
                    RootNode snapshot = new RootNode();
                    snapshot.updateNode(project);
                    indicator.checkCanceled();
                    return snapshot;
                });
            }

            @Override
            public void onSuccess() {
                completeRefresh(request, result, null, false);
            }

            @Override
            public void onCancel() {
                completeRefresh(request, null, null, true);
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                completeRefresh(request, null, error, false);
            }
        });
    }

    private void completeRefresh(long request, RootNode result, Throwable failure, boolean cancelled) {
        if (!isCurrentRefresh(request)) return;
        refreshIndicator = null;
        if (cancelled) {
            setCatalogStatus(DocViewBundle.message("catalog.status.cancelled"));
        } else if (failure != null || result == null) {
            setCatalogStatus(DocViewBundle.message("catalog.status.failed"));
        } else {
            rootNode = result;
            ActivityTracker.getInstance().inc();
            setCatalogStatus("");
            if (result.getChildCount() == 0) {
                catalogTree.getEmptyText().setText(DocViewBundle.message("catalog.status.empty"));
            }
            treeModel.invalidateAsync();
        }
    }

    private void setCatalogStatus(String text) {
        catalogStatusText = text;
        catalogTree.getEmptyText().setText(text);
        renderInlineStatus();
    }

    static PsiElement sourceElement(SimpleNode node) {
        PsiElement element = node instanceof MethodNode method ? method.getPsiMethod()
                : node instanceof ClassNode type ? type.getPsiClass() : null;
        return element != null && element.isValid() ? element : null;
    }

    public static void openProjectDocuments(@NotNull Project project) {
        runWhenPanelAvailable(project, DocViewWindowPanel::openProjectDocs);
    }

    public static void showProjectDocumentSearch(@NotNull Project project) {
        runWhenPanelAvailable(project, DocViewWindowPanel::showProjectSearch);
    }

    public static void setProjectDocumentStatus(@NotNull Project project, @NotNull String message) {
        if (project.isDisposed()) return;
        ApplicationManager.getApplication().invokeLater(() -> {
            DocViewWindowPanel panel = findPanel(project);
            if (panel != null && panel.isUsable()) panel.updateProjectStatusDetail(message);
        });
    }

    private static void runWhenPanelAvailable(Project project, Consumer<DocViewWindowPanel> operation) {
        if (project.isDisposed()) return;
        ToolWindow window = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID);
        if (window == null || window.isDisposed()) return;
        window.activate(() -> ApplicationManager.getApplication().invokeLater(() -> {
            DocViewWindowPanel panel = findPanel(project);
            if (panel != null && panel.isUsable()) operation.accept(panel);
        }));
    }

    private static DocViewWindowPanel findPanel(Project project) {
        if (project.isDisposed()) return null;
        ToolWindow window = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID);
        if (window == null || window.isDisposed()) return null;
        for (var content : window.getContentManager().getContents()) {
            if (content.getComponent() instanceof DocViewWindowPanel panel) return panel;
        }
        return null;
    }

    @Override
    public void dispose() {
        ProgressIndicator refresh;
        ProgressIndicator status;
        ProgressIndicator action;
        synchronized (this) {
            if (disposed) return;
            disposed = true;
            refreshGeneration++;
            documentStatusGeneration++;
            documentActionGeneration++;
            refresh = refreshIndicator;
            status = documentStatusIndicator;
            action = documentActionIndicator;
            refreshIndicator = null;
            documentStatusIndicator = null;
            documentActionIndicator = null;
        }
        cancelPendingEditorOpen();
        if (refresh != null) refresh.cancel();
        if (status != null) status.cancel();
        if (action != null) action.cancel();
        projectStatusRefreshAlarm.cancelAllRequests();
        liveSearchAlarm.cancelAllRequests();

        var application = ApplicationManager.getApplication();
        if (application.isDispatchThread()) {
            disposeCatalogTree();
        } else {
            application.invokeAndWait(this::disposeCatalogTree, ModalityState.any());
        }
    }

    private void disposeCatalogTree() {
        ApplicationManager.getApplication().assertIsDispatchThread();
        previousSearch = null;
        searchResultsModel.clear();
        catalogTreeSpeedSearch.hidePopup();
        catalogTree.clearSelection();
        catalogTree.setModel(new DefaultTreeModel(new DefaultMutableTreeNode()));
        for (MouseListener listener : catalogTree.getMouseListeners()) {
            catalogTree.removeMouseListener(listener);
        }
        catalogTree.setUI(null);
        catalogTree.setCellRenderer(null);
        Container parent = catalogTree.getParent();
        if (parent != null) {
            parent.remove(catalogTree);
            parent.revalidate();
            parent.repaint();
        }
    }

    @Override
    public void uiDataSnapshot(@NotNull DataSink sink) {
        super.uiDataSnapshot(sink);
        sink.set(CommonDataKeys.PROJECT, project);
        if (searchCard != null && searchCard.isVisible()) return;
        sink.set(DocViewDataKeys.WINDOW_PANE, this);
        sink.set(DocViewDataKeys.WINDOW_ROOT_NODE, rootNode);
        sink.set(DocViewDataKeys.WINDOW_CATALOG_TREE, catalogTree);
        sink.set(DocViewDataKeys.WINDOW_TOOLBAR, getToolbar());
        SimpleNode selected = catalogTree.getSelectedNode();
        sink.lazy(CommonDataKeys.PSI_ELEMENT, () -> sourceElement(selected));
        sink.lazy(CommonDataKeys.NAVIGATABLE, () -> {
            PsiElement element = sourceElement(selected);
            return element instanceof Navigatable navigatable ? navigatable : null;
        });
    }
}
