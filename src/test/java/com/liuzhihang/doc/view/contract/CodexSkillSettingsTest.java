package com.liuzhihang.doc.view.contract;

import com.intellij.openapi.options.Configurable;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.McpAiConfigurable;
import com.liuzhihang.doc.view.service.skill.CodexSkillInstallService;
import com.liuzhihang.doc.view.service.skill.CodexSkillScope;
import com.liuzhihang.doc.view.ui.McpAiSettingsPanel;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;

public final class CodexSkillSettingsTest extends LightJavaCodeInsightFixtureTestCase {

    public void testMcpAiPageDisplaysTheExactDefaultTargetAndAllPresets() {
        McpAiConfigurable configurable = new McpAiConfigurable(getProject());
        try {
            assertEquals("doc.view.mcp.ai", configurable.getId());
            assertEquals(DocViewBundle.message("settings.page.mcp.ai"), configurable.getDisplayName());
            JComponent root = configurable.createComponent();
            JComboBox<?> scope = component(root, "skillScopeSelector", JComboBox.class);
            JBTextField target = component(root, "skillTargetPathField", JBTextField.class);

            assertEquals(DocViewBundle.message("skill.scope.project"), scope.getSelectedItem().toString());
            assertEquals(DocViewBundle.message("skill.scope.label"), scope.getAccessibleContext().getAccessibleName());
            assertEquals(DocViewBundle.message("skill.target.path"), target.getAccessibleContext().getAccessibleName());
            Path projectTarget = CodexSkillInstallService.targetPath(getProject(), CodexSkillScope.PROJECT);
            assertEquals(projectTarget.toString(), target.getText());
            assertFalse("The computed install target is read-only", target.isEditable());
            assertEquals(0, target.getCaretPosition());
            assertEquals(5, scope.getItemCount());
            assertFalse("This page has no persisted settings draft", configurable.isModified());
        } finally {
            configurable.disposeUIResources();
        }
    }

    public void testMcpSettingsShortcutIsDiscoverableWithoutMcpClasses() throws Exception {
        McpAiSettingsPanel panel = new McpAiSettingsPanel(getProject());
        try {
            ActionLink link = component(panel.getRootPanel(), "skillOpenMcpSettings", ActionLink.class);
            assertNotNull(link.getAccessibleContext().getAccessibleName());
            assertNotNull(link.getToolTipText());
        } finally {
            panel.dispose();
        }
    }

    public void testMissingMcpConfigurableExplainsDisabledLinkWithoutHover() throws Exception {
        var ep = Configurable.APPLICATION_CONFIGURABLE;
        com.intellij.testFramework.ExtensionTestUtil.maskExtensions(ep, ep.getExtensionList().stream()
                .filter(item -> !"com.intellij.mcpserver.settings".equals(item.id)).toList(), getTestRootDisposable());
        McpAiSettingsPanel panel = new McpAiSettingsPanel(getProject());
        try {
            ActionLink link = component(panel.getRootPanel(), "skillOpenMcpSettings", ActionLink.class);
            JBTextArea info = component(panel.getRootPanel(), "skillMcpServerInfo", JBTextArea.class);
            assertFalse(link.isEnabled());
            assertTrue(info.isVisible());
            assertEquals(DocViewBundle.message("skill.mcp.settings.unavailable"), info.getText());
        } finally {
            panel.dispose();
        }
    }

    public void testPrimarySettingsContentStaysInsideWideAndNarrowViewports() {
        String[] names = {
                "skillSectionHeader", "skillSummary", "skillCodexDetectionStatus", "skillExecutableBlock", "skillCodexDiagnosticAction",
                "codexExecutableField", "skillScopeBlock", "skillScopeSelector", "skillTargetBlock",
                "skillTargetPathField", "skillVersionSummary", "skillStatusLabel", "skillLastCheckLabel",
                "skillActions", "skillCheckUpdatesAction", "skillPrimaryActionButton",
                "skillOperationFeedbackLabel", "skillMcpSectionHeader", "skillMcpServerInfo", "skillOpenMcpSettings"
        };
        McpAiConfigurable configurable = new McpAiConfigurable(getProject());
        try {
            assertTrue("The platform must not add its default outer Settings scroll pane",
                    configurable instanceof Configurable.NoScroll);
            JComponent returnedComponent = configurable.createComponent();
            assertTrue("The page keeps one owned scroll pane for vertical scrolling",
                    returnedComponent instanceof JBScrollPane);
            JBScrollPane scrollPane = (JBScrollPane) returnedComponent;
            assertTrue("The owned viewport's root tracks its viewport width",
                    scrollPane.getViewport().getView() instanceof Scrollable);
            JComboBox<?> scopeSelector = component(scrollPane, "skillScopeSelector", JComboBox.class);
            assertEquals(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER,
                    scrollPane.getHorizontalScrollBarPolicy());
            for (Dimension size : new Dimension[]{new Dimension(5120, 2706), new Dimension(1800, 1400),
                    new Dimension(360, 640), new Dimension(5120, 2706)}) {
                scrollPane.setSize(size);
                layoutRecursively(scrollPane);
                JViewport viewport = scrollPane.getViewport();
                assertTrue("Viewport must have a usable width at " + size, viewport.getWidth() > 0);
                assertEquals("The scrollable settings view must track the viewport width at " + size,
                        viewport.getWidth(), viewport.getView().getWidth());
                assertEquals("The scope selector should keep its natural width at " + size,
                        scopeSelector.getPreferredSize().width, scopeSelector.getWidth());
                viewport.setViewPosition(new Point(120, 0));
                layoutRecursively(scrollPane);
                assertEquals("Horizontal viewport position must stay at the left edge at " + size,
                        0, viewport.getViewPosition().x);
                for (String name : names) {
                    Component item = component(scrollPane, name, Component.class);
                    if (!visibleThrough(item, viewport)) continue;
                    Rectangle bounds = SwingUtilities.convertRectangle(item.getParent(), item.getBounds(), viewport);
                    assertTrue(name + " starts outside the visible viewport at " + size + ": " + bounds,
                            bounds.x >= 0);
                    assertTrue(name + " is clipped horizontally at " + size + ": " + bounds
                                    + " viewport=" + viewport.getWidth(),
                            bounds.x + bounds.width <= viewport.getWidth());
                }
                int alignedX = -1;
                for (String name : new String[]{"skillSectionHeader", "skillSummary", "skillCodexDetectionStatus",
                        "skillScopeBlock", "skillTargetBlock", "skillVersionSummary",
                        "skillStatusLabel", "skillLastCheckLabel", "skillActions", "skillOperationFeedbackLabel",
                        "skillMcpSectionHeader", "skillMcpServerInfo"}) {
                    Component item = component(scrollPane, name, Component.class);
                    if (!visibleThrough(item, viewport)) continue;
                    int x = SwingUtilities.convertPoint(item.getParent(), item.getLocation(), viewport).x;
                    if (alignedX < 0) alignedX = x;
                    assertTrue(name + " should align with the other content blocks at " + size,
                            Math.abs(x - alignedX) <= 2);
                }
            }
        } finally {
            configurable.disposeUIResources();
        }
    }

