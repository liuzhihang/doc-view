package com.liuzhihang.doc.view.ui.window;

import com.intellij.notification.NotificationType;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VFileProperty;
import com.intellij.openapi.vfs.VirtualFile;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentConflictException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentPublishException;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import com.liuzhihang.doc.view.utils.FileEditorOpenSupport;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static com.liuzhihang.doc.view.DocViewBundle.message;
import static com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService.DOCUMENT_ROOT;

/** Only generated file names are actionable. A diagnostic or arbitrary path must never become a navigation target. */
public final class ProjectDocumentConflicts {
    private static final Set<String> NON_FILES = Set.of("docs", DOCUMENT_ROOT, DOCUMENT_ROOT + "/apis",
            DOCUMENT_ROOT + "/.doc-view.lock");

    private ProjectDocumentConflicts() {}

    private static List<String> locations(Throwable failure) {
        if (failure instanceof ProjectDocumentConflictException conflict) {
            return conflict.conflicts().stream()
                    .filter(path -> NON_FILES.contains(path) || ProjectDocumentIndexService.isDocumentFile(path))
                    .distinct().toList();
        }
        if (failure instanceof ProjectDocumentQueryException query && query.relativePath() != null) {
            switch (query.code()) {
                case INDEX_INVALID, INDEX_INCONSISTENT, LIMIT_EXCEEDED, IO_ERROR -> {
                    String path = DOCUMENT_ROOT + "/" + query.relativePath();
                    if (ProjectDocumentIndexService.isDocumentFile(path)) return List.of(path);
                }
            }
        }
        return List.of();
    }

    static List<String> files(Throwable failure) {
        if (failure instanceof ProjectDocumentPublishException && failure.getCause() instanceof ProjectDocumentConflictException) {
            failure = failure.getCause();
        }
        return locations(failure).stream().filter(path -> !NON_FILES.contains(path)).toList();
    }

    private static String summary(List<String> paths) {
        return paths.size() == 1 ? paths.getFirst() : message("project.conflict.more", paths.getFirst(), paths.size() - 1);
    }

    static String describe(String reason, Throwable failure, String separator) {
        var paths = locations(failure);
        return paths.isEmpty() ? reason : reason + separator + summary(paths);
    }

    public static String exportMessage(ProjectDocumentConflictException failure) {
        var paths = locations(failure);
        return message("project.export.conflict", paths.isEmpty() ? message("project.export.unknown") : summary(paths));
    }

    public static void report(Project project, String reason, Throwable failure, NotificationType type) {
        var files = files(failure);
        if (files.isEmpty()) {
            if (type == NotificationType.ERROR) DocViewNotification.notifyError(project, reason);
            else DocViewNotification.notifyWarn(project, reason);
        } else {
            DocViewNotification.notifyWithAction(project, reason, type, actionText(files),
                    owner -> inspect(owner, files));
        }
    }

    static String actionText(List<String> files) {
        return message(files.size() == 1 ? "project.conflict.open" : "project.conflict.choose");
    }

    static void inspect(Project project, List<String> files) {
        if (project.isDisposed() || files.isEmpty()) return;
        if (files.size() == 1) {
            open(project, files.getFirst());
        } else {
            JBPopupFactory.getInstance().createPopupChooserBuilder(files)
                    .setTitle(actionText(files))
                    .setItemChosenCallback(path -> open(project, path))
                    .createPopup().showCenteredInCurrentWindow(project);
        }
    }

    private static void open(Project project, String relative) {
        if (project.isDisposed()) return;
        DocViewBackgroundTasks.runTask(project, message("project.conflict.open"), true, indicator -> {
            String base = project.getBasePath();
            if (base == null || project.isDisposed()) return;
            Path root = Path.of(base);
            Path target = ProjectDocumentIndexService.resolveConflictFile(root, relative);
            var system = LocalFileSystem.getInstance();
            VirtualFile cached = system.findFileByNioFile(target);
            if (cached != null && cached.isValid() && !cached.isDirectory() && !cached.is(VFileProperty.SYMLINK)) {
                var manager = FileDocumentManager.getInstance();
                var document = manager.getCachedDocument(cached);
                // Refresh only the inspected original. Never reload a live editor draft to resolve a conflict.
                if (document == null || !manager.isDocumentUnsaved(document)) cached.refresh(false, false);
            }
            VirtualFile file = cached != null ? cached : system.refreshAndFindFileByNioFile(target);
            indicator.checkCanceled();
            Path checked = ProjectDocumentIndexService.resolveConflictFile(root, relative);
            DocViewBackgroundTasks.invokeLater(project, () -> {
                if (indicator.isCanceled()) return;
                if (file == null || !file.isValid() || file.isDirectory() || file.is(VFileProperty.SYMLINK)
                        || !base.equals(project.getBasePath()) || !checked.equals(file.toNioPath())) {
                    unavailable(project);
                    return;
                }
                try {
                    var opened = FileEditorOpenSupport.openFocused(project, file);
                    FileEditorOpenSupport.whenOpened(project, opened, () -> !indicator.isCanceled(),
                            ignored -> {}, error -> unavailable(project));
                } catch (RuntimeException failure) {
                    if (!FileEditorOpenSupport.isCancellation(failure)) unavailable(project);
                }
            });
        }, failure -> unavailable(project));
    }

    private static void unavailable(Project project) {
        DocViewNotification.notifyWarn(project, message("project.conflict.unavailable"));
    }
}
