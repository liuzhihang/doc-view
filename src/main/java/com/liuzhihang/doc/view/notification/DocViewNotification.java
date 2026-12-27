package com.liuzhihang.doc.view.notification;

import com.intellij.notification.*;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.UploadReport;
import com.liuzhihang.doc.view.ui.UploadResultsDialog;
import icons.DocViewIcons;
import org.jetbrains.annotations.NotNull;

import java.awt.*;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.StringSelection;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;

/**
 * 进行消息通知工具类
 * <p>
 * https://plugins.jetbrains.com/docs/intellij/notifications.html?from=jetbrains.org
 *
 * @author liuzhihang
 * @date 2020/2/28 18:52
 */
public class DocViewNotification {

    private static final String NOTIFICATION_GROUP_ID = "doc-view.NotificationGroup";

    private static NotificationGroup notificationGroup() {
        return NotificationGroupManager.getInstance().getNotificationGroup(NOTIFICATION_GROUP_ID);
    }

    public static void notifyWarn(Project project, String message) {

        notificationGroup().createNotification(message, NotificationType.WARNING).notify(project);
    }

    public static void notifyInfo(Project project, String message) {

        notificationGroup().createNotification(message, NotificationType.INFORMATION).notify(project);
    }

    public static void notifyError(Project project, String message) {

        notificationGroup().createNotification(message, NotificationType.ERROR).notify(project);
    }

    /** The action may outlive its project. Callers capture only the small immutable data needed by the action. */
    public static void notifyWithAction(Project project, String message, NotificationType type,
                                        String label, Consumer<Project> action) {
        var owner = new WeakReference<>(project);
        notificationGroup().createNotification(message, type)
                .addAction(NotificationAction.createSimple(label, () -> {
                    var current = owner.get();
                    if (current != null && !current.isDisposed()) action.accept(current);
                }))
                .notify(project);
    }

    /**
     * @param project
     * @param docPlatform 接口平台名称
     * @param link        打开地址
     */
    public static void uploadSuccess(Project project, String docPlatform, String link) {

        String info = DocViewBundle.message("notify.upload.success.info", docPlatform);
        String linkText = DocViewBundle.message("notify.upload.success.link.text");
        String copy = DocViewBundle.message("notify.upload.success.link.copy");

        notificationGroup()
                .createNotification(DocViewBundle.message("title"), info, NotificationType.INFORMATION)
                .setIcon(DocViewIcons.DOC_VIEW)
                .addAction(new BrowseNotificationAction(linkText, link))
                .addAction(new NotificationAction(copy) {
                    @Override
                    public void actionPerformed(@NotNull AnActionEvent e, @NotNull Notification notification) {
                        notification.expire();
                        Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
                        StringSelection selection = new StringSelection(link);
                        clipboard.setContents(selection, selection);
                    }
                })
                .notify(project);
    }

    public static void batchReceipt(Project project, UploadPlatform platform, UploadReport report) {
        var owner = new WeakReference<>(project);
        String title = DocViewBundle.message(report.cancelled() ? "upload.receipt.cancelled" : "upload.batch.title",
                platform.getDisplayName());
        notificationGroup().createNotification(title, report.summary(), NotificationType.INFORMATION)
                .addAction(NotificationAction.createSimple(DocViewBundle.message("upload.batch.details"), () -> {
                    var current = owner.get();
                    if (current != null && !current.isDisposed()) {
                        new UploadResultsDialog(current, platform, report, false).show();
                    }
                }))
                .notify(project);
    }
}