    public void testMcpSettingsLocationAndStatusMessagesHaveEnglishAndChineseCopy() {
        ResourceBundle.Control propertiesOnly = ResourceBundle.Control.getNoFallbackControl(
                ResourceBundle.Control.FORMAT_PROPERTIES);
        ResourceBundle english = ResourceBundle.getBundle("messages.DocViewBundle", Locale.ENGLISH, propertiesOnly);
        ResourceBundle chinese = ResourceBundle.getBundle("messages.DocViewBundle", Locale.SIMPLIFIED_CHINESE,
                propertiesOnly);
        String englishLocation = english.getString("skill.mcp.server.info");
        String chineseLocation = chinese.getString("skill.mcp.server.info");
        String englishInstallTip = english.getString("skill.action.install.tip");
        String chineseInstallTip = chinese.getString("skill.action.install.tip");
        String englishUpdateTip = english.getString("skill.action.update.tip");
        String chineseUpdateTip = chinese.getString("skill.action.update.tip");
        assertTrue(englishLocation, englishLocation.contains("MCP Server"));
        assertFalse("The old Tools location must not be shown", englishLocation.contains("Settings → Tools"));
        assertTrue(chineseLocation, chineseLocation.contains("MCP Server"));
        assertFalse("不得继续显示旧 Tools 路径", chineseLocation.contains("Tools →"));
        assertTrue(englishInstallTip, englishInstallTip.contains("displayed directory"));
        assertFalse("The install tooltip must not assume Project scope", englishInstallTip.contains("project path"));
        assertTrue(chineseInstallTip, chineseInstallTip.contains("当前显示的目录"));
        assertFalse("安装提示不得假定为项目范围", chineseInstallTip.contains("项目路径"));
        assertTrue(englishUpdateTip, englishUpdateTip.contains("displayed directory"));
        assertFalse("The update tooltip must not assume Project scope", englishUpdateTip.contains("project path"));
        assertTrue(chineseUpdateTip, chineseUpdateTip.contains("当前显示目录"));
        for (String key : new String[]{"skill.codex.detected.searching", "skill.codex.detected.pending",
                "skill.codex.detected.verified", "skill.codex.detected.not.discovered", "skill.codex.detected.version",
                "skill.codex.detected.failed", "skill.codex.detected.missing", "skill.codex.diagnose", "skill.codex.executable",
                "skill.status.unknown", "skill.status.scope.unsupported", "skill.status.not.installed", "skill.status.current",
                "skill.status.update.available", "skill.status.unmanaged.conflict", "skill.status.modified.conflict",
                "skill.status.recovery.pending", "skill.status.recovery.blocked", "skill.status.restored.cancelled",
                "skill.status.error", "skill.check.last.success", "skill.version.available", "skill.operation.restored",
                "skill.scope.claude.project", "skill.scope.claude.global", "skill.scope.antigravity.global",
                "skill.action.restore", "skill.mcp.open.settings", "skill.mcp.settings.unavailable"}) {
            assertNotNull("Missing English status message " + key, english.getString(key));
            assertNotNull("Missing Chinese status message " + key, chinese.getString(key));
        }
    }

    private static <T extends Component> T component(Container root, String name, Class<T> type) {
        T result = find(root, name, type);
        assertNotNull("Missing settings component " + name, result);
        return result;
    }

    private static <T extends Component> T find(Container parent, String name, Class<T> type) {
        for (Component child : parent.getComponents()) {
            if (child.getName() != null && child.getName().equals(name) && type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container nested) {
                T result = find(nested, name, type);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void layoutRecursively(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container nested) layoutRecursively(nested);
        }
    }

    private static boolean visibleThrough(Component component, Container stopAt) {
        Component current = component;
        while (current != null && current != stopAt) {
            if (!current.isVisible()) return false;
            current = current.getParent();
        }
        return current == stopAt;
    }
}
