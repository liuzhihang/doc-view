package com.liuzhihang.doc.view.service;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.impl.ShowDocServiceImpl;
import com.liuzhihang.doc.view.service.impl.YApiServiceImpl;
import com.liuzhihang.doc.view.service.impl.YuQueServiceImpl;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.ui.UploadResultsDialog;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.List;
import java.util.function.Function;

/**
 * 文档平台上传入口
 * @author liuzhihang
 * @date 2021/7/27 12:00
 */
public interface DocViewUploadService {

    public static final List<UploadPlatform> UPLOAD_OPTIONS = List.of(UploadPlatform.values());

    @NotNull
    static DocViewUploadService getInstance(@NotNull UploadPlatform platform) {
        return switch (platform) {
            case YAPI -> ApplicationManager.getApplication().getService(YApiServiceImpl.class);
            case SHOW_DOC -> ApplicationManager.getApplication().getService(ShowDocServiceImpl.class);
            case YUQUE -> ApplicationManager.getApplication().getService(YuQueServiceImpl.class);
        };
    }

    @NotNull UploadPlatform platform();

    /** 在读配置和发送首个请求前检查整批目标。 */
    default boolean checkBatch(@NotNull Project project, @NotNull List<DocView> documents) {
        return true;
    }

    static <T> boolean checkDistinct(Project project, List<DocView> documents, Function<DocView, T> target, String message) {
        var targets = new HashSet<T>();
        for (DocView document : documents) {
            ProgressManager.checkCanceled();
            if (project.isDisposed()) throw new ProcessCanceledException();
            if (!targets.add(target.apply(document))) {
                DocViewNotification.notifyError(project, DocViewBundle.message(message));
                return false;
            }
        }
        return true;
    }

    /** 在 EDT 确认已准备好的批次，后台只处理确认时的成员。 */
    default void upload(@NotNull Project project, @NotNull List<DocView> docViewList) {
        if (project.isDisposed() || docViewList.isEmpty()) return;
        start(this, project, List.copyOf(docViewList), UploadTarget.capture(project, platform()), false);
    }

    private static void start(DocViewUploadService service, Project project, List<DocView> documents,
                              UploadTarget target, boolean retry) {
        if (project.isDisposed() || documents.isEmpty()) return;
        if (!target.current(project)) {
            DocViewNotification.notifyWarn(project, DocViewBundle.message("upload.target.changed"));
            return;
        }
        if ((retry || documents.size() > 1) && Messages.showOkCancelDialog(project,
                DocViewBundle.message(retry ? "upload.retry.message" : "upload.confirm.message",
                        project.getName(), documents.size(), target.displayName()),
                DocViewBundle.message("upload.confirm.title"), DocViewBundle.message("upload.confirm.action"),
                Messages.getCancelButton(), Messages.getQuestionIcon()) != Messages.OK) return;
        if (project.isDisposed()) return;
        DocViewBackgroundTasks.runTask(project, DocViewBundle.message("task.docview.upload"), true, indicator -> {
            if (!target.current(project)) {
                DocViewNotification.notifyWarn(project, DocViewBundle.message("upload.target.changed"));
                return;
            }
            if (documents.size() > 1 && !service.checkBatch(project, documents)) return;
            if (!service.checkSettings(project)) return;
            UploadReport report = UploadReport.run(project, service, documents, target, indicator);
            DocViewBackgroundTasks.invokeLater(project, () -> {
                if (indicator.isCanceled()) return;
                if (documents.size() == 1) {
                    showSingle(project, target.platform(), report.rows().getFirst().result());
                } else if (report.count(UploadResult.Status.SUCCESS) == documents.size()) {
                    DocViewNotification.batchSuccess(project, target.platform(), report);
                } else if (new UploadResultsDialog(project, target.platform(), report).showAndGet()) {
                    start(service, project, report.failedDocuments(documents), target, true);
                }
            });
        }, throwable -> DocViewNotification.notifyError(project, DocViewBundle.message("notify.integration.upload.error")));
    }

    private static void showSingle(Project project, UploadPlatform platform, UploadResult result) {
        switch (result.status()) {
            case SUCCESS -> DocViewNotification.uploadSuccess(project, platform.getDisplayName(), result.link());
            case FAILED -> DocViewNotification.notifyError(project, DocViewBundle.message(switch (platform) {
                case YAPI -> "notify.yapi.upload.error";
                case SHOW_DOC -> "notify.showdoc.upload.error";
                case YUQUE -> "notify.yuque.upload.error";
            }));
            case UNCERTAIN -> DocViewNotification.notifyWarn(project,
                    DocViewBundle.message("upload.result.uncertain.hint", platform.getDisplayName()));
            case SKIPPED -> DocViewNotification.notifyWarn(project, DocViewBundle.message("upload.target.changed"));
        }
    }

    default void upload(@NotNull Project project, @NotNull DocView docView) {
        upload(project, List.of(docView));
    }

    boolean checkSettings(@NotNull Project project);

    UploadResult doUpload(@NotNull Project project, @NotNull DocView docView, @NotNull UploadTarget target);
}
