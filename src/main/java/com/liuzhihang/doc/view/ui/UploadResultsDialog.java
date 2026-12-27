package com.liuzhihang.doc.view.ui;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.ide.CopyPasteManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.ColoredListCellRenderer;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBList;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.Alarm;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.update.UiNotifyConnector;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.UploadReport;
import com.liuzhihang.doc.view.service.UploadResult.Status;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;
import java.util.List;
import java.util.stream.Collectors;

/** A short-lived result view. Only the caller owns the confirmed source documents. */
public final class UploadResultsDialog extends DialogWrapper {
    private final UploadReport report;
    private final JBList<UploadReport.Entry> list;
    private final String platform;
    private final long failures;
    private final JLabel copyFeedback = new JLabel();
    private final Alarm clearFeedback = new Alarm(Alarm.ThreadToUse.SWING_THREAD, getDisposable());

    public UploadResultsDialog(Project project, UploadPlatform platform, UploadReport report, boolean allowRetry) {
        super(project);
        this.report = report;
        this.platform = platform.getDisplayName();
        failures = allowRetry && !report.cancelled() ? report.count(Status.FAILED) : 0;
        list = new JBList<>(report.rows().toArray(UploadReport.Entry[]::new));
        setTitle(DocViewBundle.message(report.cancelled() ? "upload.receipt.cancelled" : "upload.batch.title", this.platform));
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
        List<UploadReport.Entry> issues = report.rows().stream().filter(UploadReport.Entry::issue).toList();
        var header = new JPanel(new BorderLayout(0, JBUI.scale(6)));
        var summary = new JPanel(new BorderLayout(JBUI.scale(10), 0));
        summary.add(new JLabel(report.summary()), BorderLayout.CENTER);
        summary.add(copyFeedback, BorderLayout.EAST);
        header.add(summary, BorderLayout.NORTH);
        if (!issues.isEmpty()) header.add(issueActions(issues), BorderLayout.CENTER);
        panel.add(header, BorderLayout.NORTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.getAccessibleContext().setAccessibleName(getTitle());
        list.setCellRenderer(new ColoredListCellRenderer<>() {
            @Override
            protected void customizeCellRenderer(@NotNull JList<? extends UploadReport.Entry> items,
                                                 UploadReport.Entry entry, int index, boolean selected, boolean focused) {
                Status status = entry.result().status();
                String label = statusText(status);
                append(label, status == Status.FAILED
                        ? SimpleTextAttributes.ERROR_ATTRIBUTES : SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES);
                append("   " + entry.number() + ". " + entry.title());
                getAccessibleContext().setAccessibleName(entry.number() + ". " + label + " " + entry.title());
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
        if (!report.cancelled() && report.count(Status.SKIPPED) > 0) {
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
            copy.addActionListener(event -> copyText(list.getSelectedValue().result().link()));
        }
        list.setSelectedIndex(issues.isEmpty() ? 0 : issues.getFirst().number() - 1);
        UiNotifyConnector.doWhenFirstShown(list, () -> list.ensureIndexIsVisible(list.getSelectedIndex()), getDisposable());
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private void copyText(String text) {
        CopyPasteManager.getInstance().setContents(new StringSelection(text));
        copyFeedback.setText(DocViewBundle.message("upload.receipt.copied"));
        clearFeedback.cancelAllRequests();
        clearFeedback.addRequest(() -> copyFeedback.setText(""), 2000);
    }

    private JPanel issueActions(List<UploadReport.Entry> issues) {
        var panel = new JPanel(new BorderLayout(JBUI.scale(12), 0));
        var filter = new JBCheckBox(DocViewBundle.message("upload.receipt.filter", issues.size()));
        var copy = new JButton(DocViewBundle.message("upload.receipt.copy"));
        filter.addActionListener(event -> {
            var selected = list.getSelectedValue();
            var rows = filter.isSelected() ? issues : report.rows();
            list.setListData(rows.toArray(UploadReport.Entry[]::new));
            list.setSelectedValue(selected != null && selected.issue() ? selected : issues.getFirst(), true);
        });
        copy.addActionListener(event -> {
            String text = issues.stream().map(row -> row.number() + ". " + statusText(row.result().status()))
                    .collect(Collectors.joining("\n"));
            copyText(text);
        });
        panel.add(filter, BorderLayout.WEST);
        panel.add(copy, BorderLayout.EAST);
        return panel;
    }

    private static String statusText(Status status) {
        return switch (status) {
            case SUCCESS -> DocViewBundle.message("upload.result.success");
            case FAILED -> DocViewBundle.message("upload.result.failed");
            case UNCERTAIN -> DocViewBundle.message("upload.result.uncertain");
            case SKIPPED -> DocViewBundle.message("upload.result.skipped");
        };
    }
}
