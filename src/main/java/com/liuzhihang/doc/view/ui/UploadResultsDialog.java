package com.liuzhihang.doc.view.ui;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.ColoredListCellRenderer;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.components.JBList;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.UploadReport;
import com.liuzhihang.doc.view.service.UploadResult.Status;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;

/** A short-lived result view. Only the caller owns the confirmed source documents. */
public final class UploadResultsDialog extends DialogWrapper {
    private final UploadReport report;
    private final JBList<UploadReport.Entry> list;
    private final String platform;
    private final long failures;

    public UploadResultsDialog(Project project, UploadPlatform platform, UploadReport report) {
        super(project);
        this.report = report;
        this.platform = platform.getDisplayName();
        failures = report.count(Status.FAILED);
        list = new JBList<>(report.rows().toArray(UploadReport.Entry[]::new));
        setTitle(DocViewBundle.message("upload.batch.title", this.platform));
        setCancelButtonText(DocViewBundle.message("upload.batch.close"));
        if (failures > 0) setOKButtonText(DocViewBundle.message("upload.batch.retry", failures));
        init();
    }

    @Override
    protected Action @NotNull [] createActions() {
        return failures > 0 ? super.createActions() : new Action[]{getCancelAction()};
    }

    @Override
    public JComponent getPreferredFocusedComponent() {
        return list;
    }

    @Override
    protected JComponent createCenterPanel() {
        var panel = new JPanel(new BorderLayout(0, JBUI.scale(8)));
        panel.add(new JLabel(report.summary()), BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName(getTitle());
        list.setCellRenderer(new ColoredListCellRenderer<>() {
            @Override
            protected void customizeCellRenderer(@NotNull JList<? extends UploadReport.Entry> items,
                                                 UploadReport.Entry entry, int index, boolean selected, boolean focused) {
                Status status = entry.result().status();
                String key = switch (status) {
                    case SUCCESS -> "upload.result.success";
                    case FAILED -> "upload.result.failed";
                    case UNCERTAIN -> "upload.result.uncertain";
                    case SKIPPED -> "upload.result.skipped";
                };
                append(DocViewBundle.message(key), status == Status.FAILED
                        ? SimpleTextAttributes.ERROR_ATTRIBUTES : SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
                append("   " + (index + 1) + ". " + entry.title());
            }
        });
        var scroll = new JBScrollPane(list);
        scroll.setPreferredSize(JBUI.size(480, 28 * Math.clamp(report.rows().size(), 4, 12)));
        panel.add(scroll, BorderLayout.CENTER);

        var footer = new JPanel();
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        if (report.count(Status.UNCERTAIN) > 0) {
            footer.add(new JLabel(DocViewBundle.message("upload.batch.uncertain.hint", platform)));
        }
        if (report.count(Status.SKIPPED) > 0) {
            footer.add(new JLabel(DocViewBundle.message("upload.target.changed")));
        }
        if (report.count(Status.SUCCESS) > 0) {
            var open = new JButton(DocViewBundle.message("upload.batch.open"));
            var copy = new JButton(DocViewBundle.message("upload.batch.copy"));
            var links = new JPanel(new FlowLayout(FlowLayout.LEADING, JBUI.scale(4), 0));
            links.setAlignmentX(0);
            links.add(open);
            links.add(copy);
            footer.add(links);
            list.addListSelectionListener(event -> {
                var row = list.getSelectedValue();
                boolean available = row != null && row.result().status() == Status.SUCCESS;
                open.setEnabled(available);
                copy.setEnabled(available);
            });
            open.addActionListener(event -> BrowserUtil.browse(list.getSelectedValue().result().link()));
            copy.addActionListener(event -> CopyPasteManager.getInstance().setContents(
                    new StringSelection(list.getSelectedValue().result().link())));
        }
        list.setSelectedIndex(0);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }
}
