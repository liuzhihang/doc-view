package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.util.ui.UIUtil;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.UploadReport;
import com.liuzhihang.doc.view.service.UploadResult;

import javax.swing.*;
import java.awt.datatransfer.DataFlavor;
import java.util.ArrayList;
import java.util.List;

public final class UploadResultsDialogTest extends LightJavaCodeInsightFixtureTestCase {
    public void testReadOnlyReceiptNavigatesLargeBatchAndCopiesOnlyIssueNumbersAndStates() {
        var rows = new ArrayList<UploadReport.Entry>();
        for (int i = 1; i <= 200; i++) {
            UploadResult result = switch (i) {
                case 170 -> UploadResult.failure(new Exception("private"), false);
                case 180 -> UploadResult.failure(new Exception("private"), true);
                case 200 -> UploadResult.skipped();
                default -> UploadResult.success("https://example.test/private");
            };
            rows.add(new UploadReport.Entry(i, "https://example.test/?private=" + i, result));
        }
        var dialog = new UploadResultsDialog(getProject(), UploadPlatform.YAPI, new UploadReport(rows, false), false);
        try {
            var list = (JList<?>) dialog.getPreferredFocusedComponent();
            assertEquals(169, list.getSelectedIndex());
            assertEquals(1, dialog.createActions().length);
            var filter = UIUtil.findComponentOfType(center(dialog), JCheckBox.class);
            assertNotNull(filter);
            filter.doClick(0);
            assertEquals(3, list.getModel().getSize());
            assertEquals(0, list.getSelectedIndex());
            assertSame(rows.get(169), list.getSelectedValue());
            assertTrue(list.getAccessibleContext().getAccessibleChild(0).getAccessibleContext().getAccessibleName()
                    .contains(DocViewBundle.message("upload.result.failed")));
            list.setSelectedIndex(1);
            filter.doClick(0);
            assertEquals(179, list.getSelectedIndex());
            var copy = UIUtil.findComponentsOfType(center(dialog), JButton.class).stream()
                    .filter(button -> DocViewBundle.message("upload.receipt.copy").equals(button.getText()))
                    .findFirst().orElseThrow();
            copy.doClick(0);
            assertEquals("170. " + DocViewBundle.message("upload.result.failed")
                    + "\n180. " + DocViewBundle.message("upload.result.uncertain")
                    + "\n200. " + DocViewBundle.message("upload.result.skipped"),
                    CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor));
            assertCopied(dialog);
            assertEquals(179, list.getSelectedIndex());
        } finally {
            dialog.close(1);
        }
    }

    public void testAllSuccessHasLinkFeedbackButNoIssueOrRetryActions() {
        var rows = List.of(new UploadReport.Entry(1, "a", UploadResult.success("https://example.test/private")));
        var dialog = new UploadResultsDialog(getProject(), UploadPlatform.YAPI, new UploadReport(rows, false), true);
        try {
            var list = (JList<?>) dialog.getPreferredFocusedComponent();
            assertNull(UIUtil.findComponentOfType(center(dialog), JCheckBox.class));
            assertEquals(1, dialog.createActions().length);
            var link = UIUtil.findComponentsOfType(center(dialog), JButton.class).stream()
                    .filter(button -> DocViewBundle.message("upload.batch.copy").equals(button.getText()))
                    .findFirst().orElseThrow();
            link.doClick(0);
            assertEquals("https://example.test/private",
                    CopyPasteManager.getInstance().getContents(DataFlavor.stringFlavor));
            assertEquals(0, list.getSelectedIndex());
            assertCopied(dialog);
        } finally {
            dialog.close(1);
        }
    }

    public void testOnlyInitialUncancelledFailureOffersRetry() {
        var rows = List.of(new UploadReport.Entry(1, "a", UploadResult.failure(new Exception(), false)),
                new UploadReport.Entry(2, "b", UploadResult.skipped()));
        for (boolean cancelled : List.of(false, true)) {
            var dialog = new UploadResultsDialog(getProject(), UploadPlatform.YAPI, new UploadReport(rows, cancelled), true);
            try {
                assertEquals(cancelled ? 1 : 2, dialog.createActions().length);
                assertEquals(!cancelled, UIUtil.findComponentsOfType(center(dialog), JLabel.class).stream()
                        .anyMatch(label -> DocViewBundle.message("upload.target.changed").equals(label.getText())));
            } finally {
                dialog.close(1);
            }
        }
    }

    private static void assertCopied(UploadResultsDialog dialog) {
        assertTrue("Copying must give feedback in the receipt", UIUtil.findComponentsOfType(center(dialog), JLabel.class)
                .stream().anyMatch(label -> DocViewBundle.message("upload.receipt.copied").equals(label.getText())));
    }

    private static JComponent center(UploadResultsDialog dialog) {
        var scroll = SwingUtilities.getAncestorOfClass(JScrollPane.class, dialog.getPreferredFocusedComponent());
        return (JComponent) scroll.getParent();
    }
}
