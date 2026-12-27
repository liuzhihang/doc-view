package com.liuzhihang.doc.view.action.toolbar.window;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationType;
import com.intellij.notification.Notifications;
import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.FileEditorManagerListener;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.project.DumbService;
import com.intellij.testFramework.DumbModeTestUtils;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.testFramework.IndexingTestUtil;
import com.intellij.testFramework.PlatformTestUtil;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.service.export.ProjectDocumentConflictException;
import com.liuzhihang.doc.view.testsupport.LocalProjectJavaSources;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class ProjectDocumentExportActionTest extends LightJavaCodeInsightFixtureTestCase {

    private LocalProjectJavaSources sources;
    private Boolean originalIncludeNormalInterface;

    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_21;
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        sources = new LocalProjectJavaSources(getProject(), getModule());
        clearExportOutput();
        sources.installApiAnnotationStubs();
        originalIncludeNormalInterface = Settings.getInstance(getProject()).getIncludeNormalInterface();
        Settings.getInstance(getProject()).setIncludeNormalInterface(false);
    }

    private void addLocalController() throws Exception {
        sources.addClass("projectdocs/action/ProjectController.java", """
                package projectdocs.action;

                @org.springframework.web.bind.annotation.RestController
                public class ProjectController {
                    @org.springframework.web.bind.annotation.GetMapping("/action-export")
                    public String find(@org.springframework.web.bind.annotation.RequestParam("id") String id) {
                        return id;
                    }
                }
                """);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            Settings.getInstance(getProject()).setIncludeNormalInterface(originalIncludeNormalInterface);
        } finally {
            try {
                clearExportOutput();
            } finally {
                try {
                    if (sources != null) {
                        sources.cleanup();
                    }
                } finally {
                    super.tearDown();
                }
            }
        }
    }

    private void clearExportOutput() throws Exception {
        Path projectRoot = Path.of(getProject().getBasePath());
        Path output = projectRoot.resolve("docs/doc-view");
        if (Files.exists(output)) {
            try (var paths = Files.walk(output)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
        Path docs = output.getParent();
        if (Files.isDirectory(docs)) {
            try (var children = Files.list(docs)) {
                if (children.findAny().isEmpty()) {
                    Files.deleteIfExists(docs);
                }
            }
        }
        VirtualFile root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(projectRoot);
        if (root != null) {
            root.refresh(false, true, null);
        }
    }

    public void testActionPublishesProjectSnapshotAfterBackgroundScan() throws Exception {
        addLocalController();
        ProjectDocumentExportAction action = new ProjectDocumentExportAction();
        AnActionEvent event = event(action);
        VirtualFile projectRoot = LocalFileSystem.getInstance()
                .findFileByNioFile(Path.of(getProject().getBasePath()));
        assertNotNull("The action fixture must have a local project root", projectRoot);
        assertNull("The output directory must be absent before the first export",
                projectRoot.findChild("docs"));
        action.update(event);
        assertTrue("The action is available when the project index is ready",
                event.getPresentation().isEnabledAndVisible());

        var notice = nextNotice();
        ApplicationManager.getApplication().invokeAndWait(() -> action.actionPerformed(event));

        Path index = Path.of(getProject().getBasePath()).resolve("docs/doc-view/index.json");
        var published = PlatformTestUtil.waitForFuture(notice, 30_000);
        assertEquals(published.getContent(), NotificationType.INFORMATION, published.getType());
        assertTrue(published.getContent(), Files.exists(index));
        assertTrue("Zero skipped methods need no detail action", published.getActions().isEmpty());
        String indexText = Files.readString(index.resolveSibling("index.md"));
        assertTrue(indexText.contains("### `projectdocs.action.ProjectController`"));
        assertTrue(indexText.contains("`find("));
        assertTrue(indexText.contains("[Document](apis/ProjectController-find-"));
        Path pages = index.getParent().resolve("apis");
        try (var files = Files.list(pages)) {
            assertEquals(1L, files.filter(path -> path.getFileName().toString().endsWith(".md")).count());
        }
        assertTrue("The action must refresh its new output into the project VFS without a project-wide refresh",
                awaitProjectDocumentVfs(projectRoot));
    }

    public void testUpdatedIndexDocumentIsCurrentWhenSuccessIsReported() throws Exception {
        addLocalController();
        Path index = sources.projectRoot().resolve("docs/doc-view/index.md");
        var first = nextNotice();
        ProjectDocumentExportAction.generateProject(getProject());
        assertEquals(NotificationType.INFORMATION, PlatformTestUtil.waitForFuture(first, 30_000).getType());
        var file = LocalFileSystem.getInstance().findFileByNioFile(index);
        assertNotNull(file);
        var document = FileDocumentManager.getInstance().getDocument(file);
        assertNotNull(document);
        assertFalse(document.getText().contains("anotherEndpoint"));

        sources.addClass("projectdocs/action/AnotherController.java", """
                package projectdocs.action;
                @org.springframework.web.bind.annotation.RestController
                public class AnotherController {
                    @org.springframework.web.bind.annotation.GetMapping("/second-export")
                    public void anotherEndpoint() {}
                }
                """);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var updated = nextNotice();
        ProjectDocumentExportAction.generateProject(getProject());
        assertEquals(NotificationType.INFORMATION, PlatformTestUtil.waitForFuture(updated, 30_000).getType());
        String onDisk = Files.readString(index);
        assertTrue(onDisk.contains("anotherEndpoint"));
        assertEquals(onDisk, document.getText());
    }

    public void testSkippedMethodsAreActionableForEmptyAndNonEmptyGeneration() throws Exception {
        myFixture.addClass("""
                package external;
                @org.springframework.web.bind.annotation.RestController
                public class OutsideController {
                    @org.springframework.web.bind.annotation.GetMapping("/outside")
                    public String externalMethod() { return "internal value"; }
                }
                """);
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        for (boolean includeLocal : List.of(false, true)) {
            if (includeLocal) addLocalController();
            var notice = nextNotice();
            ProjectDocumentExportAction.generateProject(getProject());
            var result = PlatformTestUtil.waitForFuture(notice, 30_000);
            assertEquals(result.getContent(), NotificationType.INFORMATION, result.getType());
            assertEquals(result.getContent(), 1, result.getActions().size());
            assertEquals(DocViewBundle.message("project.skips.view"),
                    result.getActions().getFirst().getTemplatePresentation().getText());
            String index = Files.readString(sources.projectRoot().resolve("docs/doc-view/index.json"));
            assertEquals(includeLocal, index.contains("projectdocs.action.ProjectController"));
            assertFalse(index.contains("externalMethod"));
            assertFalse(result.getContent().contains("internal value"));
        }
    }

    public void testDirectConflictAndReviewUseSafeExplicitFileActions() throws Exception {
        IndexingTestUtil.waitUntilIndexesAreReady(getProject());
        var file = sources.projectRoot().resolve("docs/doc-view/index.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "private note");
        var direct = nextNotice();
        ProjectDocumentExportAction.generateProject(getProject());
        var warning = PlatformTestUtil.waitForFuture(direct, 30_000);
        assertEquals(NotificationType.WARNING, warning.getType());
        assertTrue(warning.getContent(), warning.getContent().contains("docs/doc-view/index.md"));
        assertEquals(1, warning.getActions().size());
        assertEquals(DocViewBundle.message("project.conflict.open"),
                warning.getActions().getFirst().getTemplatePresentation().getText());
        assertEquals("private note", Files.readString(file));
        assertFalse(Files.exists(file.resolveSibling("index.json")));

        // A file may be replaced between the notification and its explicit action.
        Files.delete(file);
        Files.createSymbolicLink(file, file.resolveSibling("other.md"));
        Files.writeString(file.resolveSibling("other.md"), "unrelated");
        var unavailable = nextNotice();
        ((NotificationAction) warning.getActions().getFirst()).actionPerformed(event(new ProjectDocumentExportAction()), warning);
        assertEquals(DocViewBundle.message("project.conflict.unavailable"),
                PlatformTestUtil.waitForFuture(unavailable, 30_000).getContent());
        assertEquals("unrelated", Files.readString(file.resolveSibling("other.md")));

        var review = nextNotice();
        ProjectDocumentReviewAction.reportFailure(getProject(), new ProjectDocumentConflictException(List.of(
                "docs/doc-view/index.md", "docs/doc-view/index.json", "/sensitive/path")));
        var multiple = PlatformTestUtil.waitForFuture(review, 30_000);
        assertTrue(multiple.getContent().contains(DocViewBundle.message("project.conflict.more", "docs/doc-view/index.md", 1)));
        assertEquals(DocViewBundle.message("project.conflict.choose"),
                multiple.getActions().getFirst().getTemplatePresentation().getText());
        assertFalse(multiple.getContent().contains("/sensitive/path"));
        var directory = nextNotice();
        ProjectDocumentReviewAction.reportFailure(getProject(), new ProjectDocumentConflictException(List.of(
                "docs/doc-view/apis", "docs/doc-view/.doc-view.lock", "/sensitive/path")));
        var blocked = PlatformTestUtil.waitForFuture(directory, 30_000);
        assertTrue(blocked.getContent().contains("docs/doc-view/apis"));
        assertTrue(blocked.getActions().isEmpty());
    }

    public void testInspectConflictRefreshesCleanCachedFileButPreservesDraft() throws Exception {
        var documents = FileDocumentManager.getInstance();
        var editors = FileEditorManager.getInstance(getProject());
        for (boolean draft : List.of(false, true)) {
            String relative = draft ? "docs/doc-view/index.md" : "docs/doc-view/index.json";
            Path target = sources.projectRoot().resolve(relative);
            Files.createDirectories(target.getParent());
            Files.writeString(target, "original");
            var cached = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target);
            assertNotNull(cached);
            var document = documents.getDocument(cached);
            assertNotNull(document);
            assertEquals("original", document.getText());
            var opened = new CompletableFuture<VirtualFile>();
            getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(
                    FileEditorManagerListener.FILE_EDITOR_MANAGER, new FileEditorManagerListener() {
                        @Override
                        public void fileOpened(FileEditorManager source, VirtualFile file) {
                            if (cached.equals(file)) opened.complete(file);
                        }
                    });
            try {
                if (draft) WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText("my draft"));
                else Files.writeString(target, "changed outside the IDE");
                var notice = nextNotice();
                ProjectDocumentReviewAction.reportFailure(getProject(), new ProjectDocumentConflictException(List.of(relative)));
                var warning = PlatformTestUtil.waitForFuture(notice, 10_000);
                ((NotificationAction) warning.getActions().getFirst()).actionPerformed(event(new ProjectDocumentExportAction()), warning);
                assertEquals(cached, PlatformTestUtil.waitForFuture(opened, 10_000));
                assertEquals(draft ? "my draft" : "changed outside the IDE", document.getText());
                assertEquals(draft, documents.isDocumentUnsaved(document));
                assertEquals(draft ? "original" : "changed outside the IDE", Files.readString(target));
            } finally {
                if (documents.isDocumentUnsaved(document)) {
                    WriteCommandAction.runWriteCommandAction(getProject(), () -> documents.reloadFromDisk(document));
                }
                if (editors.isFileOpen(cached)) editors.closeFile(cached);
            }
        }
    }

    public void testActionIsDisabledAndDoesNotExportDuringDumbMode() throws Exception {
        addLocalController();
        ProjectDocumentExportAction action = new ProjectDocumentExportAction();
        AnActionEvent event = event(action);
        DumbModeTestUtils.runInDumbModeSynchronously(getProject(), () -> {
            assertTrue(DumbService.getInstance(getProject()).isDumb());
            action.update(event);
            assertFalse(event.getPresentation().isEnabled());
            assertTrue(event.getPresentation().isVisible());
            action.actionPerformed(event);
        });

        Path index = Path.of(getProject().getBasePath()).resolve("docs/doc-view/index.json");
        assertFalse("Dumb Mode must not start a partial export", Files.exists(index));
    }

    private AnActionEvent event(ProjectDocumentExportAction action) {
        DataContext context = dataId -> CommonDataKeys.PROJECT.is(dataId) ? getProject() : null;
        return AnActionEvent.createFromAnAction(action, null, ActionPlaces.UNKNOWN, context);
    }

    private CompletableFuture<Notification> nextNotice() {
        var result = new CompletableFuture<Notification>();
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(
                Notifications.TOPIC, new Notifications() {
                    @Override public void notify(Notification notification) {
                        if ("doc-view.NotificationGroup".equals(notification.getGroupId())) result.complete(notification);
                    }
                });
        return result;
    }

    private static boolean awaitProjectDocumentVfs(VirtualFile projectRoot) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        Application application = ApplicationManager.getApplication();
        while (System.nanoTime() < deadline) {
            VirtualFile docs = projectRoot.findChild("docs");
            VirtualFile docView = docs == null ? null : docs.findChild("doc-view");
            VirtualFile index = docView == null ? null : docView.findChild("index.md");
            VirtualFile apis = docView == null ? null : docView.findChild("apis");
            if (index != null && index.isValid() && apis != null && apis.isValid()
                    && apis.getChildren().length == 2) {
                return true;
            }
            if (application.isDispatchThread()) {
                PlatformTestUtil.dispatchAllEventsInIdeEventQueue();
            }
            Thread.sleep(10);
        }
        return false;
    }
}
