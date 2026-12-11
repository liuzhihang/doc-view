package com.liuzhihang.doc.view.action.upload;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.liuzhihang.doc.view.action.AbstractAction;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.service.DocViewService;
import com.liuzhihang.doc.view.service.DocViewUploadService;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * @author liuzhihang
 * @date 2021/10/23 23:13
 */
public abstract class AbstractUploadAction extends AbstractAction {

    /**
     * @see AnAction#actionPerformed(AnActionEvent)
     */
    public void actionPerformed(@NotNull AnActionEvent e) {
        ActionContext context = actionContext(e);
        if (context == null) {
            return;
        }

        Project project = context.project();
        PsiClass targetClass = context.targetClass();
        PsiMethod targetMethod = context.targetMethod();
        prepareAndUpload(project, indicator -> {
            if (!targetClass.isValid() || targetMethod != null && !targetMethod.isValid()) {
                throw new ProcessCanceledException();
            }
            return DocViewService.getInstance(project, targetClass).buildDoc(targetClass, targetMethod);
        }, uploadService());

    }

    /** Builds PSI-backed documents in one cancellable read task before starting the upload task. */
    protected final void prepareAndUpload(Project project,
                                          DocViewBackgroundTasks.ReadTask<List<DocView>> prepare,
                                          DocViewUploadService docViewUploadService) {
        if (project == null || project.isDisposed() || docViewUploadService == null) {
            return;
        }
        DocViewBackgroundTasks.runReadTask(
                project,
                DocViewBundle.message("task.docview.upload"),
                true,
                indicator -> prepareDocuments(project, prepare, indicator),
                docViewList -> {
                    if (!project.isDisposed()) {
                        docViewUploadService.upload(project, docViewList);
                    }
                },
                throwable -> {
                    if (!project.isDisposed()) {
                        DocViewNotification.notifyError(project, throwable.getMessage());
                    }
                }
        );
    }

    private List<DocView> prepareDocuments(Project project,
                                           DocViewBackgroundTasks.ReadTask<List<DocView>> prepare,
                                           ProgressIndicator indicator) {
        indicator.checkCanceled();
        if (project.isDisposed()) {
            throw new ProcessCanceledException();
        }
        List<DocView> docViewList = prepare.compute(indicator);
        indicator.checkCanceled();
        if (project.isDisposed()) {
            throw new ProcessCanceledException();
        }
        for (DocView docView : docViewList) {
            indicator.checkCanceled();
            PsiClass psiClass = docView.getPsiClass();
            PsiMethod psiMethod = docView.getPsiMethod();
            if (psiClass != null && (!psiClass.isValid() || psiClass.getProject() != project)
                    || psiMethod != null && (!psiMethod.isValid() || psiMethod.getProject() != project)) {
                throw new ProcessCanceledException();
            }
        }
        return docViewList;
    }

    /**
     * 具体上传服务
     */
    protected abstract DocViewUploadService uploadService();

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

}
