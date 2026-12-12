package com.liuzhihang.doc.view.action.toolbar.window.catalog;

import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiClass;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.DumbModeTestUtils;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.treeStructure.SimpleNode;
import com.intellij.ui.treeStructure.SimpleTree;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.data.DocViewDataKeys;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.DocViewUploadService;
import com.liuzhihang.doc.view.service.UploadResult;
import com.liuzhihang.doc.view.service.UploadTarget;
import com.liuzhihang.doc.view.ui.window.DocViewNode;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class CatalogUploadActionTest extends LightJavaCodeInsightFixtureTestCase {

    private String previousIgnoreHeadless;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        previousIgnoreHeadless = System.getProperty("intellij.progress.task.ignoreHeadless");
        System.setProperty("intellij.progress.task.ignoreHeadless", "true");
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        } finally {
            if (previousIgnoreHeadless == null) {
                System.clearProperty("intellij.progress.task.ignoreHeadless");
            } else {
                System.setProperty("intellij.progress.task.ignoreHeadless", previousIgnoreHeadless);
            }
            super.tearDown();
        }
    }

    public void testPlatformActionsAreEnabledWithCatalogTreeAndWithoutEditorContext() {
        SimpleTree tree = new SelectionAccessFailingTree();

        for (AnAction action : platformActions()) {
            AnActionEvent event = event(action, getProject(), tree);
            assertNull("Tool-window upload context must not require an editor", event.getData(CommonDataKeys.EDITOR));
            assertNull("Tool-window upload context must not require a PSI file", event.getData(CommonDataKeys.PSI_FILE));

            action.update(event);

            assertSame("Catalog upload updates must remain on BGT", ActionUpdateThread.BGT,
                    action.getActionUpdateThread());
            assertTrue(action.getClass().getSimpleName() + " should be enabled in the catalog context",
                    event.getPresentation().isEnabled());
            assertTrue(action.getClass().getSimpleName() + " should be visible in the catalog context",
                    event.getPresentation().isVisible());
        }
    }

    public void testPlatformActionsAreUnavailableWithoutProjectOrCatalogTree() {
        SimpleTree tree = new SelectionAccessFailingTree();

        for (AnAction action : platformActions()) {
            assertUnavailable(action, event(action, null, tree));
            assertUnavailable(action, event(action, getProject(), null));
        }
    }

    public void testPlatformActionsAreUnavailableDuringDumbMode() {
        SimpleTree tree = new SelectionAccessFailingTree();
        List<AnAction> actions = platformActions();

        DumbModeTestUtils.runInDumbModeSynchronously(getProject(), () -> {
            assertTrue("The fixture must actually be in Dumb Mode", DumbService.isDumb(getProject()));
            for (AnAction action : actions) {
                assertUnavailable(action, event(action, getProject(), tree));
            }
        });
    }

    public void testCatalogActionPreparesSelectedNodeOffEdtAndKeepsEachInvocationInput() throws Exception {
        Application application = ApplicationManager.getApplication();
        PsiClass firstClass = myFixture.addClass("package catalog; public class FirstApi {} ");
        PsiClass secondClass = myFixture.addClass("package catalog; public class SecondApi {} ");
        DocView firstDoc = new DocView("first");
        firstDoc.setPsiClass(firstClass);
        DocView secondDoc = new DocView("second");
        secondDoc.setPsiClass(secondClass);
        List<DocView> firstList = List.of(firstDoc);
        List<DocView> secondList = List.of(secondDoc);
        TestUploadService uploadService = new TestUploadService(2);
        TestCatalogUploadAction action = new TestCatalogUploadAction(uploadService);
        TestDocViewNode firstNode = new TestDocViewNode(firstList);
        TestDocViewNode secondNode = new TestDocViewNode(secondList);

        EdtTestUtil.runInEdtAndWait(() -> {
            action.actionPerformed(event(action, getProject(), new SelectedNodeTree(firstNode)));
            action.actionPerformed(event(action, getProject(), new SelectedNodeTree(secondNode)));
        });

        PlatformTestUtil.waitWithEventsDispatching("Both invocation results should reach the upload stage",
                () -> uploadService.uploaded.getCount() == 0, 10_000);
        assertFalse("Catalog document construction must not run on the EDT",
                firstNode.preparedOnEdt.get() || secondNode.preparedOnEdt.get());
        assertTrue("Catalog document construction must hold read access",
                firstNode.preparedWithReadAccess.get() && secondNode.preparedWithReadAccess.get());
        assertTrue("Each event's selected documents should be uploaded independently",
                uploadService.documents.contains(firstList) && uploadService.documents.contains(secondList));
        assertTrue("Uploads should use the project captured from their action events",
                uploadService.projects.stream().allMatch(project -> project == getProject()));
    }

    public void testCancelingCatalogPreparationPreventsUpload() throws Exception {
        TestUploadService uploadService = new TestUploadService(1);
        TestCatalogUploadAction action = new TestCatalogUploadAction(uploadService);
        TestDocViewNode node = new TestDocViewNode(List.of(new DocView("cancelled")));
        node.blockUntilCanceled = true;

        EdtTestUtil.runInEdtAndWait(() ->
                action.actionPerformed(event(action, getProject(), new SelectedNodeTree(node))));

        assertTrue("Catalog preparation should start in the background", node.preparing.await(10, TimeUnit.SECONDS));
        assertNotNull("The action should use the task's cancellation indicator", node.indicator.get());
        node.indicator.get().cancel();
        node.release.countDown();
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();

        assertEquals("Canceled document preparation must not enter upload", 0, uploadService.uploadCount.get());
    }

    private void assertUnavailable(AnAction action, AnActionEvent event) {
        action.update(event);
        assertFalse(action.getClass().getSimpleName() + " should be disabled for an invalid catalog context",
                event.getPresentation().isEnabled());
        assertFalse(action.getClass().getSimpleName() + " should be hidden for an invalid catalog context",
                event.getPresentation().isVisible());
    }

    private AnActionEvent event(AnAction action, Project project, SimpleTree tree) {
        DataContext context = dataId -> {
            if (CommonDataKeys.PROJECT.is(dataId)) {
                return project;
            }
            if (DocViewDataKeys.WINDOW_CATALOG_TREE.is(dataId)) {
                return tree;
            }
            return null;
        };
        return AnActionEvent.createFromAnAction(action, null, ActionPlaces.TOOLWINDOW_CONTENT, context);
    }

    private List<AnAction> platformActions() {
        return List.of(
                new CatalogUploadYApiAction(),
                new CatalogUploadShowDocAction(),
                new CatalogUploadYuQueAction()
        );
    }

    private static final class TestCatalogUploadAction extends AbstractCatalogUploadAction {
        private final DocViewUploadService uploadService;

        private TestCatalogUploadAction(DocViewUploadService uploadService) {
            this.uploadService = uploadService;
        }

        @Override
        protected DocViewUploadService uploadService() {
            return uploadService;
        }
    }

    private static final class TestUploadService implements DocViewUploadService {
        private final CountDownLatch uploaded;
        private final AtomicInteger uploadCount = new AtomicInteger();
        private final java.util.concurrent.CopyOnWriteArrayList<Project> projects = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final java.util.concurrent.CopyOnWriteArrayList<List<DocView>> documents = new java.util.concurrent.CopyOnWriteArrayList<>();

        private TestUploadService(int expectedUploads) {
            uploaded = new CountDownLatch(expectedUploads);
        }

        @Override
        public void upload(@NotNull Project project, @NotNull List<DocView> docViewList) {
            projects.add(project);
            documents.add(docViewList);
            uploadCount.incrementAndGet();
            uploaded.countDown();
        }

        @Override
        public @NotNull UploadPlatform platform() {
            return UploadPlatform.YAPI;
        }

        @Override
        public boolean checkSettings(@NotNull Project project) {
            return true;
        }

        @Override
        public UploadResult doUpload(@NotNull Project project, @NotNull DocView docView, @NotNull UploadTarget target) {
            throw new AssertionError("Unexpected request outside prepared batch");
        }
    }

    private static final class SelectedNodeTree extends SimpleTree {
        private final SimpleNode selectedNode;

        private SelectedNodeTree(SimpleNode selectedNode) {
            this.selectedNode = selectedNode;
        }

        @Override
        public SimpleNode getSelectedNode() {
            return selectedNode;
        }
    }

    private static final class TestDocViewNode extends DocViewNode {
        private final List<DocView> documents;
        private final AtomicBoolean preparedOnEdt = new AtomicBoolean(true);
        private final AtomicBoolean preparedWithReadAccess = new AtomicBoolean();
        private final AtomicReference<ProgressIndicator> indicator = new AtomicReference<>();
        private final CountDownLatch preparing = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private volatile boolean blockUntilCanceled;

        private TestDocViewNode(List<DocView> documents) {
            super(null);
            this.documents = documents;
        }

        @Override
        public List<DocView> docViewList() {
            Application application = ApplicationManager.getApplication();
            preparedOnEdt.set(application.isDispatchThread());
            preparedWithReadAccess.set(application.isReadAccessAllowed());
            indicator.set(ProgressManager.getInstance().getProgressIndicator());
            preparing.countDown();
            if (blockUntilCanceled) {
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) {
                        throw new AssertionError("The test should release catalog preparation after canceling it");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new com.intellij.openapi.progress.ProcessCanceledException();
                }
            }
            return documents;
        }

        @Override
        public void updateNode(Project project) {
        }

        @Override
        public String docPath(Project project) {
            return "catalog";
        }

        @Override
        public String httpPath(Project project) {
            return "catalog";
        }

        @Override
        protected SimpleNode[] buildChildren() {
            return new SimpleNode[0];
        }
    }

    private static final class SelectionAccessFailingTree extends SimpleTree {
        @Override
        public SimpleNode getSelectedNode() {
            throw new AssertionError("Action update must not read Swing tree selection");
        }
    }
}
