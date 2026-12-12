package com.liuzhihang.doc.view.service;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.impl.ShowDocServiceImpl;
import com.liuzhihang.doc.view.service.impl.YApiServiceImpl;
import com.liuzhihang.doc.view.service.impl.YuQueServiceImpl;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import org.jetbrains.annotations.NotNull;

import java.util.List;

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

    /** 在 EDT 确认已准备好的批次，后台只处理确认时的成员。 */
    default void upload(@NotNull Project project, @NotNull List<DocView> docViewList) {
        if (project.isDisposed() || docViewList.isEmpty()) return;
        List<DocView> documents = List.copyOf(docViewList);
        if (documents.size() > 1 && Messages.showOkCancelDialog(project,
                DocViewBundle.message("upload.confirm.message", project.getName(), documents.size(), platform().getDisplayName()),
                DocViewBundle.message("upload.confirm.title"), DocViewBundle.message("upload.confirm.action"),
                Messages.getCancelButton(), Messages.getQuestionIcon()) != Messages.OK) return;
        if (project.isDisposed()) return;

        DocViewBackgroundTasks.runTask(project, DocViewBundle.message("task.docview.upload"), true, indicator -> {
            if (project.isDisposed()) throw new ProcessCanceledException();
            if (documents.size() > 1 && !checkBatch(project, documents)) return;
            if (!checkSettings(project)) return;
            for (DocView docView : documents) {
                indicator.checkCanceled();
                if (project.isDisposed()) throw new ProcessCanceledException();
                doUpload(project, docView);
            }
        }, throwable -> DocViewNotification.notifyError(project, DocViewBundle.message("notify.integration.upload.error")));
    }

    default void upload(@NotNull Project project, @NotNull DocView docView) {
        upload(project, List.of(docView));
    }

    /**
     * 检查配置
     *
     * @param project
     * @return
     */
    boolean checkSettings(@NotNull Project project);

    /**
     * 请求上传
     *
     * @param project
     * @param docView
     */
    void doUpload(@NotNull Project project, @NotNull DocView docView);
}
