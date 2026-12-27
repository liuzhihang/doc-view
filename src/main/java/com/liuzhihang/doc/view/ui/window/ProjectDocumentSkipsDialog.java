package com.liuzhihang.doc.view.ui.window;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.util.ui.JBUI;
import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips;
import org.jetbrains.annotations.NotNull;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JTextArea;

import static com.liuzhihang.doc.view.DocViewBundle.message;

/** Read-only details from the scan that created the review or notification. */
public final class ProjectDocumentSkipsDialog extends DialogWrapper {
    private final JTextArea details;

    public static void show(Project project, ProjectDocumentSkips skipped) {
        if (!project.isDisposed() && skipped.count() > 0) {
            new ProjectDocumentSkipsDialog(project, skipped).show();
        }
    }

    private ProjectDocumentSkipsDialog(Project project, ProjectDocumentSkips skipped) {
        super(project);
        setTitle(message("project.skips.title"));
        setCancelButtonText(message("project.review.close"));
        details = details(skipped);
        init();
    }

    @Override
    protected Action @NotNull [] createActions() {
        return new Action[]{getCancelAction()};
    }

    @Override
    public JComponent getPreferredFocusedComponent() {
        return details;
    }

    @Override
    protected JComponent createCenterPanel() {
        return new JBScrollPane(details);
    }

    static JTextArea details(ProjectDocumentSkips skipped) {
        int shown = skipped.items().size();
        StringBuilder body = new StringBuilder(shown < skipped.count()
                ? message("project.skips.limited", shown, skipped.count())
                : message("project.review.skipped", skipped.count()));
        int number = 0;
        for (var item : skipped.items()) {
            body.append("\n\n").append(++number).append(". ");
            if (item.module() != null) body.append('[').append(item.module()).append("] ");
            if (item.className() != null) body.append(item.className());
            if (item.method() != null) body.append('#').append(item.method());
            body.append('\n').append(switch (item.reason()) {
                case SOURCE -> message("project.skips.source");
                case CLASS_NAME -> message("project.skips.class");
                case PARAMETERS -> message("project.skips.parameters");
                case IDENTITY -> message("project.skips.identity");
            });
            if (item.path() != null) body.append('\n').append(item.path());
            if (item.line() != null) body.append(':').append(item.line());
        }
        var area = new JTextArea(body.toString(), Math.min(18, 2 + shown * 4), 52);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBorder(JBUI.Borders.empty(8));
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName(message("project.skips.title"));
        return area;
    }
}
