package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.fileChooser.FileChooserDescriptor;
import com.intellij.ide.DataManager;
import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.options.ConfigurableWithId;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.options.ex.Settings;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import com.intellij.ui.components.ActionLink;
import com.intellij.icons.AllIcons;
import com.intellij.ui.TitledSeparator;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.intellij.util.text.DateFormatUtil;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.service.skill.CodexSkillInstallService;
import com.liuzhihang.doc.view.service.skill.CodexSkillInstallService.CodexDiscovery;
import com.liuzhihang.doc.view.service.skill.CodexSkillOperationResult;
import com.liuzhihang.doc.view.service.skill.CodexSkillScope;
import com.liuzhihang.doc.view.service.skill.CodexSkillStatus;
import org.jetbrains.annotations.NotNull;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.awt.event.ActionListener;
import javax.swing.BoxLayout;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

/** Project settings for the bundled Agent Skill and optional Codex discovery. */
public final class McpAiSettingsPanel {

    private static final String MCP_SETTINGS_ID = "com.intellij.mcpserver.settings";

    private final Project project;
    private final CodexSkillInstallService service;
    private final Supplier<List<Path>> executableCandidates;
    private final JPanel rootPanel = new SettingsRootPanel();
    private final TextFieldWithBrowseButton executableField = new TextFieldWithBrowseButton();
    private final JPanel diagnosticPanel = new JPanel();
    private final ActionLink diagnoseLink = new ActionLink(DocViewBundle.message("skill.codex.diagnose"));
    private final JBTextArea executableDetectionLabel = new JBTextArea();
    private final JComboBox<ScopeChoice> scopeSelector = new ScopeSelector();
    private final JBTextField targetPathField = new JBTextField();
    private final JBTextArea versionSummaryLabel = new JBTextArea();
    private final JBTextArea statusLabel = new JBTextArea();
    private final JBTextArea lastCheckLabel = new JBTextArea();
    private final JBTextArea operationFeedbackLabel = new JBTextArea();
    private final JBTextArea mcpSettingsInfo = help("", "skillMcpServerInfo");
    private final ActionLink checkUpdatesLink = new ActionLink(DocViewBundle.message("skill.action.check.updates"));
    private final JButton primaryActionButton = new JButton();
    private final ActionLink openMcpSettingsLink = new ActionLink(DocViewBundle.message("skill.mcp.open.settings"));
    private final DocumentListener executableDocumentListener = new DocumentListener() {
        @Override public void insertUpdate(DocumentEvent event) { executableChanged(); }
        @Override public void removeUpdate(DocumentEvent event) { executableChanged(); }
        @Override public void changedUpdate(DocumentEvent event) { executableChanged(); }
    };
    private final ActionListener diagnoseActionListener = event -> runDiagnostic();
    private final ActionListener scopeActionListener = event -> scopeChanged();
    private final ActionListener checkUpdatesActionListener = event -> runOperation(Operation.CHECK);
    private final ActionListener primaryActionListener = event -> runOperation(primaryOperation());
    private final ActionListener openMcpSettingsActionListener = event -> openMcpSettings();

    private volatile ProgressIndicator activeIndicator;
    private volatile ProgressIndicator detectionIndicator;
    private volatile boolean disposed;
    private long generation;
    private long detectionGeneration;
    private boolean running;
    private boolean detectingExecutable;
    private CodexSkillStatus status;
    private CodexDiscovery discovery;

    public McpAiSettingsPanel(@NotNull Project project) {
        this(project, CodexSkillInstallService.getInstance(project), CodexSkillInstallService::codexExecutableCandidates);
    }

    McpAiSettingsPanel(@NotNull Project project, @NotNull CodexSkillInstallService service,
                       @NotNull Supplier<List<Path>> executableCandidates) {
        this.project = project;
        this.service = service;
        this.executableCandidates = executableCandidates;
        status = unknownStatus(CodexSkillScope.PROJECT);
        buildUi();
        renderStatus(status);
        renderDiagnostic();
        installListeners();
        runOperation(Operation.CHECK);
    }

