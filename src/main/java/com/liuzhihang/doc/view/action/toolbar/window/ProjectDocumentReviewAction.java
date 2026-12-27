package com.liuzhihang.doc.view.action.toolbar.window;

import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentGenerationService;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIndexNotReadyException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview;
import com.liuzhihang.doc.view.ui.window.DocViewWindowPanel;
import com.liuzhihang.doc.view.ui.window.ProjectDocumentConflicts;
import com.liuzhihang.doc.view.ui.window.ProjectDocumentReviewDialog;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Explicitly requested project scan. Menu presentation never inspects files or PSI. */
public final class ProjectDocumentReviewAction extends AnAction {
    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void update(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        boolean available = project != null && !project.isDisposed();
        event.getPresentation().setVisible(available);
        event.getPresentation().setEnabled(available && !DumbService.isDumb(project));
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        Project project = event.getProject();
        if (project != null) review(project, null);
    }

    private static void review(Project project, @Nullable ProjectDocumentReviewDialog.State previous) {
        if (project.isDisposed()) return;
        if (DumbService.isDumb(project)) {
            reportFailure(project, new ProjectDocumentIndexNotReadyException());
            return;
        }
        String title = DocViewBundle.message("project.review.progress");
        DocViewWindowPanel.setProjectDocumentStatus(project, title);
        ProgressManager.getInstance().run(new Task.Backgroundable(project, title, true) {
            private ProjectDocumentReview result;
            private Exception failure;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    result = ProjectDocumentGenerationService.getInstance(project).review(indicator);
                } catch (ProcessCanceledException cancelled) {
                    throw cancelled;
                } catch (Exception problem) {
                    failure = problem;
                }
            }

            @Override
            public void onSuccess() {
                if (project.isDisposed()) return;
                if (failure != null) {
                    reportFailure(project, failure);
                    return;
                }
                DocViewWindowPanel.setProjectDocumentStatus(project, ProjectDocumentReviewDialog.summary(result));
                var dialog = new ProjectDocumentReviewDialog(project, result, previous);
                if (dialog.showAndGet()) {
                    ProjectDocumentExportAction.generateProject(project, result.approval());
                } else if (dialog.recheckState() != null) {
                    review(project, dialog.recheckState());
                }
            }

            @Override
            public void onCancel() {
                if (project.isDisposed()) return;
                if (failure != null) reportFailure(project, failure);
                else DocViewWindowPanel.setProjectDocumentStatus(project, DocViewBundle.message("project.review.cancelled"));
            }

            @Override
            public void onThrowable(@NotNull Throwable problem) {
                if (!project.isDisposed()) reportFailure(project, problem);
            }
        });
    }

    static void reportFailure(Project project, Throwable problem) {
        String message = ProjectDocumentReviewDialog.failureMessage(problem);
        DocViewWindowPanel.setProjectDocumentStatus(project, message);
        if (!(problem instanceof ProcessCanceledException)
                && !(problem instanceof ProjectDocumentQueryException query
                && query.code() == ProjectDocumentQueryException.Code.CANCELLED)) {
            ProjectDocumentConflicts.report(project, message, problem, NotificationType.WARNING);
        }
    }
}
