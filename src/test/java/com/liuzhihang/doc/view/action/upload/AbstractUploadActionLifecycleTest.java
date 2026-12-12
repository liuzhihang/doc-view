package com.liuzhihang.doc.view.action.upload;

import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiClass;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.action.AbstractAction;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.DocViewUploadService;
import com.liuzhihang.doc.view.service.UploadResult;
import com.liuzhihang.doc.view.service.UploadTarget;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class AbstractUploadActionLifecycleTest extends LightJavaCodeInsightFixtureTestCase {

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

    public void testPreparedDocumentsAreBuiltOffEdtAndUploadedForCapturedProject() throws Exception {
        Application application = ApplicationManager.getApplication();
        PsiClass psiClass = myFixture.addClass("package upload; public class Example { public void get() {} }");
        DocView docView = new DocView("Example.get");
        docView.setPsiClass(psiClass);
        List<DocView> expected = List.of(docView);
        RecordingUploadService service = new RecordingUploadService();
        TestUploadAction action = new TestUploadAction(service);
        AtomicBoolean preparedOnEdt = new AtomicBoolean(true);
        AtomicBoolean preparedWithReadAccess = new AtomicBoolean();

        EdtTestUtil.runInEdtAndWait(() -> action.prepare(getProject(), service, indicator -> {
            preparedOnEdt.set(application.isDispatchThread());
            preparedWithReadAccess.set(application.isReadAccessAllowed());
            indicator.checkCanceled();
            return expected;
        }));

        PlatformTestUtil.waitWithEventsDispatching("The prepared list should reach the upload stage",
                () -> service.uploaded.getCount() == 0, 10_000);
        assertFalse("PSI-backed document preparation must run off the EDT", preparedOnEdt.get());
        assertTrue("PSI-backed document preparation must hold read access", preparedWithReadAccess.get());
        assertSame("The invocation project must be retained for this upload", getProject(), service.project.get());
        assertSame("The prepared documents must be passed unchanged", expected, service.documents.get());
    }

    public void testCancellationDuringPreparationSkipsUpload() throws Exception {
        RecordingUploadService service = new RecordingUploadService();
        TestUploadAction action = new TestUploadAction(service);
        CountDownLatch preparing = new CountDownLatch(1);
        CountDownLatch releasePreparation = new CountDownLatch(1);
        AtomicReference<ProgressIndicator> indicatorRef = new AtomicReference<>();

        EdtTestUtil.runInEdtAndWait(() -> action.prepare(getProject(), service, indicator -> {
            indicatorRef.set(indicator);
            preparing.countDown();
            try {
                if (!releasePreparation.await(10, TimeUnit.SECONDS)) {
                    throw new AssertionError("The test should release the prepared upload");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new com.intellij.openapi.progress.ProcessCanceledException();
            }
            indicator.checkCanceled();
            return List.of(new DocView("cancelled"));
        }));

        assertTrue("The background preparation should start", preparing.await(10, TimeUnit.SECONDS));
        assertNotNull("Preparation should expose the task's indicator", indicatorRef.get());
        indicatorRef.get().cancel();
        releasePreparation.countDown();
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();

        assertEquals("Cancellation must prevent starting the upload stage", 0, service.uploadCount.get());
    }

    public void testActionSingletonsDoNotRetainProjectOrPsiFields() {
        assertNoMutableIdeContext(AbstractAction.class);
        assertNoMutableIdeContext(AbstractUploadAction.class);
    }

    private void assertNoMutableIdeContext(Class<?> actionClass) {
        for (Field field : actionClass.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            assertFalse(actionClass.getSimpleName() + " must not retain Project or PSI in " + field.getName(),
                    Project.class.isAssignableFrom(field.getType())
                            || com.intellij.psi.PsiElement.class.isAssignableFrom(field.getType())
                            || com.intellij.openapi.editor.Editor.class.isAssignableFrom(field.getType()));
        }
    }

    private static final class TestUploadAction extends AbstractUploadAction {
        private final DocViewUploadService service;

        private TestUploadAction(DocViewUploadService service) {
            this.service = service;
        }

        private void prepare(Project project,
                             DocViewUploadService uploadService,
                             DocViewBackgroundTasks.ReadTask<List<DocView>> prepare) {
            prepareAndUpload(project, prepare, uploadService);
        }

        @Override
        protected DocViewUploadService uploadService() {
            return service;
        }
    }

    private static final class RecordingUploadService implements DocViewUploadService {
        private final CountDownLatch uploaded = new CountDownLatch(1);
        private final AtomicInteger uploadCount = new AtomicInteger();
        private final AtomicReference<Project> project = new AtomicReference<>();
        private final AtomicReference<List<DocView>> documents = new AtomicReference<>();

        @Override
        public void upload(@NotNull Project project, @NotNull List<DocView> docViewList) {
            this.project.set(project);
            documents.set(docViewList);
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
}
