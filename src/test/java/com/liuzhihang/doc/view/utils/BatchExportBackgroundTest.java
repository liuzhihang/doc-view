package com.liuzhihang.doc.view.utils;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.psi.PsiClass;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.TemplateSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.service.impl.SpringDocViewServiceImpl;
import com.liuzhihang.doc.view.testsupport.AnnotationStubs;

import java.awt.EventQueue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class BatchExportBackgroundTest extends LightJavaCodeInsightFixtureTestCase {

    private PsiClass controller;
    private String originalSpringTemplate;
    private String originalDubboTemplate;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        AnnotationStubs.installSpringWeb(myFixture);
        controller = myFixture.addClass("""
                package batchexport;

                @org.springframework.web.bind.annotation.RestController
                public class ExportController {
                    @org.springframework.web.bind.annotation.GetMapping("/background")
                    public String background() {
                        return "ready";
                    }
                }
                """);
        TemplateSettings templates = TemplateSettings.getInstance(getProject());
        originalSpringTemplate = templates.getSpringTemplate();
        originalDubboTemplate = templates.getDubboTemplate();
        templates.setSpringTemplate("BATCH|${DocView.name}|${DocView.path}|${DocView.method}\n");
    }

    public void testDuplicateExportFileNamesNeverLeakIntoTemplateTitles() throws Exception {
        PsiClass owner = myFixture.addClass("""
                package batchexport;
                import org.springframework.web.bind.annotation.*;
                @RestController public class Names {
                    @GetMapping("/a") public void user_abcde1() {}
                    @GetMapping("/b") public void user_abcde1(long id) {}
                }
                """);
        var files = ApplicationManager.getApplication().executeOnPooledThread(() -> ReadAction.compute(() -> {
            List<DocView> docs = new SpringDocViewServiceImpl().buildDoc(owner, null);
            return ExportUtils.renderBatch(getProject(), "Names", docs, false, new EmptyProgressIndicator());
        })).get(10, TimeUnit.SECONDS);
        assertEquals(2, files.size());
        assertEquals("user_abcde1.md", files.getFirst().fileName());
        assertEquals("user_abcde1 (2).md", files.getLast().fileName());
        assertEquals("BATCH|user_abcde1|/a|GET\n", files.getFirst().markdown());
        assertEquals("BATCH|user_abcde1|/b|GET\n", files.getLast().markdown());
    }

    public void testCollisionsKeepSeparateStableFilesEvenAfterReordering() throws Exception {
        var app = ApplicationManager.getApplication();
        app.executeOnPooledThread(() -> ReadAction.computeBlocking(() -> {
            List<DocView> documents = new java.util.ArrayList<>();
            for (String title : List.of("A/B", "a_b", "A/B", "A_B (2)", "CON", "中文".repeat(120))) {
                var doc = new SpringDocViewServiceImpl().buildClassMethodDoc(
                        controller, controller.findMethodsByName("background", false)[0]);
                doc.setName(title);
                doc.setPath("/" + documents.size());
                documents.add(doc);
            }
            var indicator = new EmptyProgressIndicator();
            var files = ExportUtils.renderBatch(getProject(), "Export", documents, false, indicator);
            assertEquals(documents.size(), files.size());
            assertEquals(files.size(), files.stream().map(file -> file.fileName().toLowerCase(java.util.Locale.ROOT))
                    .distinct().count());
            for (var file : files) {
                assertFalse(file.fileName().contains("/"));
                assertFalse(file.fileName().equalsIgnoreCase("CON.md"));
                assertTrue(file.fileName().getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 255);
                assertEquals(1, file.markdown().lines().count());
            }
            var reversed = ExportUtils.renderBatch(getProject(), "Export", documents.reversed(), false, indicator);
            assertEquals(java.util.Set.copyOf(files), java.util.Set.copyOf(reversed));
            return null;
        })).get(10, TimeUnit.SECONDS);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            TemplateSettings templates = TemplateSettings.getInstance(getProject());
            templates.setSpringTemplate(originalSpringTemplate);
            templates.setDubboTemplate(originalDubboTemplate);
        } finally {
            super.tearDown();
        }
    }

    public void testBatchSnapshotRendersUnderBackgroundReadActionAndWritesAfterIt() throws Exception {
        var app = ApplicationManager.getApplication();
        List<BatchMarkdownExportFile> snapshot = app.executeOnPooledThread(() -> ReadAction.computeBlocking(() -> {
            assertFalse("PSI preparation must not run on EDT", EventQueue.isDispatchThread());
            assertTrue("PSI preparation must hold a read action", app.isReadAccessAllowed());
            DocView document = new SpringDocViewServiceImpl().buildClassMethodDoc(
                    controller, controller.findMethodsByName("background", false)[0]);
            return ExportUtils.renderBatch(getProject(), "ExportController", List.of(document), true,
                    new EmptyProgressIndicator());
        })).get(10, TimeUnit.SECONDS);

        assertEquals(1, snapshot.size());
        assertEquals("ExportController.md", snapshot.getFirst().fileName());
        assertEquals("BATCH|background|/background|GET\n", snapshot.getFirst().markdown());

        Path output = Files.createTempDirectory("doc-view-batch-background-");
        try {
            AtomicBoolean wroteOffEdtWithoutReadAction = new AtomicBoolean();
            app.executeOnPooledThread((Callable<Void>) () -> {
                wroteOffEdtWithoutReadAction.set(!EventQueue.isDispatchThread() && !app.isReadAccessAllowed());
                BatchMarkdownExportWriter.write(output, snapshot, () -> {}, names -> false);
                return null;
            }).get(10, TimeUnit.SECONDS);
            assertTrue("The write phase must consume the immutable string snapshot outside PSI read access",
                    wroteOffEdtWithoutReadAction.get());
            assertEquals("BATCH|background|/background|GET\n", Files.readString(output.resolve("ExportController.md")));
        } finally {
            try (var paths = Files.walk(output)) {
                for (Path path : paths.sorted((left, right) -> right.getNameCount() - left.getNameCount()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    public void testCancelledPreparationReportsOnceWithoutChoosingADirectory() {
        var notifications = new java.util.concurrent.CopyOnWriteArrayList<Notification>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override public void notify(Notification event) {
                if ("doc-view.NotificationGroup".equals(event.getGroupId())) notifications.add(event);
            }
        });
        try {
            ExportUtils.exportMergedMarkdown(getProject(), () -> {
                ProgressManager.getInstance().getProgressIndicator().cancel();
                ProgressManager.checkCanceled();
                return List.of();
            });
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(1, notifications.size());
            assertEquals(DocViewBundle.message("export.cancelled"), notifications.getFirst().getContent());
        } finally {
            notifications.forEach(Notification::expire);
        }
    }

    public void testCanceledBatchWriteKeepsExistingTargetBytes() throws Exception {
        Path output = Files.createTempDirectory("doc-view-batch-cancel-");
        Path target = output.resolve("ExportController.md");
        Files.writeString(target, "existing user document\n");
        EmptyProgressIndicator indicator = new EmptyProgressIndicator();
        indicator.cancel();
        try {
            var result = BatchMarkdownExportWriter.write(output,
                    List.of(new BatchMarkdownExportFile("ExportController.md", "new snapshot\n")), indicator::checkCanceled, names -> true);
            assertTrue(result.cancelled());
            assertEquals(0, result.written());
            assertEquals("existing user document\n", Files.readString(target));
        } finally {
            try (var paths = Files.walk(output)) {
                for (Path path : paths.sorted((left, right) -> right.getNameCount() - left.getNameCount()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}
