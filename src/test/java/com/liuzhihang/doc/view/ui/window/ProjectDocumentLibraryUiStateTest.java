package com.liuzhihang.doc.view.ui.window;

import com.intellij.ide.ActivityTracker;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionUiKind;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.DataSink;
import com.intellij.openapi.actionSystem.KeyboardShortcut;
import com.intellij.openapi.actionSystem.ex.ActionUtil;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.ui.SearchTextField;
import com.intellij.ui.SimpleColoredComponent;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.JBUI;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.data.DocViewDataKeys;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.ApiData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.EntryData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.ExamplesData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.FileData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.IdentityData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.IndexData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.SourceData;
import com.liuzhihang.doc.view.service.document.DocumentStoreLocks;
import com.liuzhihang.doc.view.service.document.ProjectDocumentFormat;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexStatus;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import javax.swing.JTree;
import javax.swing.JViewport;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.EventQueue;
import java.awt.DefaultKeyboardFocusManager;
import java.awt.KeyboardFocusManager;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Drives the project-document UI through visible controls and public index-service events. */
public final class ProjectDocumentLibraryUiStateTest extends LightJavaCodeInsightFixtureTestCase {

    private String oldAsyncProperty;
    private Path documentRoot;
    private ProjectDocumentIndexService indexService;
    private DocViewWindowPanel panel;
    private CompletableFuture<Void> controlledOpen;
    private boolean cancelOpenImmediately;
    private final AtomicInteger editorRequests = new AtomicInteger();

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        // Exercise the production asynchronous scheduling used by Task.Backgroundable.
        oldAsyncProperty = System.getProperty("intellij.progress.task.ignoreHeadless");
        System.setProperty("intellij.progress.task.ignoreHeadless", "true");
        Path projectRoot = Path.of(getProject().getBasePath()).toAbsolutePath().normalize();
        Files.createDirectories(projectRoot);
        projectRoot = projectRoot.toRealPath();
        documentRoot = projectRoot.resolve(ProjectDocumentIndexService.DOCUMENT_ROOT);
        deleteTree(documentRoot);
        indexService = ProjectDocumentIndexService.getInstance(getProject());
        indexService.clearDerivedCache();
        ToolWindow toolWindow = (ToolWindow) Proxy.newProxyInstance(ToolWindow.class.getClassLoader(),
                new Class<?>[]{ToolWindow.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("getProject")) return getProject();
                    if (method.getName().equals("isDisposed")) return false;
                    if (method.getName().equals("toString")) return "Project document UI state test window";
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    if (method.getReturnType() == long.class) return 0L;
                    return null;
                });
        panel = new DocViewWindowPanel(getProject(), toolWindow) {
            @Override
            CompletableFuture<?> requestEditorOpen(VirtualFile file) {
                editorRequests.incrementAndGet();
                if (cancelOpenImmediately) throw new java.util.concurrent.CancellationException();
                return controlledOpen == null ? super.requestEditorOpen(file) : controlledOpen;
            }
        };
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (documentRoot != null) {
                EdtTestUtil.runInEdtAndWait(() -> {
                    var editors = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(getProject());
                    for (var file : editors.getOpenFiles()) {
                        if (file.isInLocalFileSystem() && file.toNioPath().startsWith(documentRoot)) {
                            editors.closeFile(file);
                        }
                    }
                });
            }
            if (panel instanceof Disposable disposable && !Disposer.isDisposed(disposable)) {
                Disposer.dispose(disposable);
            }
            deleteTree(documentRoot);
        } finally {
            if (oldAsyncProperty == null) {
                System.clearProperty("intellij.progress.task.ignoreHeadless");
            } else {
                System.setProperty("intellij.progress.task.ignoreHeadless", oldAsyncProperty);
            }
            super.tearDown();
        }
    }

    public void testStatusRowSwapsGenerateForSearchAndHidesTheLiveCatalogContext() throws Exception {
        awaitStatus(DocViewBundle.message("project.library.status.not.generated"));
        String searchName = DocViewBundle.message("action.liuzhihang.doc.tool.window.toolbar.action.project.search.text");
        JButton generate = findButton(DocViewBundle.message("project.library.generate.short"));
        JButton search = findComponent(panel, JButton.class,
                button -> searchName.equals(button.getAccessibleContext().getAccessibleName()));
        assertTrue(generate.isVisible());
        assertNotNull("Search project docs should be reachable directly from the status strip", search);
        assertFalse(search.isVisible());

        IndexFixture fixture = writeStore("visible result");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        byte[] original = Files.readAllBytes(documentRoot.resolve("index.json"));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertFalse(generate.isVisible());
            assertTrue(search.isVisible());
            assertSame(generate.getParent(), search.getParent());
            assertEquals(searchName, search.getToolTipText());
            assertNotNull(search.getIcon());
            var catalog = panelData();
            JComponent toolbar = (JComponent) catalog.get(DocViewDataKeys.WINDOW_TOOLBAR);
            assertTrue(toolbar.isVisible());
            assertNotNull(catalog.get(DocViewDataKeys.WINDOW_CATALOG_TREE));
            search.doClick();
            assertFalse(search.isVisible());
            assertFalse(toolbar.isVisible());
            var searching = panelData();
            assertSame(getProject(), searching.get(CommonDataKeys.PROJECT));
            for (var key : List.of(DocViewDataKeys.WINDOW_CATALOG_TREE, DocViewDataKeys.WINDOW_ROOT_NODE,
                    DocViewDataKeys.WINDOW_TOOLBAR, CommonDataKeys.PSI_ELEMENT, CommonDataKeys.NAVIGATABLE)) {
                assertFalse("Hidden catalog leaked " + key, searching.containsKey(key));
            }
            invokeEscapeAction(queryField());
            assertTrue(search.isVisible());
            assertTrue(toolbar.isVisible());
            assertSame(catalog.get(DocViewDataKeys.WINDOW_CATALOG_TREE), panelData().get(DocViewDataKeys.WINDOW_CATALOG_TREE));
            search.doClick();
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertTrue(java.util.Arrays.equals(original, Files.readAllBytes(documentRoot.resolve("index.json"))));
    }

    public void testToolbarContextFollowsSearchAndReturnWithoutAnotherInputEvent() throws Exception {
        EdtTestUtil.runInEdtAndWait(() -> {
            var activity = ActivityTracker.getInstance();
            var catalog = panelData();
            assertNotNull(catalog.get(DocViewDataKeys.WINDOW_ROOT_NODE));
            int catalogActivity = activity.getCount();
            panel.showProjectSearch();
            int searchActivity = activity.getCount();
            assertFalse(panelData().containsKey(DocViewDataKeys.WINDOW_ROOT_NODE));

            panel.showCatalog();
            assertTrue("Returning from search must invalidate the search context", activity.getCount() != searchActivity);
            assertTrue("Search must invalidate the catalog context", searchActivity != catalogActivity);
            var restored = panelData();
            assertSame(catalog.get(DocViewDataKeys.WINDOW_ROOT_NODE), restored.get(DocViewDataKeys.WINDOW_ROOT_NODE));
            assertSame(panel.getToolbar(), restored.get(DocViewDataKeys.WINDOW_TOOLBAR));
        });
    }

    private Map<Object, Object> panelData() {
        Map<Object, Object> data = new HashMap<>();
        panel.uiDataSnapshot((DataSink) Proxy.newProxyInstance(DataSink.class.getClassLoader(), new Class<?>[]{DataSink.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("set") || method.getName().equals("lazy")) data.put(args[0], args[1]);
                    return null;
                }));
        return data;
    }

    public void testMissingIndexSearchIsReadOnlyAndSearchCanShowNoResults() throws Exception {
        awaitStatus(DocViewBundle.message("project.library.status.not.generated"));
        assertFalse("Constructing the panel and reading status must not create the document store",
                Files.exists(documentRoot));

        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        awaitStatus(DocViewBundle.message("project.library.status.not.generated"));
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        assertFalse("Searching without a committed index must not generate project documentation",
                Files.exists(documentRoot));

        IndexFixture fixture = writeStore("visible search result");
        byte[] committedIndex = Files.readAllBytes(documentRoot.resolve("index.json"));
        indexService.clearDerivedCache();
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "the real search result should appear in the panel");

        EdtTestUtil.runInEdtAndWait(() -> {
            JTextField searchField = queryField();
            assertNotNull("The visible search field must exist", searchField);
            searchField.setText("query-with-no-matching-entry");
        });
        awaitStatus(DocViewBundle.message("project.library.search.no.results"));
        assertEquals("A no-result search must leave the visible result list empty", 0, listSize());
        EdtTestUtil.runInEdtAndWait(() -> queryField().setText(""));
        await(() -> listSize() == 1, "clearing the live filter should restore the first page");
        assertTrue("Read-only search must preserve the committed on-disk index",
                java.util.Arrays.equals(committedIndex, Files.readAllBytes(documentRoot.resolve("index.json"))));
        assertEquals("The read-only query must retain the installed snapshot", fixture.index().snapshotId(),
                ProjectDocumentFormat.readIndex(Files.readAllBytes(documentRoot.resolve("index.json"))).snapshotId());
    }

    public void testHighlightsLatestTypedTermsAndExplainsSourceOnlyMatches() throws Exception {
        IndexFixture fixture = writeStore("A <literal> endpoint");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "initial page must be visible");
        EdtTestUtil.runInEdtAndWait(() -> {
            JTextField field = queryField();
            JList<?> list = findComponent(panel, JList.class, ignored -> true);
            assertTrue("An empty query must not mark every result as a hit", highlightFragments(render(list, false)).isEmpty());
            field.setText("superseded");
            field.setText("lIbRaRy   <literal>  src/main audit-tag");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        EdtTestUtil.runInEdtAndWait(() -> {
            String count = DocViewBundle.message("project.library.search.ready", 1, 1);
            JLabel status = findComponent(panel, JLabel.class, label -> label.getText() != null && label.getText().contains(count));
            assertNotNull(status);
            String total = DocViewBundle.message("project.library.status.entries", 1);
            assertTrue("A narrow search card must show the match count before snapshot details", status.getText().startsWith(count));
            assertFalse("The project total should not crowd the search feedback", status.getText().contains(total));
            assertEquals(count + " · " + DocViewBundle.message("project.library.search.freshness.current"), status.getText());
            assertTrue(status.getToolTipText().contains(total));
            assertTrue(status.getToolTipText().contains(DocViewBundle.message("project.library.status.current")));
            assertEquals(status.getToolTipText(), status.getAccessibleContext().getAccessibleDescription());
            JList<?> list = findComponent(panel, JList.class, ignored -> true);
            for (boolean selected : new boolean[]{false, true}) {
                Component rendered = render(list, selected);
                List<String> hits = highlightFragments(rendered);
                String marked = String.join(" ", hits).toLowerCase(java.util.Locale.ROOT);
                for (String term : List.of("library", "<literal>", "src/main", "audit-tag")) {
                    assertTrue("Missing literal hit " + term + " in " + hits + ", selected=" + selected,
                            marked.contains(term));
                }
                assertTrue(rendered.getAccessibleContext().getAccessibleName().contains("find("));
            }
        });
    }

    public void testLongPackageNamesDoNotPushTheRouteOrSignatureOutOfView() {
        var identity = new IdentityData("billing", "com.example.directory.customer.InvoiceController",
                "getInvoice", List.of("long"), "getInvoice(long)", "canonical");
        var source = new SourceData("src/InvoiceController.java", 1, "a".repeat(64), "ide-document-text");
        var file = new FileData("apis/demo.md", "b".repeat(64));
        var http = new EntryData("a".repeat(64), identity, "Find <invoice>", "", "spring",
                "GET", "/invoices/{id}", List.of(), source, file, file);
        var rpc = new EntryData("b".repeat(64), identity, "Find invoice", "", "dubbo",
                null, null, List.of(), source, file, file);
        JList<ProjectSearchResultRenderer.Row> list = new JList<>();
        list.setCellRenderer(new ProjectSearchResultRenderer());
        for (boolean selected : new boolean[]{false, true}) {
            list.setListData(ProjectSearchResultRenderer.rows(List.of(http), "get /invoices", new EmptyProgressIndicator())
                    .toArray(ProjectSearchResultRenderer.Row[]::new));
            JPanel rendered = (JPanel) render(list, selected);
            List<String> lines = visibleLines(rendered);
            assertEquals("Find <invoice>", lines.getFirst());
            assertEquals("GET /invoices/{id}", lines.get(1));
            assertTrue(lines.get(2), lines.get(2).startsWith("getInvoice(long)"));
            assertTrue(lines.get(2).contains("InvoiceController"));
            assertFalse(lines.get(2).contains("com.example"));
            assertTrue(highlightFragments(rendered).containsAll(List.of("GET", "/invoices")));
            assertTrue(rendered.getAccessibleContext().getAccessibleName().contains(identity.qualifiedClass() + "#getInvoice(long)"));
            assertTrue(rendered.getToolTipText().contains("&lt;invoice&gt;"));
            list.setListData(ProjectSearchResultRenderer.rows(List.of(rpc), "directory", new EmptyProgressIndicator())
                    .toArray(ProjectSearchResultRenderer.Row[]::new));
            JPanel service = (JPanel) render(list, selected);
            assertEquals("No phantom route row on non-HTTP entries", 2, visibleLines(service).size());
            assertTrue(visibleLines(service).get(1).startsWith("getInvoice(long)"));
            assertTrue(highlightFragments(service).contains("directory"));
        }
    }

    public void testNarrowRowsKeepMatchedPathAndDescriptionInViewAfterResize() throws Exception {
        String route = "/v2/organizations/{organizationId}/inventory/locations/{locationId}/discrepancy/39";
        String description = "历史记录".repeat(14) + "📦 WarehouseRef";
        EntryData entry = writeEntry(description, "inspect", "spring", "GET", route);
        var list = new JList<>(ProjectSearchResultRenderer.rows(List.of(entry),
                "get discrepancy warehouseref", new EmptyProgressIndicator()).toArray(ProjectSearchResultRenderer.Row[]::new));
        list.setCellRenderer(new ProjectSearchResultRenderer());
        for (boolean selected : new boolean[]{false, true}) {
            list.setSize(JBUI.scale(280), JBUI.scale(640));
            JPanel row = (JPanel) render(list, selected);
            List<String> lines = visibleLines(row);
            assertTrue(lines.toString(), lines.get(1).startsWith("GET …/") && lines.get(1).endsWith("/discrepancy/39"));
            assertTrue(highlightFragments(row).containsAll(List.of("GET", "discrepancy", "WarehouseRef")));
            assertTrue(row.getAccessibleContext().getAccessibleName().contains(route));
            assertTrue(row.getToolTipText().contains(description));
            assertTrue("The renderer must fit the matching text inside the viewport", row.getPreferredSize().width <= list.getWidth());
            assertFalse("Do not split supplementary characters", String.join("", lines).codePoints()
                    .anyMatch(code -> Character.getType(code) == Character.SURROGATE));
            list.setSize(JBUI.scale(1400), JBUI.scale(640));
            List<String> expanded = visibleLines((JPanel) render(list, selected));
            assertEquals("GET " + route, expanded.get(1));
            assertTrue(expanded.contains(description));
        }
    }

    private void assertNoSearchRecovery() {
        assertNull("No hidden reset action in the accessibility tree",
                findButton(DocViewBundle.message("project.library.search.reset")));
        String hint = DocViewBundle.message("project.library.search.adjust");
        assertNull(findComponent(panel, JLabel.class, label -> hint.equals(label.getText())));
    }

    public void testClearNoMatchesRestoresBothKeywordsAndFilter() throws Exception {
        IndexFixture fixture = writeStore("catalog item", 23);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 23));
        JComboBox<?> filter = findComponent(panel, JComboBox.class, Component::isVisible);
        EdtTestUtil.runInEdtAndWait(() -> {
            assertNoSearchRecovery();
            queryField().setText("not-in-the-index");
            selectFilter(filter, "DELETE");
        });
        awaitStatus(DocViewBundle.message("project.library.search.no.results"));
        JButton reset = findButton(DocViewBundle.message("project.library.search.reset"));
        assertNotNull("No matches should offer to clear all conditions", reset);
        EdtTestUtil.runInEdtAndWait(() -> {
            assertTrue(reset.isVisible());
            assertNull(compareButton());
            assertNull(findButton(DocViewBundle.message("project.library.open.markdown")));
            assertNull(findButton(DocViewBundle.message("project.library.search.more")));
            String hint = DocViewBundle.message("project.library.search.adjust");
            assertNotNull(findComponent(panel, JLabel.class, label -> hint.equals(label.getText())));
            assertNotNull(findEscapeAction(reset));
            assertNotNull("Up must return to the query", findFocusedAction(reset, KeyEvent.VK_UP));
            Action enter = findFocusedAction(reset, KeyEvent.VK_ENTER);
            assertNotNull("Enter on the focused button must reset the search", enter);
            enter.actionPerformed(new ActionEvent(reset, ActionEvent.ACTION_PERFORMED, "Enter"));
            assertEquals("", queryField().getText());
            assertEquals(0, filter.getSelectedIndex());
            assertNoSearchRecovery();
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 23));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertNoSearchRecovery();
            assertTrue(findButton(DocViewBundle.message("project.library.search.more")).isEnabled());
            assertFalse(findButton(DocViewBundle.message("project.library.open.markdown")).isEnabled());
            assertEquals(-1, searchList().getSelectedIndex());
        });
    }

    public void testDownContinuesAcrossPagesOnceAndStopsAtTheLastResult() throws Exception {
        IndexFixture fixture = writeStore("paged items", 47);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 47));
        JList<?> list = searchList();
        withControlFocus(list, results -> {
            results.setSelectedIndex(18);
            pressResultKey(results, KeyEvent.VK_DOWN);
            assertEquals(19, results.getSelectedIndex());
            pressResultKey(results, KeyEvent.VK_DOWN);
            pressResultKey(results, KeyEvent.VK_DOWN);
            assertEquals(19, results.getSelectedIndex());
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.ready", 40, 47));
            assertEquals(20, list.getSelectedIndex());
            EdtTestUtil.runInEdtAndWait(() -> {
                list.setSelectedIndex(39);
                pressResultKey(list, KeyEvent.VK_DOWN);
            });
            awaitStatus(DocViewBundle.message("project.library.search.ready", 47, 47));
            assertEquals(40, list.getSelectedIndex());
            EdtTestUtil.runInEdtAndWait(() -> {
                list.setSelectedIndex(46);
                pressResultKey(list, KeyEvent.VK_DOWN);
                assertEquals(46, list.getSelectedIndex());
                assertNull(findButton(DocViewBundle.message("project.library.search.more")));
            });
            assertEquals(47, listSize());
            assertTrue(openProjectDocuments().isEmpty());
        });
    }

    public void testPendingContinuationHonorsChangedSelectionAndFocus() throws Exception {
        IndexFixture fixture = writeStore("manual selection", 45);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 45));
        JList<?> list = searchList();
        withControlFocus(list, results -> {
            results.setSelectedIndex(19);
            pressResultKey(results, KeyEvent.VK_DOWN);
            pressResultKey(results, KeyEvent.VK_UP);
            JButton more = findButton(DocViewBundle.message("project.library.search.more"));
            KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(results,
                    new FocusEvent(results, FocusEvent.FOCUS_LOST, false, more));
            installFocusOwner(more);
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.ready", 40, 45));
            assertEquals(18, list.getSelectedIndex());
        });
        withControlFocus(list, results -> {
            results.setSelectedIndex(39);
            pressResultKey(results, KeyEvent.VK_DOWN);
            installFocusOwner(queryField());
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.ready", 45, 45));
            assertEquals(39, list.getSelectedIndex());
        });
    }

    private static void pressResultKey(JList<?> list, int key) {
        var shortcut = new KeyboardShortcut(KeyStroke.getKeyStroke(key, 0), null);
        var action = ActionUtil.getActions(list).stream()
                .filter(a -> java.util.Arrays.asList(a.getShortcutSet().getShortcuts()).contains(shortcut))
                .findFirst().orElseThrow(() -> new AssertionError("Result list shortcut missing: " + shortcut));
        action.actionPerformed(AnActionEvent.createEvent(action, DataContext.EMPTY_CONTEXT, null, ActionPlaces.UNKNOWN,
                ActionUiKind.NONE, null));
    }

    private static List<String> visibleLines(Container rendered) {
        return findComponents(rendered, SimpleColoredComponent.class, Component::isVisible)
                .stream().map(line -> line.getCharSequence(false).toString()).toList();
    }

    public void testLongDescriptionShowsLateLiteralHitAndPreservesItsOriginalSpelling() throws Exception {
        IndexFixture fixture = writeStore("Prefix ".repeat(900) + "Ｆｉｎａｌ <em>needle</em>");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "initial page must be visible");
        EdtTestUtil.runInEdtAndWait(() -> {
            queryField().setText("\u0085final needle");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> list = findComponent(panel, JList.class, ignored -> true);
            Component rendered = render(list, false);
            String visible = findComponents((Container) rendered, SimpleColoredComponent.class, Component::isVisible)
                    .stream().map(line -> line.getCharSequence(false).toString())
                    .collect(java.util.stream.Collectors.joining(" "));
            assertTrue("The useful end of the description should be in the snippet", visible.contains("needle"));
            assertTrue("The snippet should render the markup as literal text", visible.contains("<em>needle</em>"));
            assertTrue("Long descriptions must not produce a massive horizontal scroll range", visible.length() < 1024);
            assertTrue("Rendering must preserve the original spelling, including width variants", visible.contains("Ｆｉｎａｌ"));
            assertTrue(highlightFragments(rendered).contains("needle"));
            assertTrue("A late hit belongs near the start of its own visible line", findComponents((Container) rendered,
                    SimpleColoredComponent.class, Component::isVisible).stream()
                    .map(line -> line.getCharSequence(false).toString())
                    .anyMatch(line -> line.contains("needle") && line.indexOf("needle") < 48));
        });
    }

    private List<String> highlightFragments(Component rendered) {
        List<String> hits = new ArrayList<>();
        for (var line : findComponents((Container) rendered, SimpleColoredComponent.class,
                Component::isVisible)) {
            var parts = line.iterator();
            while (parts.hasNext()) {
                String original = parts.next();
                int style = parts.getTextAttributes().getStyle();
                if ((style & (SimpleTextAttributes.STYLE_UNDERLINE
                        | SimpleTextAttributes.STYLE_SEARCH_MATCH)) != 0) hits.add(original);
            }
        }
        return hits;
    }

    private static <T> Component render(JList<T> list, boolean selected) {
        return list.getCellRenderer().getListCellRendererComponent(list, list.getModel().getElementAt(0),
                0, selected, selected);
    }

    public void testDownFromSearchSelectsResultWithoutOpeningOrRequerying() throws Exception {
        IndexFixture fixture = writeStore("keyboard target");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "initial search should complete");
        EdtTestUtil.runInEdtAndWait(() -> {
            pressDown(queryField());
            JList<?> list = findComponent(panel, JList.class, ignored -> true);
            assertEquals(0, list.getSelectedIndex());
            assertEquals(1, list.getModel().getSize());
            assertTrue(findButton(DocViewBundle.message("project.library.open.markdown")).isEnabled());
        });
    }

    public void testUpMovesThroughResultsThenYieldsToTheQueryWithoutOpening() throws Exception {
        IndexFixture fixture = writeStore("vertical navigation", 3);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(() -> {
            panel.showProjectSearch();
            queryField().setText("vertical");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 3, 3));
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> list = searchList();
            assertTrue(list.getScrollableTracksViewportWidth());
            list.setSelectedIndex(1);
            pressResultKey(list, KeyEvent.VK_UP);
            assertEquals(0, list.getSelectedIndex());
            pressResultKey(list, KeyEvent.VK_UP);
            assertEquals(0, list.getSelectedIndex());
            assertEquals("vertical", queryField().getText());
            assertEquals(3, list.getModel().getSize());
        });
    }

    public void testDownDuringFirstPageLoadSelectsTheFirstResultOnceItArrives() throws Exception {
        prepareKeyboardSearch();
        withSearchFieldFocus(query -> {
            query.setText("keyboard");
            pressDown(query);
            pressDown(query);
            assertEquals("The previous query's rows must not be presented as matches for the new query", 0, listSize());
            assertEquals(-1, searchList().getSelectedIndex());
            assertTrue(statusText().contains(DocViewBundle.message("project.library.search.pending")));
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
            assertEquals("One pending navigation enters the first result", 0, searchList().getSelectedIndex());
            assertTrue(findButton(DocViewBundle.message("project.library.open.markdown")).isEnabled());
        });
    }

    public void testDownDoesNotSurviveEditingFocusLossOrAnEmptyPage() throws Exception {
        prepareKeyboardSearch();
        withSearchFieldFocus(query -> {
            query.setText("keyboard");
            pressDown(query);
            query.setText("target");
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
            assertEquals("A newer query must discard the previous Down", -1, searchList().getSelectedIndex());
        });
        withSearchFieldFocus(query -> {
            query.setText("keyboard");
            pressDown(query);
            KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(query,
                    new FocusEvent(query, FocusEvent.FOCUS_LOST));
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
            assertEquals("Returning focus before the search ends must not revive Down", -1, searchList().getSelectedIndex());
        });
        withSearchFieldFocus(query -> {
            query.setText("no-such-endpoint");
            pressDown(query);
        }, () -> {
            awaitStatus(DocViewBundle.message("project.library.search.no.results"));
            assertEquals(-1, searchList().getSelectedIndex());
            EdtTestUtil.runInEdtAndWait(() -> queryField().setText("target"));
            awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
            assertEquals("A later search must not consume Down from the empty page", -1, searchList().getSelectedIndex());
        });
    }

    private void prepareKeyboardSearch() throws Exception {
        IndexFixture fixture = writeStore("keyboard target");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
    }

    private void withSearchFieldFocus(java.util.function.Consumer<JTextField> gesture, RunnableWithException check)
            throws Exception {
        withControlFocus(queryField(), gesture, check);
    }

    private <T extends JComponent> void withControlFocus(T control, java.util.function.Consumer<T> gesture,
                                                        RunnableWithException check) throws Exception {
        KeyboardFocusManager previous = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                installFocusOwner(control);
                gesture.accept(control);
            });
            check.run();
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> KeyboardFocusManager.setCurrentKeyboardFocusManager(previous));
        }
    }

    private static void installFocusOwner(Component control) {
        KeyboardFocusManager.setCurrentKeyboardFocusManager(new DefaultKeyboardFocusManager() {
            @Override
            public Component getFocusOwner() {
                return control;
            }
        });
    }

    private JList<?> searchList() {
        return findComponent(panel, JList.class, ignored -> true);
    }

    private static void pressDown(JTextField query) {
        Object key = query.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0));
        assertNotNull("Down should enter the results directly", key);
        Action action = query.getActionMap().get(key);
        assertNotNull(action);
        action.actionPerformed(new ActionEvent(query, ActionEvent.ACTION_PERFORMED, ""));
    }

    @FunctionalInterface
    private interface RunnableWithException {
        void run() throws Exception;
    }

    private JTextField queryField() {
        return findComponent(panel, JTextField.class, field -> DocViewBundle.message("project.library.search.query")
                .equals(field.getAccessibleContext().getAccessibleName()));
    }

    private JButton compareButton() {
        return findComponent(panel, JButton.class, button -> DocViewBundle.message("search.compare.action")
                .equals(button.getAccessibleContext().getAccessibleName()));
    }

    public void testCompareAndOpenStayReachableWithPaginationInANarrowToolWindow() throws Exception {
        IndexFixture fixture = writeStore("compare action", 21);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        await(() -> listSize() == 20, "the first page should expose result actions");
        EdtTestUtil.runInEdtAndWait(() -> {
            JButton compare = compareButton();
            JButton more = findButton(DocViewBundle.message("project.library.search.more"));
            JButton open = findButton(DocViewBundle.message("project.library.open.markdown"));
            assertNotNull("A visible entry for comparison is required", compare);
            assertNotNull(more);
            assertNotNull(open);
            assertEquals(DocViewBundle.message("search.compare.action"), compare.getToolTipText());
            assertNotNull(compare.getIcon());
            searchList().clearSelection();
            assertFalse(compare.isEnabled());
            searchList().setSelectedIndex(1);
            assertTrue(compare.isEnabled());
            Container footer = more.getParent();
            for (int width : new int[]{520, 320, 220, 138, 520}) {
                footer.setSize(JBUI.scale(width), footer.getPreferredSize().height);
                footer.doLayout();
                compare.getParent().doLayout();
                var hit = SwingUtilities.convertRectangle(compare.getParent(), compare.getBounds(), footer);
                var primary = SwingUtilities.convertRectangle(open.getParent(), open.getBounds(), footer);
                assertTrue(hit.toString(), hit.width >= compare.getIcon().getIconWidth());
                assertTrue(hit.toString(), hit.x >= more.getX() + more.getWidth());
                assertTrue(hit.toString(), hit.x + hit.width <= primary.x);
                assertTrue(primary.toString(), primary.x + primary.width <= footer.getWidth());
                assertTrue(more.getX() >= 0);
                assertTrue(primary.toString(), primary.width >= open.getIcon().getIconWidth());
                if (width == 138) {
                    for (JButton button : List.of(more, compare, open)) {
                        assertNotNull(button.getIcon());
                        assertFalse(button.getAccessibleContext().getAccessibleName().isBlank());
                        assertEquals(button.getAccessibleContext().getAccessibleName(), button.getToolTipText());
                    }
                }
                if (width == 520) {
                    assertFalse(compare.getText().isBlank());
                    assertEquals(DocViewBundle.message("project.library.search.more"), more.getText());
                    assertEquals(DocViewBundle.message("project.library.open.markdown"), open.getText());
                }
            }
        });
    }

    public void testStaleStatusAndActionsRemainVisibleWhenToolWindowIsVeryNarrow() throws Exception {
        prepareKeyboardSearch();
        indexService.markObservedInputsChanged();
        String stale = DocViewBundle.message("project.library.search.freshness.stale");
        awaitStatus(stale);
        EdtTestUtil.runInEdtAndWait(() -> {
            JButton update = findButton(DocViewBundle.message("search.update"));
            JComboBox<?> filter = findComponent(panel, JComboBox.class, Component::isVisible);
            JLabel status = findComponent(panel, JLabel.class, l -> l.getText() != null && l.getText().contains(stale));
            assertNotNull(update);
            assertNotNull(filter);
            assertNotNull(status);
            Container strip = status.getParent();
            int selected = searchList().getSelectedIndex();
            for (int width : new int[]{520, 240, 150, 520}) {
                strip.setSize(JBUI.scale(width), strip.getPreferredSize().height);
                strip.doLayout();
                strip.setSize(JBUI.scale(width), strip.getPreferredSize().height);
                strip.doLayout();
                update.getParent().doLayout();
                var button = SwingUtilities.convertRectangle(update.getParent(), update.getBounds(), strip);
                var combo = SwingUtilities.convertRectangle(filter.getParent(), filter.getBounds(), strip);
                assertTrue("status " + status.getBounds(), status.getWidth() >= JBUI.scale(68) && status.getHeight() > 0);
                assertTrue("update " + button, button.x >= 0 && button.width >= update.getIcon().getIconWidth());
                assertTrue("filter " + combo + " after " + button + " in " + strip.getWidth(),
                        combo.width >= JBUI.scale(60) && combo.x + combo.width <= strip.getWidth());
                assertFalse(button.intersects(combo));
                assertFalse(status.getBounds().intersects(button));
                assertFalse(status.getBounds().intersects(combo));
                assertTrue("update " + button, button.height > 0 && button.y + button.height <= strip.getHeight());
                if (width == 520) {
                    assertEquals(DocViewBundle.message("search.update"), update.getText());
                    assertTrue(button.y < status.getHeight());
                }
                assertEquals(selected, searchList().getSelectedIndex());
            }
        });
    }

    public void testNarrowSearchKeepsQueryWidthAndAccessibleCompactBackAction() throws Exception {
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());

        EdtTestUtil.runInEdtAndWait(() -> {
            JTextField query = queryField();
            JButton back = findComponent(panel, JButton.class, button -> DocViewBundle.message("project.library.back.catalog")
                    .equals(button.getAccessibleContext().getAccessibleName()));
            SearchTextField search = findComponent(panel, SearchTextField.class, component -> true);
            assertNotNull(query);
            assertNotNull(back);
            assertNotNull("Use the platform search field with its built-in search and clear icons", search);
            assertSame(query, search.getTextEditor());
            assertSame(back.getParent(), search.getParent());
            assertEquals("The query row needs only Back and the native search field", 2, back.getParent().getComponentCount());

            Container row = back.getParent();
            row.setSize(420, row.getPreferredSize().height);
            row.doLayout();
            search.doLayout();

            assertTrue("A narrow search row must leave room for a useful query", query.getWidth() >= 180);
            assertEquals("The back action should use a compact icon without a text label", "", back.getText());
            assertTrue("The icon should not reserve the width of a text button", back.getWidth() <= back.getHeight() + 2);
            assertEquals(DocViewBundle.message("project.library.search.placeholder"),
                    ((JBTextField) query).getEmptyText().getText());
            assertNotNull("The compact back action still needs a platform icon", back.getIcon());
            assertEquals(DocViewBundle.message("project.library.back.catalog"), back.getToolTipText());
            assertEquals(DocViewBundle.message("project.library.back.catalog"),
                    back.getAccessibleContext().getAccessibleName());
        });
    }

    public void testEscapeFromQueryOrResultsReturnsToCatalogAndClearsSearchResults() throws Exception {
        IndexFixture fixture = writeStore("escape navigation fixture");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "the API should appear before testing Escape navigation");

        EdtTestUtil.runInEdtAndWait(() -> {
            JTextField query = queryField();
            assertNotNull(query);
            invokeEscapeAction(query);
            assertEquals("Returning from query focus should clear the previous result set", 0, listSize());
        });

        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "a new search should recover after returning to the catalog");
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> results = findComponent(panel, JList.class, ignored -> true);
            assertNotNull(results);
            invokeEscapeAction(results);
            assertEquals("Returning from result focus should clear the previous result set", 0, listSize());
        });
    }

    public void testEscapeFromSearchActionsReturnsToCatalogWithoutBindingTheCatalogTree() throws Exception {
        IndexFixture fixture = writeStore("escape action fixture", 21);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        for (String labelKey : List.of("project.library.back.catalog", "project.library.search.more",
                "search.compare.action", "project.library.open.markdown")) {
            EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
            await(() -> listSize() == 20, "the first page should appear before testing its actions");
            EdtTestUtil.runInEdtAndWait(() -> {
                JList<?> results = findComponent(panel, JList.class, ignored -> true);
                results.setSelectedIndex(0);
                String label = DocViewBundle.message(labelKey);
                JButton button = findComponent(panel, JButton.class, candidate ->
                        label.equals(candidate.getAccessibleContext().getAccessibleName()));
                assertNotNull(button);
                assertTrue(button.isVisible());
                assertTrue(button.isEnabled());
                Action searchEscape = invokeEscapeAction(button);
                assertEquals("Returning from " + label + " clears search results", 0, listSize());
                JTree catalog = findComponent(panel, JTree.class, ignored -> true);
                assertNotNull(catalog);
                assertNotSame("The catalog does not inherit the search shortcut", searchEscape, findEscapeAction(catalog));
            });
        }
    }

    private static Action findEscapeAction(JComponent source) {
        return findFocusedAction(source, KeyEvent.VK_ESCAPE);
    }

    private static Action findFocusedAction(JComponent source, int code) {
        Object key = source.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(code, 0));
        return key == null ? null : source.getActionMap().get(key);
    }

    private static Action invokeEscapeAction(JComponent source) {
        Action action = findEscapeAction(source);
        assertNotNull("Escape must have an action while the search control has focus", action);
        action.actionPerformed(new ActionEvent(source, ActionEvent.ACTION_PERFORMED, "Escape"));
        return action;
    }

    public void testNarrowStatusFitsCountAndFreshnessAndKeepsCompleteDescription() throws Exception {
        writeStore("compact status", 45);
        indexService.clearDerivedCache();
        String total = DocViewBundle.message("project.library.status.entries", 45);
        awaitStatus(total);
        EdtTestUtil.runInEdtAndWait(() -> {
            assertNarrowStatusFits(total);
            panel.showProjectSearch();
        });
        String matches = DocViewBundle.message("project.library.search.ready", 20, 45);
        awaitStatus(matches);
        EdtTestUtil.runInEdtAndWait(() -> assertNarrowStatusFits(matches));
    }

    private void assertNarrowStatusFits(String count) {
        JLabel label = findComponent(panel, JLabel.class, l -> l.getText() != null && l.getText().contains(count));
        assertNotNull(label);
        Container strip = label.getParent();
        strip.setSize(JBUI.scale(346), strip.getPreferredSize().height);
        strip.doLayout();
        assertTrue(label.getText(), label.getPreferredSize().width <= label.getWidth());
        assertEquals(count + " · " + DocViewBundle.message("project.library.search.freshness.unknown"), label.getText());
        assertTrue(label.getToolTipText().contains(DocViewBundle.message("project.library.status.unknown")));
        assertEquals(label.getToolTipText(), label.getAccessibleContext().getAccessibleDescription());
    }

    public void testIndexCommitEventRefreshesUnknownCurrentAndStalePanelStates() throws Exception {
        IndexFixture fixture = writeStore("state transition fixture");
        indexService.clearDerivedCache();
        awaitStatus(DocViewBundle.message("project.library.search.freshness.unknown"));

        long capturedEpoch = indexService.captureInputEpoch();
        indexService.installCommittedIndex(fixture.index(), capturedEpoch);
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));

        indexService.markObservedInputsChanged();
        awaitStatus(DocViewBundle.message("project.library.search.freshness.stale"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.stale"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showCatalog());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.stale"));
    }

    public void testExternallyChangedMarkdownIsRejectedByTheVisibleOpenAction() throws Exception {
        IndexFixture fixture = writeStore("tamper protection fixture");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "the API must be found by the actual project search");

        byte[] originalMarkdown = Files.readAllBytes(fixture.markdownPath());
        Files.writeString(fixture.markdownPath(), "# changed outside Doc View\n", StandardCharsets.UTF_8);
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> results = findComponent(panel, JList.class, ignored -> true);
            assertNotNull("The search result list must be visible", results);
            results.setSelectedIndex(0);
            JButton openButton = findButton(DocViewBundle.message("project.library.open.markdown"));
            assertNotNull("The visible Open Markdown action must exist", openButton);
            assertTrue("Selecting a real result must enable Open Markdown", openButton.isEnabled());
            // Swing resolves empty space below the last row to its nearest item.
            results.setSize(360, 300);
            var bounds = results.getCellBounds(0, 0);
            assertTrue("Fixture must leave empty space below the row", bounds.y + bounds.height + 2 < results.getHeight());
            String before = statusText();
            results.dispatchEvent(new java.awt.event.MouseEvent(results, java.awt.event.MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(), 0, 10, bounds.y + bounds.height + 2, 2, false,
                    java.awt.event.MouseEvent.BUTTON1));
            assertEquals("A double click on empty space must not start opening the selected file", before, statusText());
            openButton.doClick();
        });

        awaitStatus(DocViewBundle.message("project.library.status.inconsistent"));
        assertFalse("An externally changed Markdown file must not be opened as a verified result",
                java.util.Arrays.stream(com.intellij.openapi.fileEditor.FileEditorManager.getInstance(getProject())
                        .getOpenFiles()).anyMatch(file -> file.getPath().endsWith(fixture.relativeMarkdownPath())));

        Files.write(fixture.markdownPath(), originalMarkdown);
        EdtTestUtil.runInEdtAndWait(() -> {
            JButton openButton = findButton(DocViewBundle.message("project.library.open.markdown"));
            assertNotNull(openButton);
            assertTrue("The selected result must allow revalidation after external repair", openButton.isEnabled());
            openButton.doClick();
        });
        await(() -> java.util.Arrays.stream(
                        com.intellij.openapi.fileEditor.FileEditorManager.getInstance(getProject()).getOpenFiles())
                .anyMatch(file -> file.getPath().endsWith(fixture.relativeMarkdownPath())),
                "the restored and revalidated Markdown must open");
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        assertTrue("Successful recovery must remain a read-only operation",
                java.util.Arrays.equals(originalMarkdown, Files.readAllBytes(fixture.markdownPath())));
    }

    public void testBusyReadSlotsShowVisibleRetryFeedback() throws Exception {
        IndexFixture fixture = writeStore("busy feedback fixture");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));

        CountDownLatch readersWaitingOnWriter = new CountDownLatch(4);
        List<CompletableFuture<?>> readers = new ArrayList<>();
        List<Thread> readerThreads = new ArrayList<>();
        DocumentStoreLocks.Lease writer = DocumentStoreLocks.tryAcquireWrite(
                Path.of(getProject().getBasePath()), new EmptyProgressIndicator(), java.time.Duration.ofSeconds(1));
        assertNotNull("The test must hold the real document-store writer lock", writer);
        try {
            for (int i = 0; i < 4; i++) {
                CompletableFuture<Object> read = new CompletableFuture<>();
                readers.add(read);
                ProgressIndicator indicator = waitingIndicator(readersWaitingOnWriter);
                Thread readerThread = new Thread(() -> {
                    try {
                        read.complete(indexService.status(indicator));
                    } catch (Throwable failure) {
                        read.completeExceptionally(failure);
                    }
                }, "doc-view-ui-busy-reader-" + i);
                readerThread.setDaemon(true);
                readerThreads.add(readerThread);
                readerThread.start();
            }
            awaitLatch(readersWaitingOnWriter, "four real status reads should wait on the held writer lock");
            EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
            awaitStatus(DocViewBundle.message("project.export.already.running"));
            assertEquals("A rejected busy search must not display stale or partial results", 0, listSize());
        } finally {
            writer.close();
        }

        for (CompletableFuture<?> reader : readers) PlatformTestUtil.waitForFuture(reader, 10_000);
        for (Thread readerThread : readerThreads) readerThread.join(2_000);
        assertEquals("Busy feedback must leave the committed snapshot unchanged", fixture.index().snapshotId(),
                ProjectDocumentFormat.readIndex(Files.readAllBytes(documentRoot.resolve("index.json"))).snapshotId());
    }

    public void testBackToCatalogCancelsPendingSearchAndLaterSearchCanRecover() throws Exception {
        IndexFixture fixture = writeStore("cancel and retry fixture");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        byte[] committedIndex = Files.readAllBytes(documentRoot.resolve("index.json"));

        DocumentStoreLocks.Lease writer = DocumentStoreLocks.tryAcquireWrite(
                Path.of(getProject().getBasePath()), new EmptyProgressIndicator(), java.time.Duration.ofSeconds(1));
        assertNotNull("The test must hold the real document-store writer lock", writer);
        try {
            EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
            awaitWithoutSettlingBackground(
                    () -> statusText().contains(DocViewBundle.message("project.library.search.pending")),
                    "the pending search message should appear while the writer lock is held");
            awaitWithoutSettlingBackground(this::hasThreadWaitingForDocumentLock,
                    "the actual panel search worker should reach the document-store read lock");
            EdtTestUtil.runInEdtAndWait(() -> {
                pressDown(queryField());
                panel.showCatalog();
            });
        } finally {
            writer.close();
        }

        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
        assertEquals("Leaving search while it is pending must discard its late result", 0, listSize());
        assertFalse("The canceled request must not replace the catalog with a search result state",
                statusText().contains(DocViewBundle.message("project.library.search.ready", 1, 1)));

        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        await(() -> listSize() == 1, "a fresh search should recover after the writer is released");
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertEquals("Returning to the search page does not reuse the old Down", -1, searchList().getSelectedIndex());
        assertTrue("Canceling a read must not alter committed files",
                java.util.Arrays.equals(committedIndex, Files.readAllBytes(documentRoot.resolve("index.json"))));
    }

    public void testEditingWhileAnOlderSearchIsBlockedOnlyShowsLatestQuery() throws Exception {
        IndexFixture fixture = writeStore("search replacement");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        try (DocumentStoreLocks.Lease writer = DocumentStoreLocks.tryAcquireWrite(
                Path.of(getProject().getBasePath()), new EmptyProgressIndicator(), java.time.Duration.ofSeconds(1))) {
            assertNotNull(writer);
            EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
            awaitWithoutSettlingBackground(this::hasThreadWaitingForDocumentLock, "the first search should be in flight");
            EdtTestUtil.runInEdtAndWait(() -> {
                queryField().setText("library");
                queryField().setText("no-such-endpoint");
            });
        }
        awaitStatus(DocViewBundle.message("project.library.search.no.results"));
        assertEquals(0, listSize());
        EdtTestUtil.runInEdtAndWait(() -> queryField().setText("library"));
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertEquals(1, listSize());
    }

    public void testFilterCombinesWithKeywordsAndKeepsItsScopeAcrossPagesAndBack() throws Exception {
        List<EntryData> entries = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            entries.add(writeEntry("users", "find" + i, "spring", "GET", "/users"));
        }
        entries.add(writeEntry("users", "create", "spring", "POST", "/users"));
        entries.add(writeEntry("orders", "submit", "feign", "POST", "/orders"));
        entries.add(writeEntry("users", "lookup", "dubbo", null, null));
        IndexFixture fixture = writeStore(entries);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 24));
        JComboBox<?> filter = findComponent(panel, JComboBox.class, Component::isVisible);
        assertNotNull("A method or framework filter should be visible in project doc search", filter);
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(DocViewBundle.message("project.library.search.filter"), filter.getAccessibleContext().getAccessibleName());
            assertEquals(filter.getAccessibleContext().getAccessibleName(), filter.getToolTipText());
            assertEquals(DocViewBundle.message("project.library.search.all"), filter.getSelectedItem().toString());
            queryField().setText("users");
            selectFilter(filter, "POST");
            assertEquals(0, listSize());
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertTrue(searchList().getModel().getElementAt(0).toString().contains("POST /users"));
        EdtTestUtil.runInEdtAndWait(() -> queryField().setText(""));
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        EdtTestUtil.runInEdtAndWait(() -> {
            queryField().setText("users");
            selectFilter(filter, "GET");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 21));
        EdtTestUtil.runInEdtAndWait(() -> findButton(DocViewBundle.message("project.library.search.more")).doClick());
        awaitStatus(DocViewBundle.message("project.library.search.ready", 21, 21));
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(20);
            invokeEscapeAction(filter);
            assertFalse(filter.isVisible());
            panel.showProjectSearch();
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 21, 21));
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(20, searchList().getSelectedIndex());
            assertEquals("GET", filter.getSelectedItem().toString());
            selectFilter(filter, "GET");
            assertEquals("Confirming the current filter must retain pagination", 21, searchList().getModel().getSize());
            assertEquals(20, searchList().getSelectedIndex());
            selectFilter(filter, "Dubbo");
            assertEquals("users", queryField().getText());
            assertEquals(-1, searchList().getSelectedIndex());
            assertNull(findButton(DocViewBundle.message("project.library.search.more")));
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertTrue(searchList().getModel().getElementAt(0).toString().contains("lookup()"));
        EdtTestUtil.runInEdtAndWait(() -> filter.setSelectedIndex(0));
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 23));
    }

    private static void selectFilter(JComboBox<?> filter, String label) {
        for (int i = 0; i < filter.getItemCount(); i++) {
            if (label.equals(filter.getItemAt(i).toString())) {
                filter.setSelectedIndex(i);
                return;
            }
        }
        fail("Missing search filter " + label);
    }

    public void testReturnToSearchRestoresPagesSelectionAndScrollOnlyAfterRecheckingTheIndex() throws Exception {
        IndexFixture fixture = writeStore("shared search text", 45);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> {
            panel.showProjectSearch();
            queryField().setText("shared");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 45));
        EdtTestUtil.runInEdtAndWait(() -> findButton(DocViewBundle.message("project.library.search.more")).doClick());
        awaitStatus(DocViewBundle.message("project.library.search.ready", 40, 45));
        Point scroll = new Point();
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> list = searchList();
            JViewport view = (JViewport) list.getParent();
            view.setExtentSize(new Dimension(320, 200));
            list.setSize(320, list.getPreferredSize().height);
            list.setSelectedIndex(22);
            scroll.y = list.getCellBounds(20, 20).y + 3;
            view.setViewPosition(scroll);
            assertTrue(scroll.y > 0);
            assertEquals(scroll, view.getViewPosition());
            invokeEscapeAction(list);
            assertEquals(0, listSize());
        });
        indexService.markObservedInputsChanged();
        awaitStatus(DocViewBundle.message("project.library.search.freshness.stale"));
        EdtTestUtil.runInEdtAndWait(() -> {
            panel.showProjectSearch();
            assertEquals("Validation must finish before any row becomes available", 0, listSize());
            assertFalse(findButton(DocViewBundle.message("project.library.open.markdown")).isEnabled());
        });
        await(() -> listSize() > 0, "the validated search must return");
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> list = searchList();
            assertEquals("shared", queryField().getText());
            assertEquals(40, listSize());
            assertEquals(22, list.getSelectedIndex());
            assertEquals(scroll, ((JViewport) list.getParent()).getViewPosition());
            assertTrue(statusText().contains(DocViewBundle.message("project.library.search.freshness.stale")));
            findButton(DocViewBundle.message("project.library.search.more")).doClick();
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 45, 45));
        EdtTestUtil.runInEdtAndWait(() -> {
            var model = searchList().getModel();
            assertEquals(45L, java.util.stream.IntStream.range(0, model.getSize())
                    .mapToObj(i -> ((ProjectSearchResultRenderer.Row) model.getElementAt(i)).entry().apiId())
                    .distinct().count());
            assertNull(findButton(DocViewBundle.message("project.library.search.more")));
            panel.showCatalog();
        });
        writeStore("shared replacement", 2);
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        assertEquals(-1, searchList().getSelectedIndex());
        assertTrue(searchList().getModel().getElementAt(0).toString().contains("shared replacement"));
    }

    public void testResultCopyChecksMarkdownAndRejectsMissingSource() throws Exception {
        var fixture = writeStore("copy target");
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        var clipboard = CopyPasteManager.getInstance();
        var previous = clipboard.getContents();
        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                searchList().setSelectedIndex(0);
                invokeResultAction("search.copy.path");
                assertEquals("/library", clipboard.getContents(DataFlavor.stringFlavor));
                invokeResultAction("search.copy.markdown");
            });
            awaitStatus(DocViewBundle.message("search.copied"));
            assertEquals(Files.readString(fixture.markdownPath()), clipboard.getContents(DataFlavor.stringFlavor));
            Files.writeString(fixture.markdownPath(), "# changed");
            EdtTestUtil.runInEdtAndWait(() -> {
                clipboard.setContents(new StringSelection("untouched"));
                invokeResultAction("search.copy.markdown");
            });
            awaitStatus(DocViewBundle.message("project.library.status.inconsistent"));
            assertEquals("untouched", clipboard.getContents(DataFlavor.stringFlavor));
            EdtTestUtil.runInEdtAndWait(() -> invokeResultAction("search.source"));
            awaitStatus(DocViewBundle.message("search.source.missing"));
            assertTrue(openProjectDocuments().isEmpty());
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> clipboard.setContents(previous == null ? new StringSelection("") : previous));
        }
    }

    public void testResetAfterOnlyFilteredModuleDisappears() throws Exception {
        prepareKeyboardSearch();
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            invokeResultAction("search.module.only");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        var replacement = writeStore(new ArrayList<>(List.of(
                writeEntry("new module", "newMethod", "spring", "GET", "/new", "new-module"))));
        indexService.installCommittedIndex(replacement.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.no.results"));
        EdtTestUtil.runInEdtAndWait(() -> findButton(DocViewBundle.message("project.library.search.reset")).doClick());
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertEquals(1, listSize());
    }

    public void testOnlySelectedModuleAndReleaseScopePreserveOtherConditions() throws Exception {
        var fixture = writeStore(new ArrayList<>(List.of(
                writeEntry("target", "find", "spring", "GET", "/first", "app"),
                writeEntry("target", "findOther", "spring", "GET", "/second", "app-more"),
                writeEntry("target", "update", "spring", "PUT", "/other", "app"))));
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 3, 3));
        var filter = findComponent(panel, JComboBox.class, Component::isVisible);
        EdtTestUtil.runInEdtAndWait(() -> {
            queryField().setText("target");
            selectFilter(filter, "GET");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> list = searchList();
            assertNull(panel.resultActions());
            list.setSelectedIndex(0);
            if (!selectedEntry().identity().module().equals("app")) list.setSelectedIndex(1);
            invokeResultAction("search.module.only");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            assertEquals("app", selectedEntry().identity().module());
            assertEquals("/first", selectedEntry().httpPath());
            findButton(DocViewBundle.message("search.module.clear", "app")).doClick();
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        assertEquals("target", queryField().getText());
    }

    private EntryData selectedEntry() {
        return ((ProjectSearchResultRenderer.Row) searchList().getSelectedValue()).entry();
    }

    private void invokeResultAction(String key) {
        var action = java.util.Arrays.stream(panel.resultActions().getChildren((AnActionEvent) null))
                .filter(a -> DocViewBundle.message(key).equals(a.getTemplatePresentation().getText()))
                .findFirst().orElseThrow(() -> new AssertionError(key));
        action.actionPerformed(AnActionEvent.createEvent(action, DataContext.EMPTY_CONTEXT, null, ActionPlaces.UNKNOWN,
                ActionUiKind.NONE, null));
    }

    public void testResultListOffersKeyboardMenuAndExplicitUpdateWhenStale() throws Exception {
        prepareKeyboardSearch();
        JButton generate = findButton(DocViewBundle.message("project.library.generate.short"));
        assertFalse(generate.isVisible());
        indexService.markObservedInputsChanged();
        awaitStatus(DocViewBundle.message("project.library.search.freshness.stale"));
        assertTrue("Offer update without leaving stale results", generate.isVisible());
        assertTrue("Keep the search filter available", findComponent(panel, JComboBox.class, Component::isVisible) != null);
        var menu = new KeyboardShortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F10, KeyEvent.SHIFT_DOWN_MASK), null);
        assertTrue("Provide a keyboard menu for the active result", ActionUtil.getActions(searchList()).stream()
                .anyMatch(a -> java.util.Arrays.asList(a.getShortcutSet().getShortcuts()).contains(menu)));
    }

    public void testNewIndexRefreshesVisibleResultsButSourceEditsOnlyChangeFreshness() throws Exception {
        prepareKeyboardSearch();
        EdtTestUtil.runInEdtAndWait(() -> queryField().setText("target"));
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        EdtTestUtil.runInEdtAndWait(() -> searchList().setSelectedIndex(0));
        indexService.markObservedInputsChanged();
        awaitStatus(DocViewBundle.message("project.library.search.freshness.stale"));
        assertEquals(0, searchList().getSelectedIndex());
        IndexFixture replacement = writeStore("target updated", 2);
        indexService.installCommittedIndex(replacement.index(), indexService.captureInputEpoch());
        await(() -> listSize() == 2, "a published snapshot must replace the visible search without another gesture");
        assertEquals(-1, searchList().getSelectedIndex());
        assertEquals("target", queryField().getText());
        assertFalse(findButton(DocViewBundle.message("project.library.open.markdown")).isEnabled());

        Files.delete(documentRoot.resolve("index.json"));
        indexService.clearDerivedCache();
        awaitStatus(DocViewBundle.message("project.library.status.not.generated"));
        assertEquals("A missing index must not leave actionable results", 0, listSize());
        assertTrue(findButton(DocViewBundle.message("project.library.generate.short")).isVisible());
        assertFalse(Files.exists(documentRoot.resolve("index.json")));
    }

    public void testBrokenIndexClearsOldFreshnessAndRepairReloadsTheCurrentQuery() throws Exception {
        prepareKeyboardSearch();
        EdtTestUtil.runInEdtAndWait(() -> queryField().setText("target"));
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        Files.writeString(documentRoot.resolve("index.json"), "{broken");
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            findButton(DocViewBundle.message("project.library.open.markdown")).doClick();
        });
        awaitStatus(DocViewBundle.message("project.library.status.invalid"));
        assertEquals(0, listSize());
        assertFalse("An invalid index cannot still be marked current",
                statusText().contains(DocViewBundle.message("project.library.search.freshness.current")));
        IndexFixture repaired = writeStore("target repaired", 2);
        indexService.installCommittedIndex(repaired.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        assertEquals("target", queryField().getText());
        assertEquals(-1, searchList().getSelectedIndex());
    }

    public void testSelectionRoundTripInvalidatesPendingCopyAndEditorOpen() throws Exception {
        var fixture = writeStore("old selection", 2);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        var clipboard = CopyPasteManager.getInstance();
        var previous = clipboard.getContents();
        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                clipboard.setContents(new StringSelection("unchanged"));
                searchList().setSelectedIndex(0);
                invokeResultAction("search.copy.markdown");
                searchList().setSelectedIndex(1);
                searchList().setSelectedIndex(0);
            });
            await(() -> !statusText().contains(DocViewBundle.message("search.copy.markdown")), "copy ended");
            assertEquals("unchanged", clipboard.getContents(DataFlavor.stringFlavor));
            controlledOpen = new CompletableFuture<>();
            EdtTestUtil.runInEdtAndWait(() -> invokeResultAction("project.library.open.markdown"));
            await(() -> editorRequests.get() == 1, "the row open reached the IDE");
            EdtTestUtil.runInEdtAndWait(() -> {
                searchList().setSelectedIndex(1);
                searchList().setSelectedIndex(0);
                assertTrue("The old row lost its editor request", controlledOpen.isCancelled());
            });
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> clipboard.setContents(previous == null ? new StringSelection("") : previous));
        }
    }

    public void testNewCommitImmediatelyInvalidatesOldMenuBeforeStatusRefresh() throws Exception {
        prepareKeyboardSearch();
        var replacement = writeStore("new results", 2);
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            var previous = panel.resultActions();
            indexService.markObservedInputsChanged();
            assertNotNull("The same committed snapshot is still usable", panel.resultActions());
            indexService.installCommittedIndex(replacement.index(), indexService.captureInputEpoch());
            assertNull("Do not wait for the delayed status reader", panel.resultActions());
            var scope = java.util.Arrays.stream(previous.getChildren((AnActionEvent) null))
                    .filter(a -> DocViewBundle.message("search.module.only").equals(a.getTemplatePresentation().getText()))
                    .findFirst().orElseThrow();
            scope.actionPerformed(AnActionEvent.createEvent(scope, DataContext.EMPTY_CONTEXT, null, ActionPlaces.UNKNOWN,
                    ActionUiKind.NONE, null));
            assertNull(findButton(DocViewBundle.message("search.module.clear", "ui-test")));
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
    }

    public void testSynchronousCancellationEndsIndexOpenWithoutAnIoError() throws Exception {
        prepareKeyboardSearch();
        cancelOpenImmediately = true;
        EdtTestUtil.runInEdtAndWait(panel::openProjectDocs);
        awaitStatus(DocViewBundle.message("project.library.status.cancelled"));
        assertFalse(statusText().contains(DocViewBundle.message("project.library.open.failed")));
        assertTrue(openProjectDocuments().isEmpty());
    }

    public void testEditorCancellationEndsPendingAndReleasesDeferredIndexRefresh() throws Exception {
        prepareKeyboardSearch();
        controlledOpen = new CompletableFuture<>();
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            panel.openProjectDocs();
        });
        await(() -> editorRequests.get() == 1, "the index open reached the IDE");
        var replacement = writeStore("replacement", 3);
        var status = ApplicationManager.getApplication().executeOnPooledThread(
                () -> indexService.status(new EmptyProgressIndicator())).get(5, TimeUnit.SECONDS);
        var apply = DocViewWindowPanel.class.getDeclaredMethod("applyDocumentStatus", ProjectDocumentIndexStatus.class);
        apply.setAccessible(true);
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().clearSelection();
            searchList().setSelectedIndex(0);
            indexService.installCommittedIndex(replacement.index(), indexService.captureInputEpoch());
            apply.invoke(panel, status);
            assertFalse("Neither row selection nor a commit cancels an index open", controlledOpen.isDone());
            controlledOpen.cancel(false);
        });
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
        assertFalse("A cancelled future must not leave Opening in the status",
                statusText().contains(DocViewBundle.message("project.library.open.pending")));
        awaitStatus(DocViewBundle.message("project.library.search.ready", 3, 3));
        controlledOpen = new CompletableFuture<>();
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            invokeResultAction("project.library.open.markdown");
        });
        await(() -> editorRequests.get() == 2, "the row open reached the IDE");
        controlledOpen.completeExceptionally(new java.util.concurrent.CompletionException(
                new com.intellij.openapi.progress.ProcessCanceledException()));
        awaitStatus(DocViewBundle.message("project.library.status.cancelled"));
        assertTrue(openProjectDocuments().isEmpty());
    }

    public void testDirectoryOpenDuringSearchSurvivesIndexReplacement() throws Exception {
        openIndexDuringStatusRefresh(false);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 3, 3));
        assertEquals(-1, searchList().getSelectedIndex());
        assertEquals("Refreshing the list must not cancel an explicit index open",
                List.of(documentRoot.resolve("index.md")), openProjectDocuments());
    }

    public void testEscapeCancelsExplicitIndexOpenAndStillReceivesTheDeferredStatus() throws Exception {
        openIndexDuringStatusRefresh(true);
        awaitStatus(DocViewBundle.message("project.library.status.entries", 3));
        assertEquals(0, listSize());
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 3, 3));
        assertEquals(-1, searchList().getSelectedIndex());
        assertTrue("A cancelled index open must not take focus or open any document", openProjectDocuments().isEmpty());
    }

    private void openIndexDuringStatusRefresh(boolean cancel) throws Exception {
        prepareKeyboardSearch();
        writeStore("replacement snapshot", 3);
        ProjectDocumentIndexStatus status = ApplicationManager.getApplication().executeOnPooledThread(
                () -> indexService.status(new EmptyProgressIndicator())).get(5, TimeUnit.SECONDS);
        var deliverStatus = DocViewWindowPanel.class.getDeclaredMethod("applyDocumentStatus", ProjectDocumentIndexStatus.class);
        deliverStatus.setAccessible(true);
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            panel.openProjectDocs();
            // Deliver a background status notification before the pending open can finish on the EDT.
            deliverStatus.invoke(panel, status);
            if (cancel) invokeEscapeAction(searchList());
        });
    }

    private List<Path> openProjectDocuments() {
        return java.util.Arrays.stream(com.intellij.openapi.fileEditor.FileEditorManager.getInstance(getProject())
                        .getOpenFiles())
                .filter(file -> file.isInLocalFileSystem() && file.toNioPath().startsWith(documentRoot))
                .map(file -> file.toNioPath()).toList();
    }

    public void testSingleDamagedFileStillAllowsSearchingTheRemainingDocuments() throws Exception {
        IndexFixture fixture = writeStore("file damage", 2);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        Files.writeString(fixture.markdownPath(), "user edit");
        EdtTestUtil.runInEdtAndWait(panel::showProjectSearch);
        awaitStatus(DocViewBundle.message("project.library.search.ready", 2, 2));
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            findButton(DocViewBundle.message("project.library.open.markdown")).doClick();
        });
        String message = DocViewBundle.message("project.library.status.inconsistent");
        awaitStatus(message);
        await(() -> statusText().lines().anyMatch(message::equals),
                "the file error and index state must share a single visible message");
        EdtTestUtil.runInEdtAndWait(() -> {
            JLabel label = findComponent(panel, JLabel.class, item -> message.equals(item.getText()));
            assertNotNull(label);
            String tooltip = label.getToolTipText();
            assertTrue(tooltip, tooltip.contains(DocViewBundle.message("project.library.status.entries", 2)));
            assertTrue(tooltip, tooltip.contains(message));
            assertEquals(tooltip, tooltip.indexOf(message), tooltip.lastIndexOf(message));
            assertEquals(tooltip, label.getAccessibleContext().getAccessibleDescription());
        });
        EdtTestUtil.runInEdtAndWait(panel::showCatalog);
        awaitStatus(DocViewBundle.message("project.library.status.inconsistent"));
        EdtTestUtil.runInEdtAndWait(() -> {
            JButton search = findButton(DocViewBundle.message("project.library.search.short"));
            assertTrue("A single verified file failure must leave the valid index searchable", search.isVisible());
            search.doClick();
            queryField().setText("find1");
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        assertTrue(statusText().contains(DocViewBundle.message("project.library.status.inconsistent")));
        assertTrue(searchList().getModel().getElementAt(0).toString().contains("find1()"));
    }

    public void testOpeningAnExternallyReplacedSnapshotReloadsWithoutOpeningTheNewFile() throws Exception {
        prepareKeyboardSearch();
        writeStore("new disk snapshot", 3);
        EdtTestUtil.runInEdtAndWait(() -> {
            searchList().setSelectedIndex(0);
            findButton(DocViewBundle.message("project.library.open.markdown")).doClick();
        });
        await(() -> listSize() == 3, "a refused stale open should refresh the first page");
        EdtTestUtil.runInEdtAndWait(() -> {
            assertEquals(-1, searchList().getSelectedIndex());
            assertFalse(findButton(DocViewBundle.message("project.library.open.markdown")).isEnabled());
            for (var file : com.intellij.openapi.fileEditor.FileEditorManager.getInstance(getProject()).getOpenFiles()) {
                assertFalse(file.isInLocalFileSystem() && file.toNioPath().startsWith(documentRoot));
            }
        });
    }

    public void testPagingAppendsRowsThenReloadsFirstPageWhenSnapshotChanges() throws Exception {
        IndexFixture fixture = writeStore("paging fixture", 41);
        indexService.installCommittedIndex(fixture.index(), indexService.captureInputEpoch());
        awaitStatus(DocViewBundle.message("project.library.search.freshness.current"));
        EdtTestUtil.runInEdtAndWait(() -> panel.showProjectSearch());
        awaitStatus(DocViewBundle.message("project.library.search.ready", 20, 41));
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> results = findComponent(panel, JList.class, list -> true);
            results.setSelectedIndex(3);
            JButton more = findButton(DocViewBundle.message("project.library.search.more"));
            assertTrue(more.isVisible() && more.isEnabled());
            more.doClick();
        });
        awaitStatus(DocViewBundle.message("project.library.search.ready", 40, 41));
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> results = findComponent(panel, JList.class, list -> true);
            assertEquals("Paging without moving focus keeps the user's current selection", 3, results.getSelectedIndex());
            assertEquals(40, results.getModel().getSize());
        });

        IndexFixture replacement = writeStore("replacement snapshot");
        indexService.installCommittedIndex(replacement.index(), indexService.captureInputEpoch());
        EdtTestUtil.runInEdtAndWait(() -> findButton(DocViewBundle.message("project.library.search.more")).doClick());
        awaitStatus(DocViewBundle.message("project.library.search.ready", 1, 1));
        EdtTestUtil.runInEdtAndWait(() -> {
            JList<?> results = findComponent(panel, JList.class, list -> true);
            assertEquals(1, results.getModel().getSize());
            assertTrue(results.getModel().getElementAt(0).toString().contains("replacement snapshot"));
            assertNull(findButton(DocViewBundle.message("project.library.search.more")));
        });
    }

    private void awaitStatus(String expectedText) throws Exception {
        await(() -> statusText().contains(expectedText),
                "visible project-document status should contain: " + expectedText);
    }

    private void await(Check check, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < deadline) {
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            if (check.test()) return;
            Thread.sleep(40);
        }
        fail("Timed out waiting until " + message + "; visible status was: " + statusText());
    }

    private void awaitWithoutSettlingBackground(Check check, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            if (check.test()) return;
            Thread.sleep(20);
        }
        fail("Timed out waiting until " + message + "; visible status was: " + statusText());
    }

    private void awaitLatch(CountDownLatch latch, String message) throws Exception {
        CompletableFuture<Void> ready = new CompletableFuture<>();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                if (!latch.await(8, TimeUnit.SECONDS)) {
                    throw new AssertionError("Timed out waiting until " + message);
                }
                ready.complete(null);
            } catch (Throwable failure) {
                ready.completeExceptionally(failure);
            }
        });
        PlatformTestUtil.waitForFuture(ready, 10_000);
    }

    private static ProgressIndicator waitingIndicator(CountDownLatch waitingReaders) {
        EmptyProgressIndicator delegate = new EmptyProgressIndicator();
        AtomicInteger cancellationChecks = new AtomicInteger();
        AtomicBoolean reportedWaiting = new AtomicBoolean();
        return (ProgressIndicator) Proxy.newProxyInstance(ProgressIndicator.class.getClassLoader(),
                new Class<?>[]{ProgressIndicator.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("checkCanceled") && cancellationChecks.incrementAndGet() >= 8
                            && reportedWaiting.compareAndSet(false, true)) {
                        waitingReaders.countDown();
                    }
                    try {
                        return method.invoke(delegate, arguments);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }

    private boolean hasThreadWaitingForDocumentLock() {
        return Thread.getAllStackTraces().values().stream().anyMatch(stack -> {
            boolean documentRead = false;
            boolean waitingLock = false;
            for (StackTraceElement frame : stack) {
                documentRead |= frame.getClassName().equals(ProjectDocumentIndexService.class.getName())
                        && (frame.getMethodName().equals("search") || frame.getMethodName().equals("status"));
                waitingLock |= frame.getClassName().equals(DocumentStoreLocks.class.getName())
                        && frame.getMethodName().equals("tryAcquire");
            }
            return documentRead && waitingLock;
        });
    }

    private String statusText() {
        String[] visibleText = {""};
        Runnable read = () -> {
            List<String> texts = new ArrayList<>();
            for (JLabel label : findComponents(panel, JLabel.class, label -> true)) {
                String text = label.getText();
                if (text != null && !text.isBlank() && label.isVisible()) texts.add(text);
            }
            visibleText[0] = String.join("\n", texts);
        };
        if (EventQueue.isDispatchThread()) read.run();
        else EdtTestUtil.runInEdtAndWait(read::run);
        return visibleText[0];
    }

    private int listSize() {
        int[] size = {-1};
        Runnable read = () -> {
            JList<?> list = findComponent(panel, JList.class, ignored -> true);
            size[0] = list == null ? -1 : list.getModel().getSize();
        };
        if (EventQueue.isDispatchThread()) read.run();
        else EdtTestUtil.runInEdtAndWait(read::run);
        return size[0];
    }

    private JButton findButton(String text) {
        return findComponent(panel, JButton.class, button -> text.equals(button.getText()));
    }

    private static <T extends Component> T findComponent(Container root, Class<T> type,
                                                           java.util.function.Predicate<T> predicate) {
        for (T component : findComponents(root, type, predicate)) return component;
        return null;
    }

    private static <T extends Component> List<T> findComponents(Container root, Class<T> type,
                                                                  java.util.function.Predicate<T> predicate) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) {
                T typed = type.cast(child);
                if (predicate.test(typed)) matches.add(typed);
            }
            if (child instanceof Container container) matches.addAll(findComponents(container, type, predicate));
        }
        return matches;
    }

    private IndexFixture writeStore(String description) throws Exception {
        return writeStore(description, 1);
    }

    private IndexFixture writeStore(String description, int entryCount) throws Exception {
        List<EntryData> entries = new ArrayList<>();
        for (int i = 0; i < entryCount; i++) {
            entries.add(writeEntry(description, i == 0 ? "find" : "find" + i, "spring", "GET", "/library"));
        }
        return writeStore(entries);
    }

    private IndexFixture writeStore(List<EntryData> entries) throws Exception {
        entries.sort(Comparator.comparing(entry -> entry.identity().canonicalForm()));
        byte[] indexMarkdown = "# Project API documents\n".getBytes(StandardCharsets.UTF_8);
        IndexData unsigned = new IndexData("0".repeat(64), "2026-10-24T00:00:00Z", "test", "1".repeat(64), false,
                new FileData("index.md", ProjectDocumentFormat.sha256(indexMarkdown)), entries);
        IndexData index = new IndexData(ProjectDocumentFormat.computeSnapshotId(unsigned), unsigned.generatedAt(),
                unsigned.producerVersion(), unsigned.generatorFingerprint(), unsigned.hasUnsavedDocuments(),
                unsigned.markdownIndex(), unsigned.entries());
        Files.write(documentRoot.resolve("index.md"), indexMarkdown);
        Files.write(documentRoot.resolve("index.json"), ProjectDocumentFormat.writeIndex(index));
        String relativeMarkdownPath = entries.getFirst().markdown().path();
        return new IndexFixture(index, documentRoot.resolve(relativeMarkdownPath), relativeMarkdownPath);
    }

    private EntryData writeEntry(String description, String methodName, String framework, String method, String path) throws Exception {
        return writeEntry(description, methodName, framework, method, path, "ui-test");
    }

    private EntryData writeEntry(String description, String methodName, String framework, String method, String path,
                                 String module) throws Exception {
        ProjectDocumentIdentity identity = ProjectDocumentIdentity.of(module,
                "src/main/java/example/LibraryApi.java", "example.LibraryApi", methodName, List.of());
        IdentityData identityData = new IdentityData(identity.moduleName(), identity.qualifiedClassName(),
                identity.methodName(), identity.parameterTypes(), identity.displaySignature(), identity.canonicalForm());
        SourceData source = new SourceData(identity.sourcePath(), 1,
                ProjectDocumentFormat.sha256("fictional source".getBytes(StandardCharsets.UTF_8)),
                "ide-document-text");
        ApiData api = new ApiData(identity.sha256(), identityData, "Library API", description, framework, method,
                path, List.of("ui-test", "audit-tag"), source, List.of(), List.of(), null, null,
                new ExamplesData(null, null), "");
        byte[] apiBytes = ProjectDocumentFormat.writeApi(api);
        String relativeMarkdownPath = "apis/" + identity.pageFileName();
        String relativeDetailPath = relativeMarkdownPath.substring(0, relativeMarkdownPath.length() - 3) + ".json";
        byte[] markdownBytes = ("# Library API\n\n" + description + "\n").getBytes(StandardCharsets.UTF_8);
        Path markdownPath = documentRoot.resolve(relativeMarkdownPath);
        Files.createDirectories(markdownPath.getParent());
        Files.write(markdownPath, markdownBytes);
        Files.write(documentRoot.resolve(relativeDetailPath), apiBytes);
        return new EntryData(identity.sha256(), identityData, "Library API", description, framework, method,
                path, List.of("ui-test", "audit-tag"), source,
                new FileData(relativeMarkdownPath, ProjectDocumentFormat.sha256(markdownBytes)),
                new FileData(relativeDetailPath, ProjectDocumentFormat.sha256(apiBytes)));
    }

    private static void deleteTree(Path root) throws Exception {
        if (root == null || !Files.exists(root)) return;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    @FunctionalInterface
    private interface Check {
        boolean test() throws Exception;
    }

    private record IndexFixture(IndexData index, Path markdownPath, String relativeMarkdownPath) {
    }
}
