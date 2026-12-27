package com.liuzhihang.doc.view.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.TestDialogManager;
import com.intellij.psi.PsiClass;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.ServiceContainerUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.config.YApiSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.impl.DubboDocViewServiceImpl;
import com.liuzhihang.doc.view.service.impl.ShowDocServiceImpl;
import com.liuzhihang.doc.view.service.impl.SpringDocViewServiceImpl;
import com.liuzhihang.doc.view.service.impl.YApiServiceImpl;
import com.liuzhihang.doc.view.testsupport.AnnotationStubs;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class UploadWorkflowTest extends LightJavaCodeInsightFixtureTestCase {
    private final List<JsonObject> saves = new CopyOnWriteArrayList<>();
    private final AtomicInteger reads = new AtomicInteger();
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/interface/", exchange -> {
            calls.incrementAndGet();
            String path = exchange.getRequestURI().getPath();
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String data = path.endsWith("/getCatMenu") ? "[]" : "{\"_id\":3}";
            String response = "{\"errcode\":0,\"data\":" + data + "}";
            if (path.endsWith("/save")) {
                var save = JsonParser.parseString(body).getAsJsonObject();
                saves.add(save);
                switch (save.get("path").getAsString()) {
                    case "/denied" -> response = "{\"errcode\":11,\"errmsg\":\"sensitive-marker\"}";
                    case "/unknown" -> response = "{\"errcode\":\"invalid-sensitive-marker\"}";
                    case "/dropped" -> {
                        exchange.close();
                        return;
                    }
                }
            }
            byte[] reply = response.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            try (var output = exchange.getResponseBody()) {
                output.write(reply);
            }
        });
        server.start();
        YApiSettings settings = new YApiSettings();
        settings.setUrl("http://127.0.0.1:" + server.getAddress().getPort());
        settings.setProjectId(7L);
        ServiceContainerUtil.replaceService(getProject(), YApiSettings.class, settings, getTestRootDisposable());
        var credentials = new IntegrationCredentialService(getProject(), new IntegrationCredentialService.SecretStore() {
            @Override public String get(CredentialAttributes attributes) {
                reads.incrementAndGet();
                return "fixture-only";
            }
            @Override public void set(CredentialAttributes attributes, String value) { throw new AssertionError(); }
        });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (server != null) server.stop(0);
        } finally {
            super.tearDown();
        }
    }

    public void testNoArgDubboAndOverloadsHaveStableSeparateUploadPaths() throws Exception {
        PsiClass owner = myFixture.addClass("""
                package demo;
                public interface ExampleService {
                    void ping();
                    void find(long id);
                    void find(String name);
                }
                """);
        var builder = new DubboDocViewServiceImpl();
        var ping = builder.buildClassMethodDoc(owner, owner.getMethods()[0]);
        var byId = builder.buildClassMethodDoc(owner, owner.getMethods()[1]);
        var byName = builder.buildClassMethodDoc(owner, owner.getMethods()[2]);
        PsiClass other = myFixture.addClass("package demo; public interface OtherService { void ping(); }");
        send(ping, byId, byName, ping, builder.buildClassMethodDoc(other, other.getMethods()[0]));
        assertEquals(5, saves.size());
        JsonObject first = saves.getFirst();
        assertEquals("POST", first.get("method").getAsString());
        assertEquals("json", first.get("req_body_type").getAsString());
        assertTrue(first.get("req_body_is_json_schema").getAsBoolean());
        assertTrue(JsonParser.parseString(first.get("req_body_other").getAsString()).getAsJsonObject()
                .getAsJsonObject("properties").isEmpty());
        assertFalse(first.get("markdown").getAsString().contains("```null"));
        assertEquals(first.get("path"), saves.get(3).get("path"));
        assertEquals(4L, saves.stream().map(it -> it.get("path").getAsString()).distinct().count());
    }

    public void testSpringBindingGoesToExactlyOneYApiSection() throws Exception {
        AnnotationStubs.installSpringWeb(myFixture);
        myFixture.addClass("package org.springframework.web.bind.annotation; public @interface PathVariable { String value(); }");
        myFixture.addClass("package org.springframework.web.bind.annotation; public @interface RequestBody {}");
        myFixture.addClass("""
                package org.springframework.web.bind.annotation;
                public @interface PostMapping { String[] value(); String[] consumes() default {}; }
                """);
        myFixture.addClass("package io.swagger.v3.oas.annotations; public @interface Parameter { String name(); }");
        PsiClass owner = myFixture.addClass("""
                package demo;
                import org.springframework.web.bind.annotation.*;
                import io.swagger.v3.oas.annotations.Parameter;
                @RestController public class Users {
                    @GetMapping("/users/{id}")
                    public void find(@PathVariable("id") long user, @RequestParam @Parameter(name="display") String q) {}
                    @PostMapping(value="/edit/{id}", consumes="application/x-www-form-urlencoded")
                    public void edit(@PathVariable("id") long user, @RequestParam(name="note", required=false) String n) {}
                    @PostMapping("/json")
                    public void json(@RequestParam("size") int count, @RequestBody String text) {}
                }
                """);
        var builder = new SpringDocViewServiceImpl();
        DocView get = builder.buildClassMethodDoc(owner, owner.getMethods()[0]);
        assertEquals("display", get.getReqParamList().getLast().getName());
        send(get, builder.buildClassMethodDoc(owner, owner.getMethods()[1]),
                builder.buildClassMethodDoc(owner, owner.getMethods()[2]));
        assertEquals(3, saves.size());
        assertNames(0, "req_params", "id");
        assertNames(0, "req_query", "q");
        assertNames(0, "req_body_form");
        assertNames(1, "req_params", "id");
        assertNames(1, "req_query");
        assertNames(1, "req_body_form", "note");
        var note = saves.get(1).getAsJsonArray("req_body_form").get(0).getAsJsonObject();
        assertEquals("0", note.get("required").getAsString());
        assertEquals("text", note.get("type").getAsString());
        assertNames(2, "req_query", "size");
        assertNames(2, "req_body_form");
        assertTrue(saves.get(2).get("req_body_is_json_schema").getAsBoolean());
    }

    public void testOtherSpringBindingsDoNotTurnIntoQueryParameters() throws Exception {
        AnnotationStubs.installSpringWeb(myFixture);
        for (String name : List.of("CookieValue", "RequestAttribute", "SessionAttribute", "MatrixVariable", "RequestPart")) {
            myFixture.addClass("package org.springframework.web.bind.annotation; public @interface " + name + " {}");
        }
        myFixture.addClass("package io.swagger.v3.oas.annotations; public @interface Parameter { String name(); }");
        PsiClass owner = myFixture.addClass("""
                package demo;
                import org.springframework.web.bind.annotation.*;
                import io.swagger.v3.oas.annotations.Parameter;
                @RestController public class Profiles {
                    @GetMapping("/profile")
                    public void profile(@RequestHeader @Parameter(name="display") String trace,
                                        @RequestParam String q, @CookieValue String sid,
                                        @RequestAttribute String user, @SessionAttribute String team,
                                        @MatrixVariable String matrix, @RequestPart String attachment) {}
                }
                """);
        var doc = new SpringDocViewServiceImpl().buildClassMethodDoc(owner, owner.getMethods()[0]);
        assertEquals("display", doc.getHeaderList().getFirst().getName());
        assertTrue(doc.getReqParamList().stream().anyMatch(param -> "sid".equals(param.getName())));
        send(doc);
        assertNames(0, "req_query", "q");
        assertNames(0, "req_body_form");
        assertNames(0, "req_headers", "trace");
    }

    public void testShowDocKeyChangeInvalidatesOnlyTheOriginalPlatform() throws Exception {
        var credentials = new IntegrationCredentialService(getProject(), new IntegrationCredentialService.SecretStore() {
            @Override public String get(CredentialAttributes attributes) { throw new AssertionError("No reads expected"); }
            @Override public void set(CredentialAttributes attributes, String value) {}
        });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
        var showDoc = UploadTarget.capture(getProject(), UploadPlatform.SHOW_DOC);
        var yapi = UploadTarget.capture(getProject(), UploadPlatform.YAPI);
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            var keep = IntegrationCredentialService.CredentialMutation.keep();
            credentials.updateShowDoc(keep, keep);
            assertTrue(showDoc.current(getProject()));
            credentials.updateShowDoc(IntegrationCredentialService.CredentialMutation.replace("fixture-project"),
                    IntegrationCredentialService.CredentialMutation.replace("fixture-only"));
            assertFalse(showDoc.current(getProject()));
            assertTrue(yapi.current(getProject()));
            var replacement = UploadTarget.capture(getProject(), UploadPlatform.SHOW_DOC);
            var clear = IntegrationCredentialService.CredentialMutation.clear();
            credentials.updateShowDoc(clear, clear);
            assertFalse(replacement.current(getProject()));
            credentials.updateToken(IntegrationCredentialService.Provider.YAPI, clear);
            assertFalse(yapi.current(getProject()));
        }).get(10, TimeUnit.SECONDS);
    }

    public void testCredentialWriteInProgressAndFailedStoreInvalidateConfirmation() throws Exception {
        var credentials = new IntegrationCredentialService(getProject(), new IntegrationCredentialService.SecretStore() {
            @Override public String get(CredentialAttributes attributes) { throw new AssertionError("No reads expected"); }
            @Override public void set(CredentialAttributes attributes, String value) {
                var during = UploadTarget.capture(getProject(), UploadPlatform.YUQUE);
                assertFalse(during.current(getProject()));
                throw new IllegalStateException("fixture write failed");
            }
        });
        ServiceContainerUtil.replaceService(getProject(), IntegrationCredentialService.class, credentials, getTestRootDisposable());
        var before = UploadTarget.capture(getProject(), UploadPlatform.YUQUE);
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                credentials.updateToken(IntegrationCredentialService.Provider.YUQUE,
                        IntegrationCredentialService.CredentialMutation.replace("fixture-only"));
                fail("Expected a failed write");
            } catch (IllegalStateException expected) {
                assertEquals("fixture write failed", expected.getMessage());
            }
            assertFalse(before.current(getProject()));
            assertTrue(UploadTarget.capture(getProject(), UploadPlatform.YUQUE).current(getProject()));
        }).get(10, TimeUnit.SECONDS);
    }

    public void testTargetConflictsStopTheWholeBatchBeforeSettings() {
        var api = new YApiServiceImpl();
        var showDoc = new ShowDocServiceImpl();
        DocView a = endpoint("GET", "/users", "team");
        DocView b = endpoint("POST", "/users", "team");
        DocView c = endpoint("POST", "/users", "other");
        assertTrue(api.checkBatch(getProject(), List.of(a, b)));
        assertTrue(showDoc.checkBatch(getProject(), List.of(a, c)));
        assertFalse(showDoc.checkBatch(getProject(), List.of(a, b)));
        var previous = TestDialogManager.setTestDialog(message -> Messages.OK);
        try {
            api.upload(getProject(), List.of(a, b, c));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(0, reads.get());
            assertEquals(0, calls.get());
        } finally {
            TestDialogManager.setTestDialog(previous);
        }
    }

    public void testCompletedBatchPublishesOneSummaryAndDoesNotExposeDestination() {
        var notifications = new CopyOnWriteArrayList<Notification>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override public void notify(Notification event) {
                if ("doc-view.NotificationGroup".equals(event.getGroupId())) notifications.add(event);
            }
        });
        var previous = TestDialogManager.setTestDialog(message -> Messages.OK);
        try {
            new YApiServiceImpl().upload(getProject(), List.of(endpoint("GET", "/users", "test"),
                    endpoint("GET", "/items", "test")));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(2, saves.size());
            assertEquals(1, notifications.size());
            var summary = notifications.getFirst();
            assertTrue(summary.getContent().contains("2"));
            assertFalse(summary.getContent().contains("127.0.0.1"));
            assertFalse(summary.getContent().contains("fixture-only"));
            assertEquals(1, summary.getActions().size());
        } finally {
            TestDialogManager.setTestDialog(previous);
            notifications.forEach(Notification::expire);
        }
    }

    public void testBatchCanOnlyRetryExplicitFailuresAndDoesNotReplayWrites() throws Exception {
        var docs = List.of(endpoint("GET", "/ok", "test"), endpoint("POST", "/denied", "test"),
                endpoint("GET", "/unknown", "test"), endpoint("POST", "/dropped", "test"));
        UploadTarget target = UploadTarget.capture(getProject(), UploadPlatform.YAPI);
        var report = runBatch(docs, target);
        assertEquals(List.of(UploadResult.Status.SUCCESS, UploadResult.Status.FAILED,
                UploadResult.Status.UNCERTAIN, UploadResult.Status.UNCERTAIN),
                report.rows().stream().map(row -> row.result().status()).toList());
        assertTrue(report.rows().getFirst().result().link().endsWith("/project/7/interface/api/cat_3"));
        assertTrue(report.rows().stream().skip(1).allMatch(item -> item.result().link() == null));
        assertFalse(report.toString().contains("sensitive-marker"));
        assertFalse(report.toString().contains("fixture-only"));
        assertFalse(report.summary().contains("127.0.0.1"));
        assertEquals(4L, report.rows().stream().map(UploadReport.Entry::title).distinct().count());
        assertEquals(4, saves.size());
        assertEquals(1, report.failedDocuments(docs).size());
        assertSame(docs.get(1), report.failedDocuments(docs).getFirst());
        runBatch(report.failedDocuments(docs), target);
        assertEquals(5, saves.size());
        assertEquals("/denied", saves.getLast().get("path").getAsString());
    }

    public void testChangedTargetSkipsAllRemainingMembersBeforeReadingCredentials() throws Exception {
        var docs = List.of(endpoint("GET", "/one", "a"), endpoint("GET", "/two", "b"));
        UploadTarget target = UploadTarget.capture(getProject(), UploadPlatform.YAPI);
        YApiSettings.getInstance(getProject()).setProjectId(8L);
        var report = runBatch(docs, target);
        assertEquals(2L, report.count(UploadResult.Status.SKIPPED));
        assertEquals(0, report.failedDocuments(docs).size());
        assertEquals(0, calls.get());
        assertEquals(0, reads.get());
    }

    private UploadReport runBatch(List<DocView> docs, UploadTarget target) throws Exception {
        return ApplicationManager.getApplication().executeOnPooledThread(() -> UploadReport.run(
                getProject(), new YApiServiceImpl(), docs, target, new EmptyProgressIndicator())).get(15, TimeUnit.SECONDS);
    }

    private static DocView endpoint(String verb, String path, String category) {
        DocView doc = new DocView("Example");
        doc.setDocTitle(category);
        doc.setMethod(verb);
        doc.setContentType(ContentTypeEnum.FORM);
        doc.setPath(path);
        return doc;
    }

    private void assertNames(int item, String section, String... expected) {
        var params = saves.get(item).getAsJsonArray(section);
        assertEquals(section, expected.length, params.size());
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], params.get(i).getAsJsonObject().get("name").getAsString());
        }
    }

    private void send(DocView... docs) throws Exception {
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            var target = UploadTarget.capture(getProject(), UploadPlatform.YAPI);
            for (DocView doc : docs) new YApiServiceImpl().doUpload(getProject(), doc, target);
        }).get(15, TimeUnit.SECONDS);
    }
}
