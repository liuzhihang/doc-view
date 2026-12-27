package com.liuzhihang.doc.view.utils;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.liuzhihang.doc.view.DocViewBundle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.awt.Window;
import java.nio.file.Path;
import java.util.List;

/** A scrollable plain-text list keeps file names out of Swing HTML. */
public final class DialogUtil extends DialogWrapper {
    private final String text;
    private final boolean confirm;

    private DialogUtil(Project project, JComponent parent, String title, String text, boolean confirm) {
        super(project, parent, true, IdeModalityType.IDE);
        this.text = text;
        this.confirm = confirm;
        setTitle(title);
        if (confirm) setOKButtonText(DocViewBundle.message("export.replace"));
        init();
    }

    @Override
    protected Action @NotNull [] createActions() {
        return confirm ? super.createActions() : new Action[]{getOKAction()};
    }

    @Override
    protected JComponent createCenterPanel() {
        var area = new JBTextArea(text, 12, 56);
        area.setEditable(false);
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName(getTitle());
        return new JBScrollPane(area);
    }

    public static void restorePreviewFocus(Project project, @Nullable JComponent preview) {
        if (preview == null || project.isDisposed()) return;
        // macOS returns focus to the IDE frame when a modal dialog closes.
        DocViewBackgroundTasks.invokeLater(project, () -> {
            if (!preview.isShowing()) return;
            Window window = SwingUtilities.getWindowAncestor(preview);
            if (window == null || window.isFocused() || !ApplicationManager.getApplication().isActive()) return;
            var previous = window.getMostRecentFocusOwner();
            window.toFront();
            if (previous != null && previous.isShowing()) previous.requestFocus();
        });
    }

    static boolean confirmOverwrite(Project project, JComponent parent, Path directory, List<String> names) {
        return new DialogUtil(project, parent, DocViewBundle.message("export.replace.title", names.size()),
                directory + "\n\n" + String.join("\n", names), true).showAndGet();
    }

    static void showExportResult(Project project, Path directory, String counts, BatchMarkdownExportWriter.Result result) {
        var text = new StringBuilder(counts).append('\n').append(directory).append("\n\n");
        for (int i = 0; i < result.names().size(); i++) {
            String key = i < result.written() ? "export.written" : i != result.failureIndex() ? "export.skipped"
                    : result.unsaved() ? "export.unsaved" : "export.failed";
            text.append(DocViewBundle.message(key, result.names().get(i))).append('\n');
        }
        new DialogUtil(project, null, DocViewBundle.message("export.details"), text.toString(), false).show();
    }
}