    public JPanel getRootPanel() {
        return rootPanel;
    }

    public boolean isDisposed() {
        return disposed;
    }

    public void dispose() {
        ProgressIndicator indicator;
        ProgressIndicator executableIndicator;
        synchronized (this) {
            if (disposed) return;
            disposed = true;
            generation++;
            detectionGeneration++;
            indicator = activeIndicator;
            activeIndicator = null;
            executableIndicator = detectionIndicator;
            detectionIndicator = null;
            running = false;
            detectingExecutable = false;
        }
        if (indicator != null) indicator.cancel();
        if (executableIndicator != null) executableIndicator.cancel();
        executableField.getTextField().getDocument().removeDocumentListener(executableDocumentListener);
        scopeSelector.removeActionListener(scopeActionListener);
        checkUpdatesLink.removeActionListener(checkUpdatesActionListener);
        primaryActionButton.removeActionListener(primaryActionListener);
        diagnoseLink.removeActionListener(diagnoseActionListener);
        openMcpSettingsLink.removeActionListener(openMcpSettingsActionListener);
    }

    private void buildUi() {
        rootPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(JBUI.Borders.empty(4, 8));
        content.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel skillSection = section(DocViewBundle.message("skill.section.title"));
        skillSection.setName("skillSectionHeader");
        addContent(content, skillSection);
        addContent(content, help(DocViewBundle.message("skill.summary"), "skillSummary"));

        scopeSelector.setName("skillScopeSelector");
        scopeSelector.getAccessibleContext().setAccessibleName(DocViewBundle.message("skill.scope.label"));
        scopeSelector.addItem(new ScopeChoice(CodexSkillScope.PROJECT,
                DocViewBundle.message("skill.scope.project")));
        scopeSelector.addItem(new ScopeChoice(CodexSkillScope.USER,
                DocViewBundle.message("skill.scope.global")));
        scopeSelector.addItem(new ScopeChoice(CodexSkillScope.CLAUDE_PROJECT,
                DocViewBundle.message("skill.scope.claude.project")));
        scopeSelector.addItem(new ScopeChoice(CodexSkillScope.CLAUDE_USER,
                DocViewBundle.message("skill.scope.claude.global")));
        scopeSelector.addItem(new ScopeChoice(CodexSkillScope.ANTIGRAVITY_USER,
                DocViewBundle.message("skill.scope.antigravity.global")));
        JPanel scopeBlock = labeled(DocViewBundle.message("skill.scope.label"), scopeSelector);
        scopeBlock.setName("skillScopeBlock");
        addContent(content, scopeBlock);

        targetPathField.setName("skillTargetPathField");
        targetPathField.setColumns(36);
        targetPathField.setEditable(false);
        targetPathField.getAccessibleContext().setAccessibleName(DocViewBundle.message("skill.target.path"));
        targetPathField.setToolTipText(DocViewBundle.message("skill.target.path.tip"));
        JPanel targetBlock = labeled(DocViewBundle.message("skill.target.path"), targetPathField);
        targetBlock.setName("skillTargetBlock");
        addContent(content, targetBlock);

        versionSummaryLabel.setName("skillVersionSummary");
        configureHelpArea(versionSummaryLabel);
        versionSummaryLabel.setColumns(60);
        versionSummaryLabel.setBorder(JBUI.Borders.emptyTop(4));
        versionSummaryLabel.setVisible(false);
        addContent(content, versionSummaryLabel);

        statusLabel.setName("skillStatusLabel");
        configureHelpArea(statusLabel);
        statusLabel.setColumns(60);
        statusLabel.setBorder(JBUI.Borders.emptyTop(4));
        addContent(content, statusLabel);

        lastCheckLabel.setName("skillLastCheckLabel");
        configureHelpArea(lastCheckLabel);
        lastCheckLabel.setColumns(60);
        lastCheckLabel.setBorder(JBUI.Borders.emptyTop(2));
        lastCheckLabel.setVisible(false);
        addContent(content, lastCheckLabel);

        checkUpdatesLink.setName("skillCheckUpdatesAction");
        checkUpdatesLink.setIcon(AllIcons.Actions.Refresh);
        checkUpdatesLink.setIconTextGap(JBUI.scale(4));
        checkUpdatesLink.setAutoHideOnDisable(false);
        checkUpdatesLink.setToolTipText(DocViewBundle.message("skill.action.check.updates.tip"));
        checkUpdatesLink.getAccessibleContext().setAccessibleName(
                DocViewBundle.message("skill.action.check.updates"));
        primaryActionButton.setName("skillPrimaryActionButton");
        primaryActionButton.setToolTipText(DocViewBundle.message("skill.action.install.tip"));
        primaryActionButton.getAccessibleContext().setAccessibleName(DocViewBundle.message("skill.action.install"));
        updatePrimaryActionPresentation();

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, JBUI.scale(4), JBUI.scale(4)));
        actions.setName("skillActions");
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        actions.add(checkUpdatesLink);
        actions.add(primaryActionButton);
        addContent(content, actions);

        operationFeedbackLabel.setName("skillOperationFeedbackLabel");
        configureHelpArea(operationFeedbackLabel);
        operationFeedbackLabel.setColumns(60);
        operationFeedbackLabel.setBorder(JBUI.Borders.emptyTop(2));
        operationFeedbackLabel.setVisible(false);
        addContent(content, operationFeedbackLabel);

        buildDiagnosticPanel(content);

        JPanel mcpSection = section(DocViewBundle.message("skill.mcp.section.title"));
        mcpSection.setName("skillMcpSectionHeader");
        mcpSection.setBorder(JBUI.Borders.emptyTop(8));
        addContent(content, mcpSection);
        addContent(content, mcpSettingsInfo);
        openMcpSettingsLink.setName("skillOpenMcpSettings");
        openMcpSettingsLink.setAutoHideOnDisable(false);
        openMcpSettingsLink.getAccessibleContext().setAccessibleName(DocViewBundle.message("skill.mcp.open.settings"));
        showMcpSettingsAvailability(mcpSettingsAvailable());
        openMcpSettingsLink.addActionListener(openMcpSettingsActionListener);
        JPanel mcpActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, JBUI.scale(4)));
        mcpActions.add(openMcpSettingsLink);
        addContent(content, mcpActions);
        rootPanel.add(content, BorderLayout.NORTH);
    }

    private void buildDiagnosticPanel(JPanel content) {
        diagnosticPanel.setName("skillCodexDiagnostic");
        diagnosticPanel.setLayout(new BoxLayout(diagnosticPanel, BoxLayout.Y_AXIS));
        addContent(diagnosticPanel, section(DocViewBundle.message("skill.codex.section")));
        executableDetectionLabel.setName("skillCodexDetectionStatus");
        configureHelpArea(executableDetectionLabel);
        addContent(diagnosticPanel, executableDetectionLabel);

        executableField.setName("codexExecutableField");
        executableField.getTextField().setColumns(36);
        executableField.getTextField().setEditable(false);
        executableField.getAccessibleContext().setAccessibleName(DocViewBundle.message("skill.codex.executable"));
        executableField.getTextField().getAccessibleContext().setAccessibleName(
                DocViewBundle.message("skill.codex.executable"));
        executableField.setToolTipText(DocViewBundle.message("skill.codex.executable.tip"));
        executableField.setAlignmentX(Component.LEFT_ALIGNMENT);
        FileChooserDescriptor executableDescriptor = new FileChooserDescriptor(true, false, false, false, false, false)
                .withTitle(DocViewBundle.message("skill.codex.choose.title"))
                .withDescription(DocViewBundle.message("skill.codex.choose.description"))
                .withShowHiddenFiles(true)
                .withLocalFileSystem();
        executableDescriptor.setForcedToUseIdeaFileChooser(true);
        executableField.addBrowseFolderListener(project, executableDescriptor);
        JPanel executableBlock = labeled(DocViewBundle.message("skill.codex.executable"), executableField);
        executableBlock.setName("skillExecutableBlock");
        addContent(diagnosticPanel, executableBlock);

        diagnoseLink.setName("skillCodexDiagnosticAction");
        diagnoseLink.setToolTipText(DocViewBundle.message("skill.codex.diagnose.tip"));
        diagnoseLink.getAccessibleContext().setAccessibleName(DocViewBundle.message("skill.codex.diagnose"));
        diagnoseLink.setAutoHideOnDisable(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, JBUI.scale(4)));
        actions.add(diagnoseLink);
        addContent(diagnosticPanel, actions);
        addContent(content, diagnosticPanel);
    }

    private static boolean mcpSettingsAvailable() {
        return Configurable.APPLICATION_CONFIGURABLE.getExtensionList().stream()
                .anyMatch(ep -> MCP_SETTINGS_ID.equals(ep.id) && ep.isAvailable() && ep.canCreateConfigurable());
    }

    private void showMcpSettingsAvailability(boolean available) {
        mcpSettingsInfo.setText(DocViewBundle.message(available ? "skill.mcp.server.info" : "skill.mcp.settings.unavailable"));
        openMcpSettingsLink.setEnabled(available);
        openMcpSettingsLink.setToolTipText(DocViewBundle.message(available
                ? "skill.mcp.open.settings.tip" : "skill.mcp.settings.unavailable"));
    }

    private void openMcpSettings() {
        if (disposed || project.isDisposed()) return;
        Settings settings = Settings.KEY.getData(DataManager.getInstance().getDataContext(rootPanel));
        if (settings != null) {
            Configurable target = settings.find(MCP_SETTINGS_ID);
            if (target != null) {
                settings.select(target);
                return;
            }
        } else if (mcpSettingsAvailable()) {
            ShowSettingsUtil.getInstance().showSettingsDialog(project,
                    configurable -> configurable instanceof ConfigurableWithId identified
                            && MCP_SETTINGS_ID.equals(identified.getId()), null);
            return;
        }
        showMcpSettingsAvailability(false);
    }

    private void installListeners() {
        executableField.getTextField().getDocument().addDocumentListener(executableDocumentListener);
        scopeSelector.addActionListener(scopeActionListener);
        checkUpdatesLink.addActionListener(checkUpdatesActionListener);
        primaryActionButton.addActionListener(primaryActionListener);
        diagnoseLink.addActionListener(diagnoseActionListener);
    }

    private void runDiagnostic() {
        if (disposed || project.isDisposed() || detectingExecutable || !selectedScope().supportsCodexDiscovery()) return;
        CodexSkillScope scope = selectedScope();
        Path executable = selectedExecutable();
        long request;
        synchronized (this) {
            detectingExecutable = true;
            request = ++detectionGeneration;
        }
        renderDiagnostic();
        updateActionAvailability();
        String title = DocViewBundle.message("skill.codex.diagnose");
        ProgressManager.getInstance().run(new Task.Backgroundable(project, title, true) {
            private CodexDiscovery result;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!registerDetection(request, indicator)) return;
                indicator.setIndeterminate(true);
                indicator.checkCanceled();
                List<Path> candidates = executable == null ? executableCandidates.get() : List.of(executable);
                result = service.diagnoseCodex(scope, candidates, indicator);
            }

            @Override
            public void onSuccess() {
                completeDiagnostic(request, result);
            }

            @Override
            public void onCancel() {
                completeDiagnostic(request, null);
            }

            @Override
            public void onThrowable(@NotNull Throwable throwable) {
                completeDiagnostic(request, new CodexDiscovery(CodexDiscovery.State.FAILED, "", executable));
            }
        });
    }

    private synchronized boolean registerDetection(long request, ProgressIndicator indicator) {
        if (disposed || project.isDisposed() || request != detectionGeneration) {
            indicator.cancel();
            return false;
        }
        detectionIndicator = indicator;
        return true;
    }

    private void completeDiagnostic(long request, CodexDiscovery result) {
        synchronized (this) {
            if (disposed || project.isDisposed() || request != detectionGeneration) return;
            detectionIndicator = null;
            detectingExecutable = false;
        }
        discovery = result;
        renderDiagnostic();
        updateActionAvailability();
    }

    private void resetDiagnostic() {
        ProgressIndicator indicator;
        synchronized (this) {
            detectionGeneration++;
            indicator = detectionIndicator;
            detectionIndicator = null;
            detectingExecutable = false;
        }
        if (indicator != null) indicator.cancel();
        discovery = null;
        renderDiagnostic();
    }

    private void executableChanged() {
        if (disposed) return;
        resetDiagnostic();
        updateActionAvailability();
    }

    private void scopeChanged() {
        if (disposed || running) return;
        resetDiagnostic();
        renderStatus(unknownStatus(selectedScope()));
        runOperation(Operation.CHECK);
    }

    private void runOperation(@NotNull Operation operation) {
        CodexSkillScope scope = selectedScope();
        long request = beginOperation();
        if (request < 0) return;
        if (operation != Operation.CHECK) resetDiagnostic();
        String title = DocViewBundle.message(operation.titleKey);
        showOperationFeedback(title);
        updateActionAvailability();
        ProgressManager.getInstance().run(new Task.Backgroundable(project, title, true) {
            private CodexSkillStatus nextStatus;
            private boolean restored;

            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                if (!register(request, indicator)) return;
                indicator.setIndeterminate(true);
                indicator.checkCanceled();
                if (operation == Operation.CHECK) {
                    nextStatus = service.checkForUpdates(scope, indicator);
                    return;
                }
                CodexSkillOperationResult result = switch (operation) {
                    case INSTALL -> service.install(scope, indicator);
                    case UPDATE -> service.update(scope, indicator);
                    case RESTORE -> service.restore(scope, indicator);
                    case CHECK -> throw new IllegalStateException("The local check already returned");
                };
                nextStatus = result.status();
                restored = operation == Operation.RESTORE && result.changedFiles()
                        && nextStatus.state() != CodexSkillStatus.State.RESTORED_CANCELLED;
            }

            @Override
            public void onSuccess() {
                finish(false);
            }

            @Override
            public void onCancel() {
                finish(true);
            }

            private void finish(boolean cancelled) {
                if (!finishOperation(request)) return;
                if (nextStatus != null) {
                    renderStatus(nextStatus);
                    showOperationFeedback(restored ? DocViewBundle.message("skill.operation.restored") : "");
                } else {
                    showOperationFeedback(DocViewBundle.message(cancelled ? "skill.operation.cancelled" : "skill.operation.failed"));
                }
                updateActionAvailability();
            }

            @Override
            public void onThrowable(@NotNull Throwable throwable) {
                finish(false);
            }
        });
    }

    private synchronized long beginOperation() {
        if (disposed || project.isDisposed() || running) return -1;
        running = true;
        return ++generation;
    }

    private void showOperationFeedback(String message) {
        operationFeedbackLabel.setText(message);
        operationFeedbackLabel.setVisible(!message.isEmpty());
    }

    private synchronized boolean register(long request, ProgressIndicator indicator) {
        if (disposed || project.isDisposed() || request != generation) {
            indicator.cancel();
            return false;
        }
        activeIndicator = indicator;
        return true;
    }

    private synchronized boolean finishOperation(long request) {
        if (disposed || project.isDisposed() || request != generation) return false;
        activeIndicator = null;
        running = false;
        return true;
    }

    private void updateActionAvailability() {
        boolean ready = !running && !disposed;
        scopeSelector.setEnabled(ready);
        executableField.setEnabled(!detectingExecutable && !disposed);
        diagnoseLink.setEnabled(ready && !detectingExecutable && selectedScope().supportsCodexDiscovery());
        checkUpdatesLink.setEnabled(ready);
        Operation operation = primaryOperation();
        primaryActionButton.setEnabled(ready && operation != Operation.CHECK);
        updatePrimaryActionPresentation();
        primaryActionButton.setVisible(operation != Operation.CHECK);
        checkUpdatesLink.setVisible(operation == Operation.CHECK);
        rootPanel.revalidate();
        rootPanel.repaint();
    }

    private Operation primaryOperation() {
        return switch (status.state()) {
            case NOT_INSTALLED -> Operation.INSTALL;
            case UPDATE_AVAILABLE -> Operation.UPDATE;
            case RECOVERY_PENDING -> Operation.RESTORE;
            default -> Operation.CHECK;
        };
    }

    private void updatePrimaryActionPresentation() {
        String key = switch (primaryOperation()) {
            case RESTORE -> "skill.action.restore";
            case UPDATE -> "skill.action.update";
            default -> "skill.action.install";
        };
        String label = DocViewBundle.message(key);
        primaryActionButton.setText(label);
        primaryActionButton.setToolTipText(DocViewBundle.message(key + ".tip"));
        primaryActionButton.getAccessibleContext().setAccessibleName(label);
    }

    private Path selectedExecutable() {
        String text = executableField.getText().trim();
        if (text.isEmpty()) return null;
        return Path.of(text);
    }

    private void renderStatus(CodexSkillStatus current) {
        status = current;
        String path = current.targetPath().toString();
        if (!path.equals(targetPathField.getText())) {
            targetPathField.setText(path);
            targetPathField.setCaretPosition(0);
            targetPathField.setToolTipText(path);
        }
        java.util.List<String> knownVersions = new java.util.ArrayList<>(2);
        addKnownVersion(knownVersions, "skill.version.installed", current.installedVersion());
        addKnownVersion(knownVersions, "skill.version.available", current.availableVersion());
        versionSummaryLabel.setText(String.join(" · ", knownVersions));
        versionSummaryLabel.setVisible(!knownVersions.isEmpty());
        statusLabel.setText(localizedStatusMessage(current));
        statusLabel.setToolTipText(current.message().isBlank() ? null : current.message());
        statusLabel.setVisible(current.state() != CodexSkillStatus.State.UNKNOWN);
        if (current.lastSuccessfulCheckAt() == null) {
            lastCheckLabel.setText("");
            lastCheckLabel.setVisible(false);
        } else {
            String formattedTime = DateFormatUtil.formatDateTime(Date.from(current.lastSuccessfulCheckAt()));
            lastCheckLabel.setText(DocViewBundle.message("skill.check.last.success", formattedTime));
            lastCheckLabel.setVisible(current.state() != CodexSkillStatus.State.UNKNOWN);
        }
    }

    private static void addKnownVersion(java.util.List<String> versions, String messageKey, String value) {
        if (value != null && !value.isBlank()) versions.add(DocViewBundle.message(messageKey, value));
    }

    private void renderDiagnostic() {
        diagnosticPanel.setVisible(selectedScope().supportsCodexDiscovery());
        String text;
        if (detectingExecutable) {
            text = DocViewBundle.message("skill.codex.detected.searching");
        } else if (discovery == null) {
            text = DocViewBundle.message("skill.codex.detected.pending");
        } else {
            String key = switch (discovery.state()) {
                case MISSING -> "skill.codex.detected.missing";
                case FAILED -> "skill.codex.detected.failed";
                case VERSION_ONLY -> "skill.codex.detected.version";
                case DISCOVERED -> "skill.codex.detected.verified";
                case NOT_DISCOVERED -> "skill.codex.detected.not.discovered";
            };
            text = DocViewBundle.message(key, versionValue(discovery.version()));
        }
        executableDetectionLabel.setText(text);
        executableDetectionLabel.setToolTipText(discovery != null && discovery.executable() != null
                ? discovery.executable().toString() : null);
    }

    private CodexSkillScope selectedScope() {
        ScopeChoice selected = (ScopeChoice) scopeSelector.getSelectedItem();
        return selected == null ? CodexSkillScope.PROJECT : selected.scope();
    }

    private CodexSkillStatus unknownStatus(CodexSkillScope scope) {
        return CodexSkillStatus.unknown(scope, CodexSkillInstallService.targetPath(project, scope));
    }

    private static String localizedStatusMessage(CodexSkillStatus current) {
        return switch (current.state()) {
            case UNKNOWN -> DocViewBundle.message("skill.status.unknown");
            case UNSUPPORTED_SCOPE -> DocViewBundle.message("skill.status.scope.unsupported");
            case NOT_INSTALLED -> DocViewBundle.message("skill.status.not.installed");
            case CURRENT -> DocViewBundle.message("skill.status.current", versionValue(current.installedVersion()));
            case UPDATE_AVAILABLE -> DocViewBundle.message("skill.status.update.available",
                    versionValue(current.availableVersion()));
            case UNMANAGED_CONFLICT -> DocViewBundle.message("skill.status.unmanaged.conflict");
            case MODIFIED_CONFLICT -> DocViewBundle.message("skill.status.modified.conflict");
            case RECOVERY_PENDING -> DocViewBundle.message("skill.status.recovery.pending");
            case RECOVERY_BLOCKED -> DocViewBundle.message("skill.status.recovery.blocked");
            case RESTORED_CANCELLED -> DocViewBundle.message("skill.status.restored.cancelled");
            case ERROR -> DocViewBundle.message("skill.status.error");
        };
    }

    private static String versionValue(String value) {
        return value == null || value.isBlank() ? DocViewBundle.message("skill.version.unknown") : value;
    }

    private JPanel section(String title) {
        TitledSeparator separator = new TitledSeparator(title);
        separator.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.add(separator, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel labeled(String label, JComponent value) {
        JPanel block = new JPanel();
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.setAlignmentX(Component.LEFT_ALIGNMENT);
        block.setBorder(JBUI.Borders.emptyTop(4));
        JBLabel caption = new JBLabel(label);
        caption.setAlignmentX(Component.LEFT_ALIGNMENT);
        caption.setLabelFor(value);
        value.setAlignmentX(Component.LEFT_ALIGNMENT);
        block.add(caption);
        block.add(value);
        return block;
    }

    private JBTextArea help(String text, String name) {
        JBTextArea area = new JBTextArea(text);
        area.setName(name);
        configureHelpArea(area);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        area.setBorder(JBUI.Borders.empty(3, 0));
        return area;
    }

    private static void configureHelpArea(JBTextArea area) {
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setFont(JBUI.Fonts.smallFont());
        area.setForeground(UIUtil.getContextHelpForeground());
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    private static void addContent(JPanel content, JComponent component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(component);
    }

    private enum Operation {
        CHECK("skill.operation.title.check"),
        INSTALL("skill.operation.title.install"),
        UPDATE("skill.operation.title.update"),
        RESTORE("skill.operation.title.restore");

        private final String titleKey;

        Operation(String titleKey) {
            this.titleKey = titleKey;
        }
    }

    private static final class ScopeSelector extends JComboBox<ScopeChoice> {
        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            // Leave room between the native arrow and the longest localized choice.
            return new Dimension(size.width + JBUI.scale(20), size.height);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }
    }

    private record ScopeChoice(CodexSkillScope scope, String label) {
        @Override public String toString() { return label; }
    }

    // SettingsConfigurable owns the viewport so explanatory text wraps when the pane is narrow.
    private static final class SettingsRootPanel extends JPanel implements Scrollable {

        private SettingsRootPanel() {
            super(new BorderLayout());
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return JBUI.scale(16);
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            int visibleSpan = orientation == SwingConstants.VERTICAL ? visibleRect.height : visibleRect.width;
            return Math.max(JBUI.scale(16), visibleSpan - JBUI.scale(16));
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
