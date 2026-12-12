package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.options.ConfigurationException;

import javax.swing.JComponent;
import javax.swing.JTextField;

final class SettingsValidation {

    private SettingsValidation() {
    }

    static ConfigurationException invalidNumber(JTextField field, String message) {
        field.selectAll();
        // Wait for the settings dialog to lay out the validation message before scrolling the row.
        ApplicationManager.getApplication().invokeLater(() -> {
            if (!field.isShowing()) return;
            if (field.getParent() instanceof JComponent row) row.scrollRectToVisible(field.getBounds());
            field.requestFocusInWindow();
        }, ModalityState.current());
        return new ConfigurationException(message);
    }
}
