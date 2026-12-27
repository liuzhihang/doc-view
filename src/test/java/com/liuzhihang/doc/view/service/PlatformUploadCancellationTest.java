package com.liuzhihang.doc.view.service;

import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.util.Computable;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.config.ShowDocSettings;
import com.liuzhihang.doc.view.config.YApiSettings;
import com.liuzhihang.doc.view.config.YuQueSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.integration.dto.ShowDocUpdateRequest;
import com.liuzhihang.doc.view.integration.dto.ShowDocUpdateResponse;
import com.liuzhihang.doc.view.integration.dto.YApiCat;
import com.liuzhihang.doc.view.integration.dto.YapiSave;
import com.liuzhihang.doc.view.integration.dto.YuQueCreate;
import com.liuzhihang.doc.view.integration.dto.YuQueResponse;
import com.liuzhihang.doc.view.integration.impl.ShowDocFacadeServiceImpl;
import com.liuzhihang.doc.view.integration.impl.YApiFacadeServiceImpl;
import com.liuzhihang.doc.view.integration.impl.YuQueFacadeServiceImpl;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class PlatformUploadCancellationTest extends LightJavaCodeInsightFixtureTestCase {
    private static final String BASE = "https://example.test";
    private boolean cancelCredentials;
    private boolean missingCredentials;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        var showDoc = new ShowDocSettings();
        showDoc.setUrl(BASE);
        var yapi = new YApiSettings();
        yapi.setUrl(BASE);
        yapi.setProjectId(1L);
        var yuQue = new YuQueSettings();
        yuQue.setLogin("team");
        yuQue.setRepos("repo");
        yuQue.setUrl(BASE);
        yuQue.setApiUrl(BASE);
        ServiceContainerUtil.replaceService(getProject(), ShowDocSettings.class, showDoc, getTestRootDisposable());
        ServiceContainerUtil.replaceService(getProject(), YApiSettings.class, yapi, getTestRootDisposable());
        ServiceContainerUtil.replaceService(getProject(), YuQueSettings.class, yuQue, getTestRootDisposable());
        var credentials = new IntegrationCredentialService(getProject(), new IntegrationCredentialService.SecretStore() {
            @Override public String get(CredentialAttributes attributes) {
                if (cancelCredentials) cancel();
                if (missingCredentials) return null;
                return "{\"apiKey\":\"fixture\",\"apiToken\":\"fixture\"}";
            }
            @Override public void set(CredentialAttributes attributes, String value) { throw new AssertionError(); }
        });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
    }

    public void testCancellationDuringCredentialsStopsPreflight() throws Exception {
        cancelCredentials = true;
        missingCredentials = true;
        for (var platform : UploadPlatform.values()) {
            boolean stopped = background(() -> {
                try {
                    DocViewUploadService.getInstance(platform).checkSettings(getProject());
                    return false;
                } catch (ProcessCanceledException expected) {
                    return true;
                }
            });
            assertTrue(platform.name(), stopped);
        }
    }

    public void testCancellationAfterPreflightSuppressesQueuedSettingsPrompt() throws Exception {
        missingCredentials = true;
        var notices = new AtomicInteger();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override public void notify(Notification event) {
                if ("doc-view.NotificationGroup".equals(event.getGroupId())) notices.incrementAndGet();
            }
        });
        for (var platform : UploadPlatform.values()) {
            assertFalse(background(() -> {
                boolean configured = DocViewUploadService.getInstance(platform).checkSettings(getProject());
                cancel();
                return configured;
            }));
        }
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
        assertEquals(0, notices.get());
    }

    public void testShowDocConfirmedResponseKeepsLink() throws Exception {
        mock(ShowDocFacadeServiceImpl.class, new ShowDocFacadeServiceImpl() {
            @Override public ShowDocUpdateResponse updateByApi(ShowDocUpdateRequest request) {
                var response = new ShowDocUpdateResponse();
                var data = new ShowDocUpdateResponse.DataInner();
                data.setItemId("1");
                data.setPageId("2");
                response.setData(data);
                cancel();
                return response;
            }
        });
        assertEquals(UploadResult.success(BASE + "/1/2"), first(UploadPlatform.SHOW_DOC));
    }

    public void testYuQueConfirmedResponseKeepsLink() throws Exception {
        mock(YuQueFacadeServiceImpl.class, new YuQueFacadeServiceImpl() {
            @Override public YuQueResponse getDoc(String url, String token, String namespace, String slug) { return null; }
            @Override public YuQueResponse create(String url, String token, String namespace, YuQueCreate input) {
                var response = new YuQueResponse();
                var data = new YuQueResponse.Data();
                data.setSlug("doc");
                response.setData(data);
                cancel();
                return response;
            }
        });
        assertEquals(UploadResult.success(BASE + "/team/repo/doc"), first(UploadPlatform.YUQUE));
    }

    public void testYApiConfirmedResponseKeepsLink() throws Exception {
        mock(YApiFacadeServiceImpl.class, new CategoryFacade() {
            @Override public void save(YapiSave save) { cancel(); }
        });
        assertEquals(UploadResult.success(BASE + "/project/1/interface/api/cat_2"), first(UploadPlatform.YAPI));
    }

    public void testCancelledBeforeFirstDispatchIsNotSent() throws Exception {
        mock(ShowDocFacadeServiceImpl.class, new ShowDocFacadeServiceImpl() {
            @Override public ShowDocUpdateResponse updateByApi(ShowDocUpdateRequest request) throws Exception {
                cancel();
                request.setShowDocUrl("invalid");
                return super.updateByApi(request);
            }
        });
        assertEquals(UploadResult.skipped(), first(UploadPlatform.SHOW_DOC));
    }

    public void testCancelledBeforeSaveAfterCategoryWriteNeedsVerification() throws Exception {
        mock(YApiFacadeServiceImpl.class, new CategoryFacade() {
            @Override public void save(YapiSave save) throws Exception {
                cancel();
                save.setYapiUrl("invalid");
                super.save(save);
            }
        });
        assertEquals(UploadResult.Status.UNCERTAIN, first(UploadPlatform.YAPI).status());
    }

    private static class CategoryFacade extends YApiFacadeServiceImpl {
        @Override public List<YApiCat> getCatMenu(String url, Long projectId, String token) { return List.of(); }
        @Override public YApiCat addCat(YApiCat category) {
            category.setId(2L);
            return category;
        }
    }

    private UploadResult first(UploadPlatform platform) throws Exception {
        var doc = new DocView("example");
        doc.setMethod("GET");
        doc.setPath("/example");
        doc.setContentType(ContentTypeEnum.FORM);
        doc.setType(FrameworkEnum.SPRING);
        var report = background(() -> UploadReport.run(getProject(), DocViewUploadService.getInstance(platform),
                List.of(doc, new DocView("later")), UploadTarget.capture(getProject(), platform),
                ProgressManager.getInstance().getProgressIndicator()));
        assertTrue(report.toString(), report.cancelled());
        assertEquals(UploadResult.skipped(), report.rows().getLast().result());
        return report.rows().getFirst().result();
    }

    private <T> void mock(Class<T> type, T facade) {
        ServiceContainerUtil.replaceService(ApplicationManager.getApplication(), type, facade, getTestRootDisposable());
    }

    private static void cancel() {
        ProgressManager.getInstance().getProgressIndicator().cancel();
    }

    private static <T> T background(Computable<T> action) throws Exception {
        return ApplicationManager.getApplication().executeOnPooledThread(() ->
                ProgressManager.getInstance().runProcess(action, new EmptyProgressIndicator())).get(15, TimeUnit.SECONDS);
    }
}
