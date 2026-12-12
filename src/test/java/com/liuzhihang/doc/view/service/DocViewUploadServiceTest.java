package com.liuzhihang.doc.view.service;

import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.TestDialogManager;
import com.intellij.testFramework.EdtTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.YuQueSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.integration.dto.YuQueCreate;
import com.liuzhihang.doc.view.integration.dto.YuQueResponse;
import com.liuzhihang.doc.view.integration.dto.YuQueUpdate;
import com.liuzhihang.doc.view.integration.impl.YuQueFacadeServiceImpl;
import com.liuzhihang.doc.view.service.impl.DubboDocViewServiceImpl;
import com.liuzhihang.doc.view.service.impl.ShowDocServiceImpl;
import com.liuzhihang.doc.view.service.impl.YApiServiceImpl;
import com.liuzhihang.doc.view.service.impl.YuQueServiceImpl;

import java.awt.EventQueue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class DocViewUploadServiceTest extends LightJavaCodeInsightFixtureTestCase {

    public void testUploadPlatformRoutingUsesStableIdentifiersInsteadOfLocalizedLabels() {
        assertEquals(List.of(UploadPlatform.values()), DocViewUploadService.UPLOAD_OPTIONS);
        assertEquals("yapi", UploadPlatform.YAPI.getId());
        assertEquals("showdoc", UploadPlatform.SHOW_DOC.getId());
        assertEquals("yuque", UploadPlatform.YUQUE.getId());

        assertSame(ApplicationManager.getApplication().getService(YApiServiceImpl.class),
                DocViewUploadService.getInstance(UploadPlatform.YAPI));
        assertSame(ApplicationManager.getApplication().getService(ShowDocServiceImpl.class),
                DocViewUploadService.getInstance(UploadPlatform.SHOW_DOC));
        assertSame(ApplicationManager.getApplication().getService(YuQueServiceImpl.class),
                DocViewUploadService.getInstance(UploadPlatform.YUQUE));

        assertFalse("Upload dispatch must not depend on a localized display label", java.util.Arrays.stream(
                        DocViewUploadService.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().equals("getInstance")
                        && java.util.Arrays.equals(method.getParameterTypes(), new Class<?>[]{String.class})));
    }

    public void testSingleUploadChecksAndUploadsInBackground() throws Exception {
        FakeUploadService service = new FakeUploadService(true);
        EdtTestUtil.runInEdtAndWait(() -> service.upload(getProject(), new DocView("fake")));

        assertTrue("settings check should run", service.checked.await(10, TimeUnit.SECONDS));
        assertTrue("upload should run", service.uploaded.await(10, TimeUnit.SECONDS));
        assertTrue(service.checkRanInBackground.get());
        assertTrue(service.uploadRanInBackground.get());
    }

    public void testMissingSettingsStopsBeforeUpload() throws Exception {
        FakeUploadService service = new FakeUploadService(false);
        EdtTestUtil.runInEdtAndWait(() -> service.upload(getProject(), new DocView("fake")));

        assertTrue("settings check should run", service.checked.await(10, TimeUnit.SECONDS));
        assertEquals(1L, service.uploaded.getCount());
        assertTrue(service.checkRanInBackground.get());
    }

    public void testBatchCancellationStopsRemainingItemsWithoutNotification() throws Exception {
        AtomicInteger notifications = trackNotifications();
        AtomicInteger uploads = new AtomicInteger();
        CountDownLatch first = new CountDownLatch(1);
        DocViewUploadService service = new DocViewUploadService() {
            @Override public UploadPlatform platform() { return UploadPlatform.YAPI; }
            @Override public boolean checkSettings(Project project) { return true; }
            @Override public UploadResult doUpload(Project project, DocView document, UploadTarget target) {
                uploads.incrementAndGet();
                ProgressManager.getInstance().getProgressIndicator().cancel();
                first.countDown();
                return UploadResult.success("https://example.test/demo");
            }
        };
        var previous = TestDialogManager.setTestDialog(message -> Messages.OK);
        try {
            EdtTestUtil.runInEdtAndWait(() -> service.upload(getProject(), List.of(new DocView("one"), new DocView("two"))));
        } finally {
            TestDialogManager.setTestDialog(previous);
        }
        assertTrue(first.await(10, TimeUnit.SECONDS));
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
        assertEquals(1, uploads.get());
        assertEquals(0, notifications.get());
    }

    public void testPlatformServicesPropagateCancellationWithoutErrorNotification() throws Exception {
        AtomicInteger notifications = trackNotifications();
        AtomicInteger reads = new AtomicInteger();
        IntegrationCredentialService credentials = new IntegrationCredentialService(getProject(),
                new IntegrationCredentialService.SecretStore() {
                    @Override public String get(CredentialAttributes attributes) {
                        reads.incrementAndGet();
                        throw new ProcessCanceledException();
                    }
                    @Override public void set(CredentialAttributes attributes, String value) {
                        throw new AssertionError("An upload must not write credentials");
                    }
                });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
        for (DocViewUploadService service : List.of(new YApiServiceImpl(), new ShowDocServiceImpl(), new YuQueServiceImpl())) {
            assertTrue(ApplicationManager.getApplication().executeOnPooledThread(() -> {
                try { service.doUpload(getProject(), new DocView("synthetic"),
                        UploadTarget.capture(getProject(), service.platform())); return false; }
                catch (ProcessCanceledException expected) { return true; }
            }).get(10, TimeUnit.SECONDS));
        }
        EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
        assertEquals(3, reads.get());
        assertEquals(0, notifications.get());
    }

    public void testYuQueQueryFailureNeverCreatesOrUpdatesDocument() throws Exception {
        AtomicInteger notifications = trackNotifications();
        AtomicInteger queries = new AtomicInteger();
        AtomicInteger writes = new AtomicInteger();
        IntegrationCredentialService credentials = new IntegrationCredentialService(getProject(),
                new IntegrationCredentialService.SecretStore() {
                    @Override public String get(CredentialAttributes attributes) { return "synthetic-token"; }
                    @Override public void set(CredentialAttributes attributes, String value) { throw new AssertionError(); }
                });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
        ServiceContainerUtil.replaceService(ApplicationManager.getApplication(), YuQueFacadeServiceImpl.class,
                new YuQueFacadeServiceImpl() {
                    @Override public YuQueResponse getDoc(String url, String token, String namespace, String slug) throws Exception {
                        queries.incrementAndGet();
                        throw new Exception("Synthetic query failure");
                    }
                    @Override public YuQueResponse create(String url, String token, String namespace, YuQueCreate input) {
                        writes.incrementAndGet(); throw new AssertionError("Query failure must stop creation");
                    }
                    @Override public YuQueResponse update(String url, String token, String namespace, Long id, YuQueUpdate input) {
                        writes.incrementAndGet(); throw new AssertionError("Query failure must stop update");
                    }
                }, getTestRootDisposable());
        DocView document = new DocView("synthetic"); document.setPath("/test");
        var settings = new YuQueSettings();
        settings.setLogin("team");
        settings.setRepos("repo");
        ServiceContainerUtil.replaceService(getProject(), YuQueSettings.class, settings, getTestRootDisposable());
        new YuQueServiceImpl().upload(getProject(), document);
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        EdtTestUtil.runInEdtAndWait(PlatformTestUtil::dispatchAllInvocationEventsInIdeEventQueue);
        assertEquals(1, queries.get());
        assertEquals(0, writes.get());
        assertTrue("The failed upload should report a platform error", notifications.get() > 0);
    }

    public void testYuQueDisambiguatesVerbsAndPathsAndUpdatesOnlyTheOriginal() throws Exception {
        var remote = installYuQue();
        DocView first = endpoint("GET", "/same");
        uploadInBackground(first, endpoint("POST", "/same"), endpoint("GET", "/same/"),
                endpoint("GET", "/a/b"), endpoint("GET", "/a_b"),
                endpoint("GET", "/" + "a".repeat(80) + "/1"), endpoint("GET", "/" + "a".repeat(80) + "/2"));
        first.setName("Different title");
        uploadInBackground(first);

        assertEquals(8, remote.queries.size());
        assertEquals(7, remote.created.size());
        assertEquals(List.of(1L), remote.updated);
        assertEquals(remote.queries.getFirst(), remote.queries.getLast());
        assertTrue(remote.queries.getFirst().startsWith("get-same-"));
        assertTrue(remote.queries.get(1).startsWith("post-same-"));
        assertTrue(remote.created.keySet().stream().allMatch(key -> key.matches("[a-z0-9-]+") && key.length() <= 64));
    }

    public void testYuQueDisambiguatesDubboOverloadsUsingCapturedSignatures() throws Exception {
        var remote = installYuQue();
        var owner = myFixture.addClass("""
                package sample;
                public interface Lookup {
                    void find(String name);
                    void find(long id);
                }
                """);
        var builder = new DubboDocViewServiceImpl();
        var methods = owner.findMethodsByName("find", false);
        DocView byName = builder.buildClassMethodDoc(owner, methods[0]);
        DocView byId = builder.buildClassMethodDoc(owner, methods[1]);
        uploadInBackground(byName, byId, builder.buildClassMethodDoc(owner, methods[0]));
        assertEquals(2, remote.created.size());
        assertEquals(List.of(1L), remote.updated);
    }

    public void testYuQueDuplicateBatchStopsBeforeAnyRequest() {
        var remote = installYuQue();
        var events = new CopyOnWriteArrayList<String>();
        Notifications listener = new Notifications() {
            @Override public void notify(Notification notification) {
                if ("doc-view.NotificationGroup".equals(notification.getGroupId())) events.add(notification.getContent());
            }
        };
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, listener);
        var previous = TestDialogManager.setTestDialog(message -> Messages.OK);
        try {
            new YuQueServiceImpl().upload(getProject(), List.of(endpoint("GET", "/other"),
                    endpoint("GET", "/duplicate"), endpoint("GET", "/duplicate")));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertTrue("A conflicting batch may not query or write any document", remote.queries.isEmpty());
            assertTrue(events.toString(), events.contains(DocViewBundle.message("notify.yuque.target.conflict")));
        } finally {
            TestDialogManager.setTestDialog(previous);
        }
    }

    public void testCancelBatchShowsProjectPlatformAndCountBeforeReadingSettings() {
        FakeUploadService service = new FakeUploadService(true);
        var prompts = new ArrayList<String>();
        var previous = TestDialogManager.setTestDialog(message -> {
            assertTrue(EventQueue.isDispatchThread());
            prompts.add(message);
            return Messages.CANCEL;
        });
        try {
            service.upload(getProject(), List.of());
            service.upload(getProject(), List.of(new DocView("private-a"), new DocView("private-b")));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            assertEquals(1, prompts.size());
            String message = prompts.getFirst();
            assertTrue(message, message.contains("2") && message.contains("YApi") && message.contains(getProject().getName()));
            assertFalse(message.contains("private-"));
            assertEquals(1L, service.checked.getCount());
            assertEquals(1L, service.uploaded.getCount());
        } finally {
            TestDialogManager.setTestDialog(previous);
        }
    }

    public void testConfirmedBatchKeepsItsMembersAndSingleItemDoesNotPrompt() throws Exception {
        var names = new CopyOnWriteArrayList<String>();
        DocViewUploadService service = new DocViewUploadService() {
            @Override public UploadPlatform platform() { return UploadPlatform.YAPI; }
            @Override public boolean checkSettings(Project project) { return true; }
            @Override public UploadResult doUpload(Project project, DocView document, UploadTarget target) {
                assertFalse(EventQueue.isDispatchThread());
                names.add(document.getName());
                return UploadResult.success("https://example.test/demo");
            }
        };
        var docs = new ArrayList<>(List.of(new DocView("one"), new DocView("two")));
        AtomicInteger prompts = new AtomicInteger();
        var previous = TestDialogManager.setTestDialog(message -> {
            prompts.incrementAndGet();
            docs.clear();
            return Messages.OK;
        });
        try {
            service.upload(getProject(), docs);
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            service.upload(getProject(), List.of(new DocView("single")));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            assertEquals(1, prompts.get());
            assertEquals(List.of("one", "two", "single"), names);
        } finally {
            TestDialogManager.setTestDialog(previous);
        }
    }

    private static DocView endpoint(String method, String path) {
        DocView doc = new DocView("Example");
        doc.setPath(path);
        doc.setMethod(method);
        doc.setType(FrameworkEnum.SPRING);
        return doc;
    }

    private void uploadInBackground(DocView... documents) throws Exception {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            var target = UploadTarget.capture(getProject(), UploadPlatform.YUQUE);
            for (DocView document : documents) {
                assertEquals(UploadResult.Status.SUCCESS, new YuQueServiceImpl().doUpload(getProject(), document, target).status());
            }
        }).get(10, TimeUnit.SECONDS);
    }

    private RecordingYuQue installYuQue() {
        var settings = new YuQueSettings();
        settings.setUrl("https://docs.example.test");
        settings.setApiUrl("https://docs.example.test/api");
        settings.setLogin("team");
        settings.setRepos("repo");
        ServiceContainerUtil.replaceService(getProject(), YuQueSettings.class, settings, getTestRootDisposable());
        var credentials = new IntegrationCredentialService(getProject(), new IntegrationCredentialService.SecretStore() {
            @Override public String get(CredentialAttributes attributes) { return "fixture-only"; }
            @Override public void set(CredentialAttributes attributes, String value) { throw new AssertionError(); }
        });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
        var remote = new RecordingYuQue();
        ServiceContainerUtil.replaceService(ApplicationManager.getApplication(), YuQueFacadeServiceImpl.class,
                remote, getTestRootDisposable());
        return remote;
    }

    private static final class RecordingYuQue extends YuQueFacadeServiceImpl {
        final List<String> queries = new ArrayList<>();
        final Map<String, YuQueResponse> created = new HashMap<>();
        final List<Long> updated = new ArrayList<>();

        @Override public YuQueResponse getDoc(String url, String token, String namespace, String slug) {
            queries.add(slug);
            return created.get(slug);
        }

        @Override public YuQueResponse create(String url, String token, String namespace, YuQueCreate input) {
            var response = new YuQueResponse();
            var data = new YuQueResponse.Data();
            data.setSlug(input.getSlug());
            data.setId(created.size() + 1L);
            response.setData(data);
            created.put(input.getSlug(), response);
            return response;
        }

        @Override public YuQueResponse update(String url, String token, String namespace, Long id, YuQueUpdate input) {
            updated.add(id);
            return created.get(input.getSlug());
        }
    }

    private AtomicInteger trackNotifications() {
        AtomicInteger count = new AtomicInteger();
        Notifications listener = new Notifications() {
            @Override public void notify(Notification notification) {
                if ("doc-view.NotificationGroup".equals(notification.getGroupId())) count.incrementAndGet();
            }
        };
        ApplicationManager.getApplication().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, listener);
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, listener);
        return count;
    }

    private static final class FakeUploadService implements DocViewUploadService {
        @Override public UploadPlatform platform() { return UploadPlatform.YAPI; }
        private final boolean configured;
        private final CountDownLatch checked = new CountDownLatch(1);
        private final CountDownLatch uploaded = new CountDownLatch(1);
        private final AtomicBoolean checkRanInBackground = new AtomicBoolean();
        private final AtomicBoolean uploadRanInBackground = new AtomicBoolean();

        private FakeUploadService(boolean configured) {
            this.configured = configured;
        }

        @Override
        public boolean checkSettings(Project project) {
            checkRanInBackground.set(!EventQueue.isDispatchThread());
            checked.countDown();
            return configured;
        }

        @Override
        public UploadResult doUpload(Project project, DocView docView, UploadTarget target) {
            uploadRanInBackground.set(!EventQueue.isDispatchThread());
            uploaded.countDown();
            return UploadResult.success("https://example.test/demo");
        }
    }
}
