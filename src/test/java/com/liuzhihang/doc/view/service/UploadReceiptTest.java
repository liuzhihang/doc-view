package com.liuzhihang.doc.view.service;

import com.intellij.notification.Notification;
import com.intellij.notification.Notifications;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.ui.TestDialogManager;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.UploadPlatform;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public final class UploadReceiptTest extends LightJavaCodeInsightFixtureTestCase {
    private final List<Notification> notices = new CopyOnWriteArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();

    private void upload(int count, int answer, String stage) {
        getProject().getMessageBus().connect(getTestRootDisposable()).subscribe(Notifications.TOPIC, new Notifications() {
            @Override public void notify(Notification event) {
                if ("doc-view.NotificationGroup".equals(event.getGroupId())) notices.add(event);
            }
        });
        DocViewUploadService service = new DocViewUploadService() {
            @Override public UploadPlatform platform() { return UploadPlatform.YAPI; }
            @Override public boolean checkSettings(Project project) {
                if (stage.equals("settings")) throw new ProcessCanceledException();
                return true;
            }
            @Override public UploadResult doUpload(Project project, DocView document, UploadTarget target) {
                if (calls.incrementAndGet() == 2 || count == 1) {
                    if (stage.equals("before")) return UploadResult.failure(new ProcessCanceledException(), false);
                    if (stage.equals("during")) return UploadResult.failure(new ProcessCanceledException(), true);
                    ProgressManager.getInstance().getProgressIndicator().cancel();
                }
                return UploadResult.success("https://example.test/private");
            }
        };
        var previous = TestDialogManager.setTestDialog(message -> answer);
        try {
            service.upload(getProject(), List.of(new DocView("first"), new DocView("second"),
                    new DocView("third")).subList(0, count));
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
        } finally {
            TestDialogManager.setTestDialog(previous);
            notices.forEach(Notification::expire);
        }
    }

    private void checkReceipt(int success, int uncertain, int skipped) {
        assertEquals(1, notices.size());
        var notice = notices.getFirst();
        assertEquals(DocViewBundle.message("upload.batch.summary", success, 0, uncertain, skipped), notice.getContent());
        assertEquals(1, notice.getActions().size());
        assertEquals(DocViewBundle.message("upload.receipt.cancelled", UploadPlatform.YAPI.getDisplayName()), notice.getTitle());
    }

    public void testCancellationDuringSettings() {
        upload(3, Messages.OK, "settings");
        assertEquals(0, calls.get());
        checkReceipt(0, 0, 3);
    }

    public void testCancellationBeforeWriting() {
        upload(3, Messages.OK, "before");
        assertEquals(2, calls.get());
        checkReceipt(1, 0, 2);
    }

    public void testInFlightWriteNeedsVerification() {
        upload(3, Messages.OK, "during");
        assertEquals(2, calls.get());
        checkReceipt(1, 1, 1);
    }

    public void testCancellationWithLastResult() {
        upload(2, Messages.OK, "after");
        assertEquals(2, calls.get());
        checkReceipt(2, 0, 0);
    }

    public void testSingleCancellationStaysSilent() {
        upload(1, Messages.OK, "after");
        assertEquals(1, calls.get());
        assertEmpty(notices);
    }

    public void testConfirmationDeclined() {
        upload(3, Messages.CANCEL, "after");
        assertEquals(0, calls.get());
        assertEmpty(notices);
    }
}
