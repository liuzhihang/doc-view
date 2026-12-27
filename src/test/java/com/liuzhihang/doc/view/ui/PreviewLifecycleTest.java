package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionToolbar;
import com.intellij.openapi.actionSystem.ActionUiKind;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.actionSystem.ToggleAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.event.DocumentEvent;
import com.intellij.openapi.editor.event.DocumentListener;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.util.Computable;
import com.intellij.openapi.ui.popup.JBPopup;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.util.registry.Registry;
import com.intellij.openapi.util.registry.RegistryValue;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiMethod;
import com.intellij.testFramework.DumbModeTestUtils;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.jcef.JBCefApp;
import com.intellij.ui.speedSearch.SpeedSearchSupply;
import com.intellij.util.ui.UIUtil;
import com.intellij.util.concurrency.AppExecutorUtil;
import org.intellij.plugins.markdown.ui.preview.MarkdownHtmlPanel;
import org.intellij.plugins.markdown.ui.preview.html.MarkdownUtil;
import org.jetbrains.concurrency.CancellablePromise;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.dto.DocViewData;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.service.DocViewService;
import com.liuzhihang.doc.view.service.impl.DubboDocViewServiceImpl;
import com.liuzhihang.doc.view.testsupport.AnnotationStubs;

import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.Component;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class PreviewLifecycleTest extends LightJavaCodeInsightFixtureTestCase {

    private Project project;
    private EditorFactory editorFactory;
    private Set<Editor> editorsBefore;
    private Editor unrelatedEditor;
    private PsiClass fixtureClass;
    private PsiClass listFixtureClass;
    private final List<PreviewForm> forms = new ArrayList<>();
    private RegistryValue jcefEnabled;
    private RegistryValue jcefTestMode;
    private boolean originalJcefEnabled;
    private boolean originalJcefTestMode;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        project = getProject();
        editorFactory = EditorFactory.getInstance();
        editorsBefore = editorsForProject();
        jcefEnabled = Registry.get("ide.browser.jcef.enabled");
        jcefTestMode = Registry.get("ide.browser.jcef.testMode.enabled");
        originalJcefEnabled = jcefEnabled.asBoolean();
        originalJcefTestMode = jcefTestMode.asBoolean();
        jcefTestMode.setValue(true);
        jcefEnabled.setValue(false);
        AnnotationStubs.installSpringWeb(myFixture);
        AnnotationStubs.installDubbo(myFixture);
        fixtureClass = myFixture.addClass("package preview; public class PreviewFixture {}");

        EdtTestUtil.runInEdtAndWait(() -> {
            unrelatedEditor = editorFactory.createViewer(
                    editorFactory.createDocument("unrelated editor"), project, EditorKind.UNTYPED);
        });
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (project != null && editorFactory != null) {
                EdtTestUtil.runInEdtAndWait(() -> {
                    for (PreviewForm form : forms) {
                        JBPopup popup = fieldValue(form, "popup", JBPopup.class);
                        if (popup != null && !popup.isDisposed()) {
                            popup.cancel();
                        }
                        if (Disposable.class.isInstance(form)) {
                            ((Disposable) form).dispose();
                        }
                    }
                    releaseCreatedEditors();
                });
            }
        } finally {
            try {
                if (jcefEnabled != null && jcefTestMode != null) {
                    jcefEnabled.setValue(originalJcefEnabled);
                    jcefTestMode.setValue(true);
                    JBCefApp.isSupported();
                    jcefTestMode.setValue(originalJcefTestMode);
                }
            } finally {
                super.tearDown();
            }
        }
    }

    public void testUnshownFormDoesNotAllocateEditorOrAffectUnrelatedEditor() throws Exception {
        Set<Editor> editorsBeforeForm = editorsForProject();
        createForm();

        assertEquals("Constructing a preview that was never shown must not allocate a source viewer",
                editorsBeforeForm, editorsForProject());
        assertTrue("An unrelated editor must remain available", isEditorAlive(unrelatedEditor));
    }

    public void testPopupCloseReleasesOnlyThePreviewEditor() throws Exception {
        Set<Editor> editorsBeforePreview = editorsForProject();
        PreviewForm form = createForm();

        try {
            EdtTestUtil.runInEdtAndWait(form::popup);
        } catch (RuntimeException ignoredInFixture) {
            // Light fixtures may not provide a window for showing the popup. The implementation
            // must still release resources created before the show attempt fails.
        }

        JBPopup popup = fieldValue(form, "popup", JBPopup.class);
        if (popup != null && !popup.isDisposed()) {
            EdtTestUtil.runInEdtAndWait(popup::cancel);
        }

        assertEquals("Closing or failing to show a preview must release its viewer",
                editorsBeforePreview, editorsForProject());
        assertTrue("Closing a preview must preserve an unrelated editor", isEditorAlive(unrelatedEditor));
    }

    public void testReopeningAfterHtmlSelectionKeepsIndependentPreviewResources() throws Exception {
        PreviewForm first = createForm();
        PreviewForm second = createForm();
        MarkdownHtmlPanel panel = capturingHtmlPanel(
                new ArrayList<>(), new AtomicBoolean(), new CountDownLatch(1));

        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(first);
            setField(first, "markdownHtmlPanel", panel);
            invoke(first, "setHtmlPreview", new Class<?>[]{boolean.class}, true);
            try {
                // This fixture has no JCEF. The new form needs its own mode and a safe source fallback.
                initializeUi(second);
                assertNotNull(fieldValue(second, "markdownEditor", Editor.class));
                assertNull(fieldValue(second, "markdownHtmlPanel", MarkdownHtmlPanel.class));
                assertTrue(fieldValue(first, "previewIsHtml", AtomicBoolean.class).get());
                assertFalse(fieldValue(second, "previewIsHtml", AtomicBoolean.class).get());
            } finally {
                invoke(first, "setHtmlPreview", new Class<?>[]{boolean.class}, false);
                first.dispose();
                second.dispose();
            }
        });
    }

    public void testClosingHtmlPreviewDetachesItsComponent() throws Exception {
        PreviewForm form = createForm();
        MarkdownHtmlPanel panel = capturingHtmlPanel(
                new ArrayList<>(), new AtomicBoolean(), new CountDownLatch(1));

        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            setField(form, "markdownHtmlPanel", panel);
            invoke(form, "setHtmlPreview", new Class<?>[]{boolean.class}, true);
            JPanel contentPanel = fieldValue(form, "previewContentPanel", JPanel.class);
            Component htmlComponent = contentPanel.getComponent(0);
            assertSame(contentPanel, htmlComponent.getParent());

            form.dispose();

            assertNull("A closed popup must not retain the HTML component in its content panel",
                    htmlComponent.getParent());
        });
    }

    public void testNewRenderClearsPreviousMarkdownAndShowsVisibleProgress() throws Exception {
        PreviewForm form = createForm();
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));

        DocView previous = new DocView("PreviousDoc");
        previous.setPsiClass(fixtureClass);
        DocView failing = new DocView("FailingDoc");
        failing.setPsiClass(fixtureClass);

        AtomicReference<String> loadingState = new AtomicReference<>();
        AtomicReference<Object> loadingExport = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", previous);
            setField(form, "currentMarkdownText", "# Previous document\n");
            setDocumentText(form, "# Previous document\n");
            setField(form, "currentDocView", failing);
            invoke(form, "renderMarkdown", new Class<?>[]{DocView.class}, failing);
            loadingState.set(fieldValue(form, "markdownDocument", Document.class).getText());
            loadingExport.set(invoke(form, "captureSingleExport", new Class<?>[0]));
        });

        assertTrue("A new selection must replace stale content with a current loading or terminal state",
                DocViewBundle.message("ui.preview.rendering").equals(loadingState.get())
                        || DocViewBundle.message("ui.preview.render.failed").equals(loadingState.get()));
        assertNull("Progress text must not remain available as exportable Markdown",
                fieldValue(form, "currentMarkdownText", String.class));
        assertNull("An in-progress selection must not produce a single-document export snapshot", loadingExport.get());
    }

    public void testFailedRenderReplacesProgressWithVisibleTerminalState() throws Exception {
        PreviewForm form = createForm();
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));
        DocView failing = new DocView("FailingDoc");
        failing.setPsiClass(fixtureClass);
        // DocViewData dereferences the framework type; null creates a deterministic generation failure.
        failing.setType(null);

        AtomicReference<String> initialLoadingState = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", failing);
            invoke(form, "renderMarkdown", new Class<?>[]{DocView.class}, failing);
            initialLoadingState.set(fieldValue(form, "markdownDocument", Document.class).getText());
        });

        assertTrue("The real preview editor should show a rendering or current terminal state",
                DocViewBundle.message("ui.preview.rendering").equals(initialLoadingState.get())
                        || DocViewBundle.message("ui.preview.render.failed").equals(initialLoadingState.get()));
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline
                && DocViewBundle.message("ui.preview.rendering").equals(documentText(form))) {
            Thread.sleep(20);
        }
        String visibleText = documentText(form);
        assertEquals("A failed current request must replace the visible rendering state",
                DocViewBundle.message("ui.preview.render.failed"), visibleText);
        assertNull("A failed generation must not expose stale Markdown", fieldValue(form, "currentMarkdownText", String.class));
    }

    public void testTemplateSyntaxErrorIsActionableAndRetryRestoresBody() throws Exception {
        PreviewForm form = createListForm();
        TemplateSettings settings = TemplateSettings.getInstance(getProject());
        String original = settings.getDubboTemplate();
        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                settings.setDubboTemplate("#if(");
                initializeUi(form);
                invoke(form, "buildDoc", new Class<?>[0]);
            });
            awaitPreviewStatusCallbacks();
            String status = documentText(form);
            assertTrue(status, status.contains("Dubbo") && status.contains("1") && status.contains("5"));
            assertFalse(status.contains("Encountered"));
            assertFalse(status.contains("#if("));
            EdtTestUtil.runInEdtAndWait(() -> {
                assertRecoveryFits(form, true);
                assertActionEnabled(form, "action.copy", false);
                assertActionEnabled(form, "action.export", false);
                settings.setDubboTemplate("Repaired template");
                fieldValue(form, "retryButton", JButton.class).doClick(0);
                assertFalse(fieldValue(form, "editTemplateLink", JButton.class).isVisible());
                assertAccessibleRecoveryActions(form);
            });
            awaitMarkdown(form, "Repaired template");
            EdtTestUtil.runInEdtAndWait(() -> {
                assertFalse(fieldValue(form, "retryButton", JButton.class).isVisible());
                assertAccessibleRecoveryActions(form);
                assertActionEnabled(form, "action.copy", true);
                assertActionEnabled(form, "action.export", true);
                assertEquals(1L, fieldValue(form, "loadRequest", AtomicLong.class).get());
            });
        } finally {
            settings.setDubboTemplate(original);
        }
    }

    public void testClassPreviewKeepsWholeRouteSegmentsWhenAvailable() throws Exception {
        EdtTestUtil.runInEdtAndWait(() -> {
            String route = "GET /v1/billing/organizations/users/by-name";
            var item = new PreviewCatalogItem("Users", route, "Users  find(String)  " + route, "find(String)");
            var renderer = new PreviewCatalogItem.Renderer();
            var list = new javax.swing.JList<>(new PreviewCatalogItem[]{item});
            javax.swing.JLabel detail = (javax.swing.JLabel) renderer.getComponent(1);
            var metrics = detail.getFontMetrics(detail.getFont());
            int padding = renderer.getInsets().left + renderer.getInsets().right;
            list.setSize(padding + metrics.stringWidth("GET …/users/by-name") + 5, 100);
            renderer.getListCellRendererComponent(list, item, 0, true, true);
            assertEquals("GET …/users/by-name", detail.getText());
            assertTrue(renderer.getToolTipText().contains(route));
            list.setSize(padding + metrics.stringWidth(route), 100);
            renderer.getListCellRendererComponent(list, item, 0, false, true);
            assertEquals(route, detail.getText());
        });
    }

    public void testClassPreviewSpeedSearchUsesSignaturesAndRoutesWithoutAddingRows() throws Exception {
        PsiClass owner = myFixture.addClass("""
                package preview;
                import org.springframework.web.bind.annotation.*;
                @RestController public class Directory {
                    /** Details */
                    @GetMapping("/organizations/warehouses/users/by-id") public void find(long id) {}
                    /** Details */
                    @GetMapping("/organizations/warehouses/users/by-name") public void find(String name) {}
                    /** Status */
                    @GetMapping("/monitor/live") public void checkHealth() {}
                }
                """);
        PreviewForm form = openClassPreview(owner);
        EdtTestUtil.runInEdtAndWait(() -> {
            var list = fieldValue(form, "catalogList", javax.swing.JList.class);
            var speed = SpeedSearchSupply.getSupply(list, true);
            assertNotNull("The class preview must support IDE speed search", speed);
            assertEquals(3, list.getModel().getSize());
            speed.findAndSelectElement("by-name");
            assertEquals(1, list.getSelectedIndex());
            speed.findAndSelectElement("checkHealth");
            assertEquals(2, list.getSelectedIndex());
            assertEquals("Status", list.getSelectedValue().toString());
            speed.findAndSelectElement("find(long)");
            assertEquals(0, list.getSelectedIndex());
            speed.findAndSelectElement("monitor/live");
            assertEquals(2, list.getSelectedIndex());
            assertEquals("/monitor/live", fieldValue(form, "currentDocView", DocView.class).getPath());
            AnAction upload = previewAction(form, "action.upload");
            upload.actionPerformed(previewEvent(upload));
            assertNull("An off-screen toolbar must not leave an upload menu behind", fieldValue(form, "uploadMenu", JBPopup.class));
        });
        awaitPreviewStatusCallbacks();
        assertTrue(documentText(form).contains("/monitor/live"));
    }

    private static final String ORIGINAL = """
            package preview;
            import org.springframework.web.bind.annotation.*;
            @RestController public class RefreshApi {
                @GetMapping("/first") public void find(int id) {}
                @GetMapping("/second") public void find(long id) {}
            }
            """;
    private static final String REORDERED = ORIGINAL.replace("first", "updated").replace("second", "other")
            .replace("long id", "int key").replace("int id", "long id");

    private void refresh(PreviewForm form) {
        EdtTestUtil.runInEdtAndWait(() -> {
            var action = previewAction(form, "ui.preview.refresh");
            action.actionPerformed(previewEvent(action));
        });
        awaitRefresh(form);
    }

    private static void awaitRefresh(PreviewForm form) {
        // A document commit can enqueue the load after the background queue first becomes idle.
        Document document = fieldValue(form, "markdownDocument", Document.class);
        var pending = Set.of(DocViewBundle.message("ui.preview.loading"), DocViewBundle.message("ui.preview.rendering"));
        PlatformTestUtil.waitWithEventsDispatching("Preview refresh should reach a terminal state",
                () -> !pending.contains(document.getText()), 5_000);
    }

    private void editSource(Document document, String text) {
        WriteCommandAction.runWriteCommandAction(project, () -> document.setText(text));
    }

    public void testPinnedRefreshKeepsOverloadAcrossUnsavedReorderAndDoesNotGuessAfterRemoval() throws Exception {
        var owner = myFixture.addClass(ORIGINAL);
        var source = PsiDocumentManager.getInstance(project).getDocument(owner.getContainingFile());
        var form = openClassPreview(owner);
        var rows = fieldValue(form, "catalogList", javax.swing.JList.class);
        EdtTestUtil.runInEdtAndWait(() -> {
            var pin = (ToggleAction) previewAction(form, "action.pin");
            pin.setSelected(previewEvent(pin), true);
            rows.setSelectedIndex(1);
        });
        awaitPreviewStatusCallbacks();
        assertTrue(documentText(form).contains("/second"));
        editSource(source, REORDERED);
        refresh(form);
        assertEquals(0, rows.getSelectedIndex());
        assertTrue(fieldValue(form, "pinned", Boolean.class));
        assertTrue(documentText(form), documentText(form).contains("/updated"));
        assertTrue(FileDocumentManager.getInstance().isDocumentUnsaved(source));
        editSource(source, REORDERED.replace("int key", "long key"));
        refresh(form);
        assertEquals(-1, rows.getSelectedIndex());
        assertEquals(DocViewBundle.message("ui.preview.refresh.missing"), documentText(form));
        assertNoOldOutputs(form);
        editSource(source, REORDERED.replace("long id", "boolean id"));
        refresh(form);
        assertEquals(-1, rows.getSelectedIndex());
        assertEquals(DocViewBundle.message("ui.preview.refresh.missing"), documentText(form));
        assertNoOldOutputs(form);
        EdtTestUtil.runInEdtAndWait(() -> rows.setSelectedIndex(1));
        awaitPreviewStatusCallbacks();
        assertTrue(documentText(form).contains("/other"));
    }

    public void testSingleMethodRefreshUsesCurrentTemplateAndNeverFallsBackToClass() throws Exception {
        var owner = myFixture.addClass(ORIGINAL);
        var source = PsiDocumentManager.getInstance(project).getDocument(owner.getContainingFile());
        var form = new PreviewForm(owner, owner.getMethods()[1]);
        forms.add(form);
        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            invoke(form, "buildDoc", new Class<?>[0]);
        });
        awaitPreviewStatusCallbacks();
        assertTrue(documentText(form).contains("/second"));
        var settings = TemplateSettings.getInstance(project);
        String previous = settings.getSpringTemplate();
        try {
            settings.setSpringTemplate("Current $DocView.path");
            editSource(source, REORDERED);
            refresh(form);
            assertEquals("Current /updated", documentText(form));
            assertEquals(1, fieldValue(form, "docViewList", List.class).size());
            editSource(source, REORDERED.replace("long id", "double id"));
            refresh(form);
            assertEquals(DocViewBundle.message("ui.preview.refresh.unavailable"), documentText(form));
            assertNoOldOutputs(form);
            editSource(source, ORIGINAL);
            EdtTestUtil.runInEdtAndWait(() -> fieldValue(form, "retryButton", JButton.class).doClick(0));
            awaitRefresh(form);
            assertEquals("Current /second", documentText(form));
        } finally {
            settings.setSpringTemplate(previous);
        }
    }

    private static void assertNoOldOutputs(PreviewForm form) {
        EdtTestUtil.runInEdtAndWait(() -> {
            assertNull(fieldValue(form, "currentDocView", DocView.class));
            assertNull(fieldValue(form, "currentMarkdownText", String.class));
            assertActionEnabled(form, "action.upload", false);
            assertActionEnabled(form, "action.copy", false);
            assertActionEnabled(form, "action.export", false);
            assertNull(invoke(form, "captureAllExport", new Class<?>[0]));
        });
    }

    public void testRefreshRejectsOlderLoadsAndRendersAndCannotFollowRenamedOwner() throws Exception {
        var owner = myFixture.addClass(ORIGINAL);
        var source = PsiDocumentManager.getInstance(project).getDocument(owner.getContainingFile());
        var form = openClassPreview(owner);
        editSource(source, ORIGINAL.replace("RefreshApi", "OtherApi"));
        EdtTestUtil.runInEdtAndWait(() -> {
            long load = fieldValue(form, "loadRequest", AtomicLong.class).get();
            long render = fieldValue(form, "renderRequest", AtomicLong.class).get();
            DocView old = fieldValue(form, "currentDocView", DocView.class);
            assertNotNull(old);
            var action = previewAction(form, "ui.preview.refresh");
            action.actionPerformed(previewEvent(action));
            invoke(form, "applyDocViewList", new Class<?>[]{List.class, Map.class, List.class, long.class},
                    List.of(old), Map.of(), List.of(), load);
            invoke(form, "applyMarkdown", new Class<?>[]{DocView.class, String.class, String.class, long.class},
                    old, "Stale", null, render);
            assertNoOldOutputs(form);
            assertActionEnabled(form, "action.upload.all", false);
            assertActionEnabled(form, "action.export.all", false);
            assertEquals(0, fieldValue(form, "catalogList", javax.swing.JList.class).getModel().getSize());
        });
        awaitRefresh(form);
        assertEquals(DocViewBundle.message("ui.preview.refresh.unavailable"), documentText(form));
        assertNoOldOutputs(form);
    }

    public void testRefreshDuringIndexingAndCancellationKeepsTargetForRetry() throws Exception {
        var form = openClassPreview(myFixture.addClass(ORIGINAL));
        var rows = fieldValue(form, "catalogList", javax.swing.JList.class);
        EdtTestUtil.runInEdtAndWait(() -> rows.setSelectedIndex(1));
        awaitPreviewStatusCallbacks();
        DumbModeTestUtils.runInDumbModeSynchronously(project, () -> {
            var action = previewAction(form, "ui.preview.refresh");
            action.actionPerformed(previewEvent(action));
        });
        assertNoOldOutputs(form);
        assertEquals(DocViewBundle.message("ui.preview.refresh.indexing"), documentText(form));
        EdtTestUtil.runInEdtAndWait(() -> fieldValue(form, "retryButton", JButton.class).doClick(0));
        awaitRefresh(form);
        assertTrue(documentText(form).contains("/second"));
        var dubbo = createListForm();
        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(dubbo);
            invoke(dubbo, "buildDoc", new Class<?>[0]);
        });
        awaitPreviewStatusCallbacks();
        Disposable owner = Disposer.newDisposable();
        try {
            replaceListService(owner, () -> { throw new ProcessCanceledException(); });
            refresh(dubbo);
            assertEquals(DocViewBundle.message("ui.preview.load.cancelled"), documentText(dubbo));
            assertNoOldOutputs(dubbo);
        } finally {
            Disposer.dispose(owner);
        }
        EdtTestUtil.runInEdtAndWait(() -> fieldValue(dubbo, "retryButton", JButton.class).doClick(0));
        awaitRefresh(dubbo);
        assertNotNull(fieldValue(dubbo, "currentMarkdownText", String.class));
    }

    public void testPinOnlyAffectsThisPreviewAndCloseIsAvailable() throws Exception {
        PreviewForm first = createForm();
        PreviewForm second = createForm();
        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(first);
            initializeUi(second);
            ToggleAction a = (ToggleAction) previewAction(first, "action.pin");
            ToggleAction b = (ToggleAction) previewAction(second, "action.pin");
            try {
                a.setSelected(previewEvent(a), true);
                assertTrue(a.isSelected(previewEvent(a)));
                assertFalse("Pin must not leak into another window", b.isSelected(previewEvent(b)));
                assertActionEnabled(first, "action.preview.close", true);
            } finally {
                a.setSelected(previewEvent(a), false);
            }
        });
    }

    public void testCancelledRenderDisablesBodyActionsAndCanRetryWithoutReloading() throws Exception {
        PreviewForm form = createListForm();
        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            assertActionEnabled(form, "action.copy", false);
            assertActionEnabled(form, "action.export", false);
            assertActionEnabled(form, "action.upload", false);
            assertActionEnabled(form, "action.export.all", false);
            assertActionEnabled(form, "action.upload.all", false);
            invoke(form, "buildDoc", new Class<?>[0]);
        });
        awaitPreviewStatusCallbacks();
        EdtTestUtil.runInEdtAndWait(() -> {
            DocView selected = fieldValue(form, "currentDocView", DocView.class);
            assertNotNull(selected);
            long rendering = fieldValue(form, "renderRequest", AtomicLong.class).get();
            long loading = fieldValue(form, "loadRequest", AtomicLong.class).get();
            assertActionEnabled(form, "action.copy", true);
            invoke(form, "handleRenderCancellation", new Class<?>[]{long.class}, rendering);
            assertActionEnabled(form, "action.copy", false);
            assertActionEnabled(form, "action.export", false);
            assertActionEnabled(form, "action.export.all", true);
            assertActionEnabled(form, "action.upload", true);
            assertNull(invoke(form, "captureSingleExport", new Class<?>[0]));
            JButton retry = fieldValue(form, "retryButton", JButton.class);
            assertTrue(retry.isVisible());
            assertRecoveryFits(form, false);
            retry.doClick(0);
            assertFalse(retry.isVisible());
            assertAccessibleRecoveryActions(form);
            assertSame(selected, fieldValue(form, "currentDocView", DocView.class));
            assertEquals(loading, fieldValue(form, "loadRequest", AtomicLong.class).get());
            assertEquals(rendering + 1, fieldValue(form, "renderRequest", AtomicLong.class).get());
            invoke(form, "handleRenderCancellation", new Class<?>[]{long.class}, rendering);
            assertFalse(retry.isVisible());
        });
        awaitPreviewStatusCallbacks();
        EdtTestUtil.runInEdtAndWait(() -> {
            assertActionEnabled(form, "action.copy", true);
            assertActionEnabled(form, "action.export", true);
            assertNotNull(invoke(form, "captureSingleExport", new Class<?>[0]));
        });
    }

    private static void assertAccessibleRecoveryActions(PreviewForm form, JButton... expected) {
        var context = fieldValue(form, "recoveryPanel", JPanel.class).getAccessibleContext();
        assertEquals("Available recovery actions", expected.length, context.getAccessibleChildrenCount());
        for (int i = 0; i < expected.length; i++) {
            assertSame(expected[i], context.getAccessibleChild(i));
        }
    }

    private static void assertRecoveryFits(PreviewForm form, boolean templateError) {
        JPanel panel = fieldValue(form, "previewPanel", JPanel.class);
        JButton retry = fieldValue(form, "retryButton", JButton.class);
        JButton edit = fieldValue(form, "editTemplateLink", JButton.class);
        assertTrue(retry.isVisible());
        assertEquals(templateError, edit.isVisible());
        if (templateError) assertAccessibleRecoveryActions(form, edit, retry);
        else assertAccessibleRecoveryActions(form, retry);
        for (int width : new int[]{panel.getMinimumSize().width, 600}) {
            panel.setSize(width, 300);
            panel.doLayout();
            var controls = (JPanel) retry.getParent();
            controls.doLayout();
            for (JButton button : List.of(retry, edit)) {
                if (!button.isVisible()) continue;
                assertTrue(button.getText(), button.getWidth() >= button.getPreferredSize().width);
                assertTrue(button.getText() + " exceeds the available " + width + " px",
                        new java.awt.Rectangle(controls.getSize()).contains(button.getBounds()));
            }
            if (templateError) assertFalse(edit.getBounds().intersects(retry.getBounds()));
        }
    }

    public void testLoadRetryStartsOneNewRequestAndEmptyResultDoesNotOfferRetry() throws Exception {
        PreviewForm form = createListForm();
        Disposable owner = Disposer.newDisposable();
        try {
            AtomicInteger calls = new AtomicInteger();
            replaceListService(owner, () -> {
                if (calls.incrementAndGet() == 1) throw new ProcessCanceledException();
                return List.of();
            });
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                invoke(form, "buildDoc", new Class<?>[0]);
            });
            awaitMarkdown(form, DocViewBundle.message("ui.preview.load.cancelled"));
            EdtTestUtil.runInEdtAndWait(() -> {
                JButton retry = fieldValue(form, "retryButton", JButton.class);
                assertTrue(retry.isVisible());
                assertAccessibleRecoveryActions(form, retry);
                retry.doClick(0);
                assertFalse(retry.isVisible());
                assertAccessibleRecoveryActions(form);
            });
            awaitMarkdown(form, DocViewBundle.message("ui.preview.empty"));
            assertEquals(2, calls.get());
            assertFalse(fieldValue(form, "retryButton", JButton.class).isVisible());
        } finally {
            Disposer.dispose(owner);
        }
    }

    private static AnAction previewAction(PreviewForm form, String key) {
        String label = DocViewBundle.message(key);
        for (Component component : UIUtil.uiTraverser(fieldValue(form, "rootPanel", JPanel.class))) {
            if (component instanceof ActionToolbar toolbar) {
                for (AnAction action : toolbar.getActionGroup().getChildren(null)) {
                    if (label.equals(action.getTemplatePresentation().getText())) return action;
                }
            }
        }
        throw new AssertionError("Missing preview action: " + label);
    }

    private static AnActionEvent previewEvent(AnAction action) {
        return AnActionEvent.createEvent(action, DataContext.EMPTY_CONTEXT, null, ActionPlaces.UNKNOWN,
                ActionUiKind.NONE, null);
    }

    private static void assertActionEnabled(PreviewForm form, String key, boolean expected) {
        AnAction action = previewAction(form, key);
        var event = previewEvent(action);
        action.update(event);
        assertEquals(key, expected, event.getPresentation().isEnabled());
    }

    public void testRealSpringCatalogUsesRoutesForDuplicateNamesAndKeepsTheExportName() throws Exception {
        myFixture.addClass("""
                package org.springframework.web.bind.annotation;
                public @interface PostMapping { String[] value() default {}; }
                """);
        PsiClass owner = myFixture.addClass("""
                package preview;
                import org.springframework.web.bind.annotation.*;
                @RestController public class CustomerApi {
                    @GetMapping("/users") public void users() {}
                    @PostMapping("/users") public void users(long id) {}
                    @GetMapping("/health") public void health() {}
                }
                """);
        PreviewForm form = openClassPreview(owner);
        EdtTestUtil.runInEdtAndWait(() -> {
            javax.swing.JList<?> rows = fieldValue(form, "catalogList", javax.swing.JList.class);
            assertEquals(3, rows.getModel().getSize());
            assertEquals("users  GET /users", rows.getModel().getElementAt(0).toString());
            assertEquals("users  POST /users", rows.getModel().getElementAt(1).toString());
            assertEquals("health", rows.getModel().getElementAt(2).toString());
            assertTrue("Only colliding titles need a second line",
                    rows.getCellBounds(0, 0).height > rows.getCellBounds(2, 2).height);
            rows.setSelectedIndex(1);
            DocView selected = fieldValue(form, "currentDocView", DocView.class);
            assertEquals("POST", selected.getMethod());
            assertEquals("users", selected.getName());
        });
        awaitPreviewStatusCallbacks();
        EdtTestUtil.runInEdtAndWait(() -> {
            String text = fieldValue(form, "currentMarkdownText", String.class);
            assertNotNull(text);
            assertTrue(text, text.contains("POST") && text.contains("/users"));
            assertFalse("Random file suffix must not appear in the Markdown title", text.contains("users_"));
        });
    }

    public void testSourceAndRequestActionsFollowTheSelectedPreview() throws Exception {
        PsiClass owner = myFixture.addClass("""
                package preview;
                import org.springframework.web.bind.annotation.*;
                @RestController public class PreviewRoutes {
                    @GetMapping("/one") public void one() {}
                    @GetMapping("/two") public void two() {}
                }
                """);
        PreviewForm form = openClassPreview(owner);
        EdtTestUtil.runInEdtAndWait(() -> {
            var list = fieldValue(form, "catalogList", javax.swing.JList.class);
            var source = previewAction(form, "search.source");
            var http = previewAction(form, "search.http");
            var event = previewEvent(http);
            http.update(event);
            assertTrue(event.getPresentation().isVisible());
            assertActionEnabled(form, "search.source", true);
            list.setSelectedIndex(1);
            var method = fieldValue(form, "currentDocView", DocView.class).getPsiMethod();
            assertEquals("two", method.getName());
            source.actionPerformed(previewEvent(source));
            var editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).getSelectedTextEditor();
            assertNotNull(editor);
            assertEquals(method.getTextOffset(), editor.getCaretModel().getOffset());
            setField(form, "currentDocView", null);
            assertActionEnabled(form, "search.source", false);
            assertActionEnabled(form, "search.http", false);
        });
    }

    public void testDubboOverloadsAndEqualRoutesUseStableJavaSignatures() throws Exception {
        PsiClass dubbo = myFixture.addClass("""
                package preview;
                @org.apache.dubbo.config.annotation.DubboService
                public interface CustomerLookup {
                    void find(long id);
                    void find(int id);
                }
                """);
        PsiClass spring = myFixture.addClass("""
                package preview;
                import org.springframework.web.bind.annotation.*;
                @RestController public class FilteredCustomers {
                    @GetMapping("/users") public void find(long id) {}
                    @GetMapping("/users") public void find(int id) {}
                }
                """);
        for (PsiClass owner : List.of(dubbo, spring)) {
            PreviewForm form = openClassPreview(owner);
            EdtTestUtil.runInEdtAndWait(() -> {
                var http = previewAction(form, "search.http");
                var event = previewEvent(http);
                http.update(event);
                assertEquals(owner == spring, event.getPresentation().isVisible());
                assertActionEnabled(form, "search.source", true);
                javax.swing.JList<?> rows = fieldValue(form, "catalogList", javax.swing.JList.class);
                assertEquals(2, rows.getModel().getSize());
                assertEquals("find  find(long)", rows.getModel().getElementAt(0).toString());
                assertEquals("find  find(int)", rows.getModel().getElementAt(1).toString());
            });
        }
    }

    private PreviewForm openClassPreview(PsiClass owner) throws Exception {
        PreviewForm form = createForm(owner);
        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            invoke(form, "buildDoc", new Class<?>[0]);
        });
        awaitPreviewStatusCallbacks();
        return form;
    }

    public void testDuplicateTitlesUseTheSelectedEntryAndWaitForTheStableEvent() throws Exception {
        PreviewForm form = createForm();
        DocView first = new DocView("Same title");
        DocView second = new DocView("Same title");
        first.setPsiClass(fixtureClass);
        second.setPsiClass(fixtureClass);
        second.setPath("/second");

        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            fieldValue(form, "loadRequest", AtomicLong.class).set(1L);
            invoke(form, "applyDocViewList", new Class<?>[]{List.class, Map.class, List.class, long.class},
                    List.of(first, second), Map.of(first, "First", second, "Second"),
                    PreviewCatalogItem.capture(List.of(first, second)), 1L);
            javax.swing.JList<?> rows = fieldValue(form, "catalogList", javax.swing.JList.class);
            AtomicLong requests = fieldValue(form, "renderRequest", AtomicLong.class);
            assertEquals(2, rows.getModel().getSize());
            assertSame(first, fieldValue(form, "currentDocView", DocView.class));
            long initialRequest = requests.get();
            rows.getSelectionModel().setValueIsAdjusting(true);
            rows.setSelectedIndex(1);
            assertEquals(initialRequest, requests.get());
            rows.getSelectionModel().setValueIsAdjusting(false);
            assertEquals(initialRequest + 1, requests.get());
            assertSame(second, fieldValue(form, "currentDocView", DocView.class));
            rows.clearSelection();
            assertEquals("Keep the active document highlighted", 1, rows.getSelectedIndex());
            assertSame(second, fieldValue(form, "currentDocView", DocView.class));
            assertEquals(initialRequest + 1, requests.get());

            JPanel source = fieldValue(form, "previewContentPanel", JPanel.class);
            Editor editor = fieldValue(form, "markdownEditor", Editor.class);
            assertSame(editor.getComponent(), source.getComponent(0));
        });
    }

    public void testEmptyDocumentListReplacesLoadingState() throws Exception {
        PreviewForm form = createForm();
        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            fieldValue(form, "loadRequest", AtomicLong.class).set(1L);
            invoke(form, "applyDocViewList", new Class<?>[]{List.class, Map.class, List.class, long.class},
                    List.of(), Map.of(), List.of(), 1L);
        });

        assertEquals(DocViewBundle.message("ui.preview.empty"), documentText(form));
        assertNull("An empty result must not be treated as generated Markdown",
                fieldValue(form, "currentMarkdownText", String.class));
    }

    public void testQueuedListTaskFailureCancellationAndEmptyResultReachVisibleTerminalState() throws Exception {
        assertQueuedListTerminal(() -> { throw new IllegalStateException("fixture list failure"); },
                DocViewBundle.message("ui.preview.load.failed"));
        assertQueuedListTerminal(() -> { throw new ProcessCanceledException(); },
                DocViewBundle.message("ui.preview.load.cancelled"));
        assertQueuedListTerminal(List::of, DocViewBundle.message("ui.preview.empty"));
    }

    public void testSelectedDocumentLabelDoesNotReadPsiOnDispatchThread() throws Exception {
        Disposable serviceOwner = Disposer.newDisposable();
        CountDownLatch serviceCalled = new CountDownLatch(1);
        AtomicBoolean psiReadOnDispatchThread = new AtomicBoolean();
        PreviewForm form = createListForm();
        DocView sourceDoc = buildMethodDoc(listFixtureClass, "request");
        DocView observedDoc = observingPsiAccess(sourceDoc, psiReadOnDispatchThread);
        String expectedQualifiedName = ApplicationManager.getApplication()
                .runReadAction((Computable<String>) listFixtureClass::getQualifiedName);

        try {
            replaceListService(serviceOwner, () -> {
                serviceCalled.countDown();
                return List.of(observedDoc);
            });
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                invoke(form, "buildDoc", new Class<?>[0]); // Exercise the real load callback and Swing selection listener.
            });

            assertTrue("The real list task must reach its service boundary", serviceCalled.await(5, TimeUnit.SECONDS));
            long deadline = System.nanoTime() + 5_000_000_000L;
            AtomicReference<DocView> currentDoc = new AtomicReference<>();
            AtomicReference<String> displayedClassName = new AtomicReference<>();
            while (System.nanoTime() < deadline) {
                EdtTestUtil.runInEdtAndWait(() -> {
                    currentDoc.set(fieldValue(form, "currentDocView", DocView.class));
                    displayedClassName.set(fieldValue(form, "docNameLabel", javax.swing.JLabel.class).getText());
                });
                if (currentDoc.get() == observedDoc) {
                    break;
                }
                Thread.sleep(20);
            }

            assertSame("The list selection must become the current preview document", observedDoc, currentDoc.get());
            assertEquals("The preview must keep displaying the target class qualified name",
                    expectedQualifiedName, displayedClassName.get());
            EdtTestUtil.runInEdtAndWait(() -> {
                Object export = invoke(form, "captureAllExport", new Class<?>[0]);
                assertNotNull(export);
            });
            assertFalse("Selection and export must use class-name metadata captured during the background PSI read",
                    psiReadOnDispatchThread.get());
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> invoke(form, "dispose", new Class<?>[0]));
            Disposer.dispose(serviceOwner);
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
        }
    }

    public void testHtmlStatusUsesMarkdownRendererOutputWithRootSourceRange() throws Exception {
        String status = "HTML preview status fixture";
        String expectedHtml = renderMarkdownHtml(fixtureClass.getContainingFile().getVirtualFile(), status);
        assertFirstBodyChildHasSourceRange(expectedHtml);

        List<String> htmlUpdates = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean htmlUpdatedOnEdt = new AtomicBoolean();
        CountDownLatch htmlUpdated = new CountDownLatch(1);
        MarkdownHtmlPanel panel = capturingHtmlPanel(htmlUpdates, htmlUpdatedOnEdt, htmlUpdated);
        PreviewForm form = createForm();

        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                setField(form, "markdownHtmlPanel", panel);
                invoke(form, "showPreviewStatus", new Class<?>[]{String.class}, status);
            });

            awaitHtmlUpdate(htmlUpdated, "The current HTML status should reach the preview panel");
            assertEquals("Status HTML must come from the bundled Markdown renderer", expectedHtml, htmlUpdates.get(0));
            assertTrue("The status should still update the source editor immediately", status.equals(documentText(form)));
            assertNull("A visible status must not become exportable Markdown",
                    fieldValue(form, "currentMarkdownText", String.class));
            assertTrue("The Markdown panel should be updated on EDT", htmlUpdatedOnEdt.get());
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> invoke(form, "dispose", new Class<?>[0]));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
        }
    }

    public void testHtmlStatusDoesNotReplaceNewerStatus() throws Exception {
        String staleStatus = "Stale HTML status fixture";
        String currentStatus = "Current HTML status fixture";
        String expectedHtml = renderMarkdownHtml(fixtureClass.getContainingFile().getVirtualFile(), currentStatus);
        List<String> htmlUpdates = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean htmlUpdatedOnEdt = new AtomicBoolean();
        CountDownLatch htmlUpdated = new CountDownLatch(1);
        MarkdownHtmlPanel panel = capturingHtmlPanel(htmlUpdates, htmlUpdatedOnEdt, htmlUpdated);
        PreviewForm form = createForm();

        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                setField(form, "markdownHtmlPanel", panel);
                invoke(form, "showPreviewStatus", new Class<?>[]{String.class}, staleStatus);
                invoke(form, "showPreviewStatus", new Class<?>[]{String.class}, currentStatus);
            });

            awaitHtmlUpdate(htmlUpdated, "The latest status should reach the preview panel");
            awaitPreviewStatusCallbacks();
            assertEquals("Only the current status may be applied", List.of(expectedHtml), htmlUpdates);
            assertEquals(currentStatus, documentText(form));
            assertNull(fieldValue(form, "currentMarkdownText", String.class));
            assertTrue(htmlUpdatedOnEdt.get());
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> invoke(form, "dispose", new Class<?>[0]));
            awaitPreviewStatusCallbacks();
        }
    }

    public void testHtmlStatusCannotReplaceNewerRenderedBody() throws Exception {
        DocView bodyDoc = new DocView("RenderedAfterStatus");
        bodyDoc.setPsiClass(fixtureClass);
        String markdown = "Rendered document after pending status";
        String expectedHtml = renderMarkdownHtml(fixtureClass.getContainingFile().getVirtualFile(), markdown);
        List<String> htmlUpdates = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean htmlUpdatedOnEdt = new AtomicBoolean();
        CountDownLatch htmlUpdated = new CountDownLatch(1);
        MarkdownHtmlPanel panel = capturingHtmlPanel(htmlUpdates, htmlUpdatedOnEdt, htmlUpdated);
        PreviewForm form = createForm();

        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                setField(form, "markdownHtmlPanel", panel);
                setField(form, "currentDocView", bodyDoc);
                fieldValue(form, "renderRequest", AtomicLong.class).set(1L);
                invoke(form, "showPreviewStatus", new Class<?>[]{String.class}, "Pending status fixture");
                invoke(form, "applyMarkdown",
                        new Class<?>[]{DocView.class, String.class, String.class, long.class},
                        bodyDoc, markdown, expectedHtml, 1L);
            });

            awaitHtmlUpdate(htmlUpdated, "The rendered body should reach the preview panel");
            awaitPreviewStatusCallbacks();
            assertEquals("A pending status must not replace the newer rendered body", List.of(expectedHtml), htmlUpdates);
            assertEquals(markdown, documentText(form));
            assertEquals(markdown, fieldValue(form, "currentMarkdownText", String.class));
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> invoke(form, "dispose", new Class<?>[0]));
            awaitPreviewStatusCallbacks();
        }
    }

    public void testOpeningHtmlDuringSourceRenderShowsItsCompletedBody() throws Exception {
        DocView rendered = new DocView("RenderedWhileOpeningHtml");
        rendered.setPsiClass(fixtureClass);
        String markdown = "# Completed source render";
        List<String> htmlUpdates = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean htmlUpdatedOnEdt = new AtomicBoolean();
        CountDownLatch htmlUpdated = new CountDownLatch(1);
        PreviewForm form = createForm();
        MarkdownHtmlPanel panel = capturingHtmlPanel(htmlUpdates, htmlUpdatedOnEdt, htmlUpdated);

        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                setField(form, "currentDocView", rendered);
                fieldValue(form, "renderRequest", AtomicLong.class).set(1L);
                setField(form, "markdownHtmlPanel", panel);
                invoke(form, "showPreviewStatus", new Class<?>[]{String.class}, "Pending status");
                invoke(form, "applyMarkdown",
                        new Class<?>[]{DocView.class, String.class, String.class, long.class},
                        rendered, markdown, null, 1L);
            });

            awaitHtmlUpdate(htmlUpdated, "A source-only render must reach the newly opened HTML panel");
            awaitPreviewStatusCallbacks();
            assertEquals(1, htmlUpdates.size());
            assertTrue(htmlUpdates.getFirst().contains("Completed source render"));
            assertTrue(htmlUpdatedOnEdt.get());
            assertEquals(markdown, fieldValue(form, "currentMarkdownText", String.class));
        } finally {
            EdtTestUtil.runInEdtAndWait(form::dispose);
            awaitPreviewStatusCallbacks();
        }
    }

    public void testDisposedPreviewRejectsLateHtmlStatus() throws Exception {
        List<String> htmlUpdates = Collections.synchronizedList(new ArrayList<>());
        AtomicBoolean htmlUpdatedOnEdt = new AtomicBoolean();
        CountDownLatch htmlUpdated = new CountDownLatch(1);
        MarkdownHtmlPanel panel = capturingHtmlPanel(htmlUpdates, htmlUpdatedOnEdt, htmlUpdated);
        PreviewForm form = createForm();

        EdtTestUtil.runInEdtAndWait(() -> {
            initializeUi(form);
            setField(form, "markdownHtmlPanel", panel);
            invoke(form, "showPreviewStatus", new Class<?>[]{String.class}, "Status before dispose");
            invoke(form, "dispose", new Class<?>[0]);
        });
        awaitPreviewStatusCallbacks();

        assertTrue("A disposed preview must not apply a late status", htmlUpdates.isEmpty());
        assertNull(fieldValue(form, "currentMarkdownText", String.class));
    }

    public void testCancelledNonBlockingPromiseIsNotLoggedAsStatusFailure() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch workerFinished = new CountDownLatch(1);
        CountDownLatch cancellationReported = new CountDownLatch(1);
        AtomicBoolean release = new AtomicBoolean();
        AtomicReference<Throwable> cancellationFailure = new AtomicReference<>();
        CancellablePromise<String> promise = ReadAction.nonBlocking((java.util.concurrent.Callable<String>) () -> {
            try {
                started.countDown();
                while (!release.get()) {
                    ProgressManager.checkCanceled();
                    LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                }
                ProgressManager.checkCanceled();
                return "unexpected status result";
            } finally {
                workerFinished.countDown();
            }
        }).expireWith(project).submit(AppExecutorUtil.getAppExecutorService());
        promise.onError(failure -> {
            cancellationFailure.set(failure);
            cancellationReported.countDown();
        });

        try {
            assertTrue("The real non-blocking read task should start", started.await(5, TimeUnit.SECONDS));
            promise.cancel();
            assertTrue("CancellablePromise must expose its canceled state", promise.isCancelled());
            assertTrue("Cancellation should reach the real promise error callback",
                    cancellationReported.await(5, TimeUnit.SECONDS));
            assertNotNull(cancellationFailure.get());
            assertFalse("The platform cancellation sentinel need not be ProcessCanceledException",
                    cancellationFailure.get() instanceof ProcessCanceledException);
            assertFalse("A canceled promise must not be logged as a renderer failure",
                    PreviewForm.shouldLogPreviewHtmlFailure(promise, cancellationFailure.get()));
        } finally {
            release.set(true);
            promise.cancel();
            assertTrue("The canceled read task should release its worker", workerFinished.await(5, TimeUnit.SECONDS));
        }

        CountDownLatch renderFailureReported = new CountDownLatch(1);
        AtomicReference<Throwable> renderFailure = new AtomicReference<>();
        CancellablePromise<String> failedPromise = ReadAction.nonBlocking((java.util.concurrent.Callable<String>) () -> {
            throw new IllegalStateException("fixture renderer failure");
        }).expireWith(project).submit(AppExecutorUtil.getAppExecutorService());
        failedPromise.onError(failure -> {
            renderFailure.set(failure);
            renderFailureReported.countDown();
        });
        assertTrue("A genuine renderer failure should reach the promise error callback",
                renderFailureReported.await(5, TimeUnit.SECONDS));
        assertFalse(failedPromise.isCancelled());
        assertTrue("A non-canceled renderer failure must remain loggable",
                PreviewForm.shouldLogPreviewHtmlFailure(failedPromise, renderFailure.get()));
    }

    private void awaitPreviewStatusCallbacks() {
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
    }

    private static void awaitHtmlUpdate(CountDownLatch updated, String failureMessage) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (updated.getCount() != 0 && System.nanoTime() < deadline) {
            if (ApplicationManager.getApplication().isDispatchThread()) {
                PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            } else {
                EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
            }
            if (updated.getCount() != 0) {
                Thread.sleep(10);
            }
        }
        assertEquals(failureMessage, 0, updated.getCount());
    }

    private void assertQueuedListTerminal(Supplier<List<DocView>> result, String terminal) throws Exception {
        Disposable serviceOwner = Disposer.newDisposable();
        CountDownLatch called = new CountDownLatch(1);
        try {
            replaceListService(serviceOwner, () -> {
                called.countDown();
                return result.get();
            });
            PreviewForm form = createListForm();
            EdtTestUtil.runInEdtAndWait(() -> {
                initializeUi(form);
                invoke(form, "buildDoc", new Class<?>[0]); // Queue the real production Backgroundable task.
            });
            assertTrue("The list task must execute the real service boundary", called.await(5, TimeUnit.SECONDS));
            awaitMarkdown(form, terminal);
            assertEquals(!DocViewBundle.message("ui.preview.empty").equals(terminal),
                    fieldValue(form, "retryButton", JButton.class).isVisible());
            assertNull(fieldValue(form, "currentMarkdownText", String.class));
            assertNull(invoke(form, "captureSingleExport", new Class<?>[0]));
        } finally {
            Disposer.dispose(serviceOwner);
        }
    }

    public void testQueuedListTaskCompletingAfterCloseCannotMutateReleasedPreview() throws Exception {
        for (boolean fail : new boolean[]{false, true}) {
            Disposable serviceOwner = Disposer.newDisposable();
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            CountDownLatch returned = new CountDownLatch(1);
            CountDownLatch disposedOnEdt = new CountDownLatch(1);
            AtomicBoolean formDisposed = new AtomicBoolean();
            AtomicBoolean returnedAfterDispose = new AtomicBoolean();
            AtomicBoolean serviceTimedOut = new AtomicBoolean();
            AtomicBoolean observerTimedOut = new AtomicBoolean();
            AtomicReference<Throwable> uiFailure = new AtomicReference<>();
            AtomicReference<Throwable> observerFailure = new AtomicReference<>();
            Future<?> observer = null;
            try {
                replaceListService(serviceOwner, () -> {
                    started.countDown();
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) {
                            serviceTimedOut.set(true);
                            throw new AssertionError("The test did not release the queued list task");
                        }
                        if (fail) throw new IllegalStateException("late list failure");
                        return List.of();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(exception);
                    } finally {
                        returnedAfterDispose.set(formDisposed.get());
                        returned.countDown();
                    }
                });
                Set<Editor> before = editorsForProject();
                PreviewForm form = createListForm();
                EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));
                Document document = fieldValue(form, "markdownDocument", Document.class);
                String loading = DocViewBundle.message("ui.preview.loading");
                observer = ApplicationManager.getApplication().executeOnPooledThread(() -> {
                    try {
                        if (!started.await(5, TimeUnit.SECONDS)) {
                            observerTimedOut.set(true);
                            release.countDown();
                            return;
                        }
                        ApplicationManager.getApplication().invokeLater(() -> {
                            try {
                                form.dispose();
                                formDisposed.set(true);
                            } catch (Throwable throwable) {
                                uiFailure.set(throwable);
                            } finally {
                                release.countDown();
                                disposedOnEdt.countDown();
                            }
                        }, ModalityState.any());
                    } catch (Throwable throwable) {
                        observerFailure.set(throwable);
                        release.countDown();
                    }
                });

                // This call enters Task.Backgroundable's modal event loop in the light fixture.
                // The pooled observer can wait for the service to start and post disposal while
                // that nested loop is pumping events; waiting for started here would deadlock EDT.
                EdtTestUtil.runInEdtAndWait(() -> invoke(form, "buildDoc", new Class<?>[0]));

                assertTrue("The test must dispose the preview inside the progress modal event loop",
                        disposedOnEdt.await(5, TimeUnit.SECONDS));
                assertTrue("The service must return after the test releases its latch",
                        returned.await(5, TimeUnit.SECONDS));
                assertNull("The controlled EDT disposal must not fail", uiFailure.get());
                observer.get(5, TimeUnit.SECONDS);
                assertNull("The pooled observer must not fail", observerFailure.get());
                assertFalse("The observer must see the service start before its bounded wait expires",
                        observerTimedOut.get());
                assertFalse("The service must return because the test released it, not from its timeout",
                        serviceTimedOut.get());
                assertTrue("The service result must arrive after the preview has been disposed",
                        returnedAfterDispose.get());

                PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
                EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
                AtomicReference<String> releasedDocumentText = new AtomicReference<>();
                AtomicReference<String> currentMarkdownText = new AtomicReference<>();
                AtomicReference<Object> exportSnapshot = new AtomicReference<>();
                EdtTestUtil.runInEdtAndWait(() -> {
                    releasedDocumentText.set(document.getText());
                    currentMarkdownText.set(fieldValue(form, "currentMarkdownText", String.class));
                    exportSnapshot.set(invoke(form, "captureSingleExport", new Class<?>[0]));
                    assertEquals("Dispose must release the preview editors before the late result arrives",
                            before, editorsForProject());
                });
                assertEquals("Late success/error/cancel must not update the released document",
                        loading, releasedDocumentText.get());
                assertNull(currentMarkdownText.get());
                assertNull(exportSnapshot.get());
            } finally {
                release.countDown();
                if (observer != null) observer.cancel(true);
                Disposer.dispose(serviceOwner);
            }
        }
    }

    private PreviewForm createListForm() throws Exception {
        if (listFixtureClass == null) {
            listFixtureClass = myFixture.addClass("""
                    package preview;
                    @org.apache.dubbo.config.annotation.DubboService
                    public interface ListTaskFixture { void request(); }
                    """);
        }
        return createForm(listFixtureClass);
    }

    private void replaceListService(Disposable owner, Supplier<List<DocView>> result) {
        ServiceContainerUtil.replaceService(ApplicationManager.getApplication(), DubboDocViewServiceImpl.class,
                new DubboDocViewServiceImpl() {
                    @Override
                    public List<DocView> buildDoc(PsiClass ownerClass, PsiMethod method) {
                        assertFalse("List generation must run off EDT", ApplicationManager.getApplication().isDispatchThread());
                        assertTrue("The service must be called under a read action", ApplicationManager.getApplication().isReadAccessAllowed());
                        return result.get();
                    }
                }, owner);
    }

    public void testCurrentCancellationReplacesProgressAndStaleCallbacksCannotReplaceNewState() throws Exception {
        PreviewForm form = createForm();
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));
        DocView selected = new DocView("CurrentDoc");
        selected.setPsiClass(fixtureClass);

        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", selected);
            fieldValue(form, "renderRequest", AtomicLong.class).set(2L);
            setDocumentText(form, DocViewBundle.message("ui.preview.rendering"));
            invoke(form, "handleRenderCancellation", new Class<?>[]{long.class}, 2L);
        });

        String cancellation = documentText(form);
        assertFalse("Cancellation must replace the visible rendering state",
                DocViewBundle.message("ui.preview.rendering").equals(cancellation));
        assertNull("Cancellation must not expose Markdown", fieldValue(form, "currentMarkdownText", String.class));

        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentMarkdownText", "# Latest document\n");
            setDocumentText(form, "# Latest document\n");
            fieldValue(form, "renderRequest", AtomicLong.class).set(4L);
            invoke(form, "handleRenderFailure", new Class<?>[]{long.class, Throwable.class},
                    3L, new IllegalStateException("stale failure"));
        });

        assertEquals("A late error from an older request must not overwrite the selected document",
                "# Latest document\n", documentText(form));
        assertEquals("# Latest document\n", fieldValue(form, "currentMarkdownText", String.class));

        EdtTestUtil.runInEdtAndWait(() ->
                invoke(form, "handleRenderCancellation", new Class<?>[]{long.class}, 3L));
        assertEquals("A late cancellation from an older request must not clear the selected document",
                "# Latest document\n", documentText(form));
        assertEquals("# Latest document\n", fieldValue(form, "currentMarkdownText", String.class));
        assertSame("A stale cancellation must retain the current document identity", selected,
                fieldValue(form, "currentDocView", DocView.class));
    }

    public void testStaleSuccessfulRenderAndClosedFailureCannotChangePreview() throws Exception {
        PreviewForm form = createForm();
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));
        DocView older = new DocView("OlderDoc");
        older.setPsiClass(fixtureClass);
        DocView latest = new DocView("LatestDoc");
        latest.setPsiClass(fixtureClass);

        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", latest);
            fieldValue(form, "renderRequest", AtomicLong.class).set(4L);
            setField(form, "currentMarkdownText", "# Latest document\n");
            setDocumentText(form, "# Latest document\n");
            invoke(form, "applyMarkdown", new Class<?>[]{DocView.class, String.class, String.class, long.class},
                    older, "# Stale document\n", "<p>Stale document</p>", 3L);
        });
        assertEquals("# Latest document\n", documentText(form));

        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", latest);
            fieldValue(form, "renderRequest", AtomicLong.class).set(5L);
            invoke(form, "dispose", new Class<?>[0]);
            invoke(form, "handleRenderFailure", new Class<?>[]{long.class, Throwable.class},
                    5L, new IllegalStateException("late failure"));
        });
        assertEquals("# Latest document\n", documentText(form));
    }

    public void testExportSnapshotsPreserveExactDataWhenPreviewFieldsChange() throws Exception {
        PreviewForm form = createForm();
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));

        DocView current = new DocView("业务文档-A");
        current.setPsiClass(fixtureClass);
        DocView another = new DocView("业务文档-B");
        another.setPsiClass(fixtureClass);
        List<DocView> sourceList = new ArrayList<>(List.of(current, another));
        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", current);
            setField(form, "currentMarkdownText", "# 业务文档-A\n正文\n");
            setField(form, "docViewList", sourceList);
            setField(form, "docViewClassNames", Map.of(current, fixtureClass.getName()));
        });

        Object singleExport = invoke(form, "captureSingleExport", new Class<?>[0]);
        Object allExport = invoke(form, "captureAllExport", new Class<?>[0]);

        sourceList.clear();
        EdtTestUtil.runInEdtAndWait(() -> {
            setField(form, "currentDocView", null);
            setField(form, "currentMarkdownText", null);
            setField(form, "docViewList", null);
        });

        assertEquals("业务文档-A", recordComponent(singleExport, "fileName"));
        assertEquals("# 业务文档-A\n正文\n", recordComponent(singleExport, "markdownText"));
        assertEquals(fixtureClass.getName(), recordComponent(allExport, "className"));
        assertEquals(List.of(current, another), recordComponent(allExport, "docViews"));
    }

    public void testSpringRenderOnBackgroundAndApplyOnDispatchThread() throws Exception {
        PsiClass springClass = myFixture.addClass("""
                package preview;

                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RestController;

                @RestController
                public class PreviewSpringController {
                    @GetMapping("/spring-preview")
                    public void springEndpoint() {
                    }
                }
                """);
        DocView springDoc = buildMethodDoc(springClass, "springEndpoint");
        assertEquals(FrameworkEnum.SPRING, springDoc.getType());
        String springExpected = markdownText(springDoc);
        assertTrue("The generated Spring contract should retain the real method name", springExpected.contains("springEndpoint"));
        assertTrue("The generated Spring contract should retain the mapped path", springExpected.contains("/spring-preview"));

        PreviewForm form = createForm(springClass);
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));
        AtomicReference<Thread> dispatchThread = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> dispatchThread.set(Thread.currentThread()));
        renderAndAssert(form, springDoc, springExpected, dispatchThread.get());
    }

    public void testDubboRenderOnBackgroundAndApplyOnDispatchThread() throws Exception {
        PsiClass dubboClass = myFixture.addClass("""
                package preview;

                @org.apache.dubbo.config.annotation.DubboService
                public interface PreviewDubboService {
                    void dubboEndpoint();
                }
                """);
        DocView dubboDoc = buildMethodDoc(dubboClass, "dubboEndpoint");
        assertEquals(FrameworkEnum.DUBBO, dubboDoc.getType());
        String dubboExpected = markdownText(dubboDoc);
        assertTrue("The generated Dubbo contract should retain the real method name", dubboExpected.contains("dubboEndpoint"));
        assertTrue("The generated Dubbo contract should retain the service path", dubboExpected.contains("PreviewDubboService#dubboEndpoint"));

        PreviewForm form = createForm(dubboClass);
        EdtTestUtil.runInEdtAndWait(() -> initializeUi(form));
        AtomicReference<Thread> dispatchThread = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> dispatchThread.set(Thread.currentThread()));
        renderAndAssert(form, dubboDoc, dubboExpected, dispatchThread.get());
    }

    private Set<Editor> editorsForProject() {
        Set<Editor> editors = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Editor editor : editorFactory.getAllEditors()) {
            if (project.equals(editor.getProject())) {
                editors.add(editor);
            }
        }
        return editors;
    }

    private PreviewForm createForm() throws Exception {
        return createForm(fixtureClass);
    }

    private PreviewForm createForm(PsiClass ownerClass) throws Exception {
        AtomicReference<PreviewForm> formReference = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> formReference.set(new PreviewForm(ownerClass, null)));
        PreviewForm form = formReference.get();
        forms.add(form);
        return form;
    }

    private DocView buildMethodDoc(PsiClass targetClass, String methodName) {
        return ApplicationManager.getApplication().runReadAction((Computable<DocView>) () -> {
            PsiMethod[] methods = targetClass.findMethodsByName(methodName, false);
            if (methods.length != 1) {
                throw new AssertionError("Expected one fixture method named " + methodName);
            }
            return DocViewService.getInstance(project, targetClass).buildClassMethodDoc(targetClass, methods[0]);
        });
    }

    private String markdownText(DocView docView) {
        return ApplicationManager.getApplication().runReadAction(
                (Computable<String>) () -> DocViewData.markdownText(project, docView));
    }

    private String renderMarkdownHtml(com.intellij.openapi.vfs.VirtualFile file, String text) {
        return ApplicationManager.getApplication().runReadAction((Computable<String>) () ->
                MarkdownUtil.INSTANCE.generateMarkdownHtml(file, text, project));
    }

    private static void assertFirstBodyChildHasSourceRange(String html) {
        Matcher firstBodyChild = Pattern.compile("(?is)<body\\b[^>]*>\\s*<[^>]+>").matcher(html);
        assertTrue("The platform renderer should emit a body with a root element", firstBodyChild.find());
        Matcher sourceRange = Pattern.compile("(?is)(?:^|\\s)[-\\w:]+\\s*=\\s*[\\\"'][0-9]+\\.\\.[0-9]+[\\\"']")
                .matcher(firstBodyChild.group());
        assertTrue("The platform-generated root must carry its source-position range", sourceRange.find());
    }

    private static MarkdownHtmlPanel capturingHtmlPanel(List<String> htmlUpdates,
                                                          AtomicBoolean htmlUpdatedOnEdt,
                                                          CountDownLatch htmlUpdated) {
        return (MarkdownHtmlPanel) Proxy.newProxyInstance(
                MarkdownHtmlPanel.class.getClassLoader(),
                new Class<?>[]{MarkdownHtmlPanel.class},
                (proxy, method, arguments) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == arguments[0];
                            case "toString" -> "CapturingMarkdownHtmlPanel";
                            default -> null;
                        };
                    }
                    if ("setHtml".equals(method.getName())) {
                        htmlUpdates.add((String) arguments[0]);
                        htmlUpdatedOnEdt.set(ApplicationManager.getApplication().isDispatchThread());
                        htmlUpdated.countDown();
                    }
                    if ("getComponent".equals(method.getName())) {
                        return new javax.swing.JPanel();
                    }
                    if (method.getReturnType() == boolean.class) {
                        return false;
                    }
                    if (method.getReturnType() == int.class) {
                        return 0;
                    }
                    if (method.getReturnType() == long.class) {
                        return 0L;
                    }
                    return null;
                });
    }

    private void renderAndAssert(PreviewForm form, DocView sourceDoc, String expectedMarkdown, Thread dispatchThread)
            throws Exception {
        AtomicReference<Thread> generationThread = new AtomicReference<>();
        AtomicReference<Thread> applyThread = new AtomicReference<>();
        DocView observedDoc = observingTypeThread(sourceDoc, generationThread);
        Document document = fieldValue(form, "markdownDocument", Document.class);
        DocumentListener listener = new DocumentListener() {
            @Override
            public void beforeDocumentChange(DocumentEvent event) {
            }

            @Override
            public void documentChanged(DocumentEvent event) {
                if (expectedMarkdown.equals(event.getDocument().getText())) {
                    applyThread.set(Thread.currentThread());
                }
            }
        };
        EdtTestUtil.runInEdtAndWait(() -> document.addDocumentListener(listener));
        try {
            EdtTestUtil.runInEdtAndWait(() -> {
                setField(form, "currentDocView", observedDoc);
                invoke(form, "renderMarkdown", new Class<?>[]{DocView.class}, observedDoc);
            });
            awaitMarkdown(form, expectedMarkdown);
            assertEquals(expectedMarkdown, documentText(form));
            AtomicReference<String> generatedMarkdown = new AtomicReference<>();
            EdtTestUtil.runInEdtAndWait(() -> generatedMarkdown.set(fieldValue(form, "currentMarkdownText", String.class)));
            assertEquals("Preview Markdown must match the existing DocView contract output", expectedMarkdown, generatedMarkdown.get());
            assertNotNull("The real DocView template must be evaluated by the background render request", generationThread.get());
            assertNotSame("The DocView template must not be evaluated on the dispatch thread",
                    dispatchThread, generationThread.get());
            assertSame("The generated Markdown must be applied on the dispatch thread", dispatchThread, applyThread.get());
        } finally {
            EdtTestUtil.runInEdtAndWait(() -> document.removeDocumentListener(listener));
        }
    }

    private static DocView observingTypeThread(DocView source, AtomicReference<Thread> observedThread) {
        ThreadObservingDocView observed = new ThreadObservingDocView(observedThread);
        observed.setPsiClass(source.getPsiClass());
        observed.setPsiMethod(source.getPsiMethod());
        observed.setDocTitle(source.getDocTitle());
        observed.setClassTags(source.getClassTags());
        observed.setTags(source.getTags());
        observed.setName(source.getName());
        observed.setDesc(source.getDesc());
        observed.setDomain(source.getDomain());
        observed.setPath(source.getPath());
        observed.setMethod(source.getMethod());
        observed.setChangeLog(source.getChangeLog());
        observed.setHeaderList(source.getHeaderList());
        observed.setReqBody(source.getReqBody());
        observed.setRespBody(source.getRespBody());
        observed.setReqParamList(source.getReqParamList());
        observed.setReqBodyExample(source.getReqBodyExample());
        observed.setReqFormExample(source.getReqFormExample());
        observed.setContentType(source.getContentType());
        observed.setRespExample(source.getRespExample());
        observed.setRemark(source.getRemark());
        observed.setType(source.getType());
        return observed;
    }

    private static DocView observingPsiAccess(DocView source, AtomicBoolean psiReadOnDispatchThread) {
        PsiAccessObservingDocView observed = new PsiAccessObservingDocView(psiReadOnDispatchThread);
        observed.setPsiClass(source.getPsiClass());
        observed.setPsiMethod(source.getPsiMethod());
        observed.setDocTitle(source.getDocTitle());
        observed.setClassTags(source.getClassTags());
        observed.setTags(source.getTags());
        observed.setName(source.getName());
        observed.setDesc(source.getDesc());
        observed.setSince(source.getSince());
        observed.setVersion(source.getVersion());
        observed.setDomain(source.getDomain());
        observed.setPath(source.getPath());
        observed.setMethod(source.getMethod());
        observed.setChangeLog(source.getChangeLog());
        observed.setHeaderList(source.getHeaderList());
        observed.setReqBody(source.getReqBody());
        observed.setRespBody(source.getRespBody());
        observed.setReqParamList(source.getReqParamList());
        observed.setReqBodyExample(source.getReqBodyExample());
        observed.setReqFormExample(source.getReqFormExample());
        observed.setContentType(source.getContentType());
        observed.setRespExample(source.getRespExample());
        observed.setRemark(source.getRemark());
        observed.setType(source.getType());
        return observed;
    }

    private void awaitMarkdown(PreviewForm form, String expectedMarkdown) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        String actual = documentText(form);
        while (!expectedMarkdown.equals(actual) && System.nanoTime() < deadline) {
            Thread.sleep(20);
            actual = documentText(form);
        }
        assertEquals("The asynchronous preview should finish with the generated Markdown", expectedMarkdown, actual);
    }

    private static final class ThreadObservingDocView extends DocView {
        private final AtomicReference<Thread> observedThread;

        private ThreadObservingDocView(AtomicReference<Thread> observedThread) {
            this.observedThread = observedThread;
        }

        @Override
        public FrameworkEnum getType() {
            observedThread.set(Thread.currentThread());
            return super.getType();
        }
    }

    private static final class PsiAccessObservingDocView extends DocView {
        private final AtomicBoolean psiReadOnDispatchThread;

        private PsiAccessObservingDocView(AtomicBoolean psiReadOnDispatchThread) {
            this.psiReadOnDispatchThread = psiReadOnDispatchThread;
        }

        @Override
        public PsiClass getPsiClass() {
            if (ApplicationManager.getApplication().isDispatchThread()) {
                psiReadOnDispatchThread.set(true);
            }
            return super.getPsiClass();
        }
    }

    private boolean isEditorAlive(Editor expectedEditor) {
        for (Editor editor : editorFactory.getAllEditors()) {
            if (editor == expectedEditor) {
                return !editor.isDisposed();
            }
        }
        return false;
    }

    private void releaseCreatedEditors() {
        for (Editor editor : editorFactory.getAllEditors()) {
            if (project.equals(editor.getProject()) && !editorsBefore.contains(editor) && !editor.isDisposed()) {
                editorFactory.releaseEditor(editor);
            }
        }
    }

    private static String documentText(PreviewForm form) throws Exception {
        AtomicReference<String> text = new AtomicReference<>();
        EdtTestUtil.runInEdtAndWait(() -> text.set(fieldValue(form, "markdownDocument", Document.class).getText()));
        return text.get();
    }

    private static Object invoke(Object target, String name, Class<?>[] parameterTypes, Object... arguments) {
        try {
            Method method = PreviewForm.class.getDeclaredMethod(name, parameterTypes);
            method.setAccessible(true);
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not invoke preview behavior " + name, exception);
        }
    }

    private static void setField(Object target, String name, Object value) {
        try {
            Field field = PreviewForm.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not set preview test state " + name, exception);
        }
    }

    private void setDocumentText(PreviewForm form, String text) {
        Document document = fieldValue(form, "markdownDocument", Document.class);
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(
                project, () -> document.setText(text));
    }

    private static void initializeUi(PreviewForm form) {
        invoke(form, "initializeUi", new Class<?>[0]);
    }

    private static <T> T fieldValue(Object target, String name, Class<T> type) {
        try {
            Field field = PreviewForm.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(target));
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not read preview state " + name, exception);
        }
    }

    private static Object recordComponent(Object record, String name) {
        try {
            Method accessor = record.getClass().getDeclaredMethod(name);
            accessor.setAccessible(true);
            return accessor.invoke(record);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not read export snapshot component " + name, exception);
        }
    }
}
