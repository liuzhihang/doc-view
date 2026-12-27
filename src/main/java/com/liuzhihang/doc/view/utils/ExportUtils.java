package com.liuzhihang.doc.view.utils;

import com.intellij.ide.actions.RevealFileAction;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.fileChooser.FileChooser;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.dto.DocViewData;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * @author liuzhihang
 * @date 2020/11/15 14:58
 */
public class ExportUtils {

    public static void exportMarkdown(Project project, JComponent preview, String fileName, String markdownText) {
        var file = new BatchMarkdownExportFile(BatchMarkdownExportFile.base(fileName) + ".md", markdownText);
        chooseDirectory(project, preview, List.of(file));
    }

    public static void batchExportMarkdown(Project project, @Nullable JComponent preview, String className,
                                           Supplier<List<DocView>> docViewSupplier) {
        boolean merge = Boolean.TRUE.equals(Settings.getInstance(project).getMergeExport());
        prepare(project, preview, className, docViewSupplier, merge);
    }

    public static void exportMergedMarkdown(Project project, Supplier<List<DocView>> docViewSupplier) {
        prepare(project, null, "DocView", docViewSupplier, true);
    }

    private static void prepare(Project project, JComponent preview, String className,
                                Supplier<List<DocView>> documents, boolean merge) {
        new Task.Backgroundable(project, DocViewBundle.message("task.docview.export.prepare"), true) {
            private List<BatchMarkdownExportFile> files;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                files = ReadAction.computeBlocking(() -> {
                    indicator.checkCanceled();
                    if (project.isDisposed()) throw new ProcessCanceledException();
                    return renderBatch(project, className, documents.get(), merge, indicator);
                });
            }

            @Override
            public void onSuccess() {
                chooseDirectory(project, preview, files);
            }

            @Override
            public void onCancel() {
                if (!project.isDisposed()) DocViewNotification.notifyInfo(project, DocViewBundle.message("export.cancelled"));
            }

            @Override
            public void onThrowable(@NotNull Throwable error) {
                if (!project.isDisposed()) DocViewNotification.notifyError(project, DocViewBundle.message("notify.export.fail"));
            }
        }.queue();
    }

    private static void chooseDirectory(Project project, JComponent preview, List<BatchMarkdownExportFile> files) {
        if (project.isDisposed()) return;
        if (files.isEmpty()) {
            DocViewNotification.notifyInfo(project, DocViewBundle.message("notify.export.batch.empty"));
            return;
        }
        var descriptor = FileChooserDescriptorFactory.createSingleFolderDescriptor();
        descriptor.setForcedToUseIdeaFileChooser(true);
        VirtualFile chooser = FileChooser.chooseFile(descriptor, preview, project, null);
        DialogUtil.restorePreviewFocus(project, preview);
        if (chooser == null || project.isDisposed()) return;
        Path directory = chooser.toNioPath();
        DocViewBackgroundTasks.runTask(project, DocViewBundle.message("task.docview.export"), true, indicator -> {
            var result = BatchMarkdownExportWriter.write(directory, files, () -> {
                indicator.checkCanceled();
                if (project.isDisposed()) throw new ProcessCanceledException();
            }, names -> {
                var confirmed = new AtomicBoolean();
                ApplicationManager.getApplication().invokeAndWait(() -> {
                    if (!project.isDisposed() && !indicator.isCanceled()) {
                        confirmed.set(DialogUtil.confirmOverwrite(project, preview, directory, names));
                        DialogUtil.restorePreviewFocus(project, preview);
                    }
                });
                return confirmed.get();
            });
            if (project.isDisposed()) return;
            try {
                UnsavedDocumentOutputs.refreshWritten(directory, result.names().subList(0, result.written()));
            } catch (ProcessCanceledException ignored) {
                // A late cancellation does not undo completed file replacements.
            }
            DocViewBackgroundTasks.invokeLater(project, () -> report(project, directory, result));
        }, throwable -> DocViewNotification.notifyError(project, DocViewBundle.message("notify.export.fail")));
    }

    private static void report(Project project, Path directory, BatchMarkdownExportWriter.Result result) {
        boolean failed = result.failureIndex() >= 0;
        String title = DocViewBundle.message(result.unsaved() ? "export.unsaved.title" : failed ? "notify.export.fail"
                : result.cancelled() ? "export.cancelled" : "notify.export.success");
        String counts = DocViewBundle.message("export.counts", result.written(), failed ? 1 : 0, result.skipped());
        var notification = NotificationGroupManager.getInstance().getNotificationGroup("doc-view.NotificationGroup")
                .createNotification(title, counts, failed ? NotificationType.ERROR : NotificationType.INFORMATION);
        notification.addAction(NotificationAction.createSimple(DocViewBundle.message("export.details"), () -> {
            if (!project.isDisposed()) DialogUtil.showExportResult(project, directory, counts, result);
        }));
        if (RevealFileAction.isDirectoryOpenSupported()) {
            notification.addAction(NotificationAction.createSimple(DocViewBundle.message("export.open.directory"),
                    () -> RevealFileAction.openDirectory(directory)));
        }
        notification.notify(project);
    }

    static List<BatchMarkdownExportFile> renderBatch(Project project, String className, List<DocView> docViews,
                                                     boolean merge, ProgressIndicator indicator) {
        if (docViews.isEmpty()) return List.of();
        if (merge) {
            StringBuilder combined = new StringBuilder();
            for (DocView docView : docViews) {
                indicator.checkCanceled();
                combined.append(DocViewData.markdownText(project, docView));
            }
            return List.of(new BatchMarkdownExportFile(BatchMarkdownExportFile.base(className) + ".md", combined.toString()));
        }

        record Page(int index, String base, String identity, String markdown) {}
        var pages = new ArrayList<Page>();
        var used = new HashSet<String>();
        for (DocView doc : docViews) {
            indicator.checkCanceled();
            String base = BatchMarkdownExportFile.base(doc.getName());
            used.add(BatchMarkdownExportFile.key(base));
            String identity = Objects.toString(doc.getApiIdentity(), doc.getMethod() + " " + doc.getPath());
            pages.add(new Page(pages.size(), base, identity, DocViewData.markdownText(project, doc)));
        }

        // Reserve every natural title first, so "Users (2)" is never taken by a duplicate of "Users".
        pages.sort(Comparator.comparing(Page::identity).thenComparing(Page::base).thenComparing(Page::markdown));
        var numbers = new HashMap<String, Integer>();
        var files = new BatchMarkdownExportFile[pages.size()];
        for (var page : pages) {
            indicator.checkCanceled();
            String key = BatchMarkdownExportFile.key(page.base());
            int number = numbers.getOrDefault(key, 0);
            String name = page.base();
            if (number > 0) {
                do {
                    name = page.base() + " (" + (++number) + ")";
                } while (!used.add(BatchMarkdownExportFile.key(name)));
            }
            numbers.put(key, Math.max(1, number));
            files[page.index()] = new BatchMarkdownExportFile(name + ".md", page.markdown());
        }
        return List.of(files);
    }
}
