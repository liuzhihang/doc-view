package com.liuzhihang.doc.view.service.skill;

import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.ui.McpAiSettingsPanel;

import javax.swing.JButton;
import javax.swing.JComboBox;
import java.awt.Component;
import java.awt.Container;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.junit.Assert.assertArrayEquals;

/** Exercises the settings page's actual background Tasks with an isolated project and home. */
public final class CodexSkillAutoCheckTest extends LightJavaCodeInsightFixtureTestCase {
    private Path root;
    private Path home;
    private Path projectRoot;
    private Path metadataRoot;
    private String previousHome;
    private String previousIgnoreHeadless;
    private McpAiSettingsPanel panel;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        root = Files.createTempDirectory("doc-view-skill-settings-").toRealPath();
        home = Files.createDirectory(root.resolve("home"));
        projectRoot = Files.createDirectory(root.resolve("project"));
        metadataRoot = Files.createDirectory(root.resolve("metadata"));
        previousHome = System.getProperty("user.home");
        previousIgnoreHeadless = System.getProperty("intellij.progress.task.ignoreHeadless");
        System.setProperty("user.home", home.toString());
        System.setProperty("intellij.progress.task.ignoreHeadless", "true");
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (panel != null) panel.dispose();
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            if (previousHome != null) System.setProperty("user.home", previousHome);
            if (previousIgnoreHeadless == null) System.clearProperty("intellij.progress.task.ignoreHeadless");
            else System.setProperty("intellij.progress.task.ignoreHeadless", previousIgnoreHeadless);
            if (root != null) try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        } finally {
            super.tearDown();
        }
    }

    public void testOpeningAndChangingPresetChecksLocallyWithoutLaunchingCodex() throws Exception {
        AtomicInteger candidateLookups = new AtomicInteger();
        createPanel(() -> { candidateLookups.incrementAndGet(); return List.of(); });
        JBTextField path = component("skillTargetPathField", JBTextField.class);
        path.select(0, 8);
        awaitPrimary("skill.action.install");
        assertEquals(0, path.getSelectionStart());
        assertEquals(8, path.getSelectionEnd());
        Path projectTarget = CodexSkillScope.PROJECT.targetPath(projectRoot);
        assertEquals(projectTarget.toString(), path.getText());
        assertFalse(Files.exists(projectTarget));
        JBTextArea versions = component("skillVersionSummary", JBTextArea.class);
        assertTrue(versions.isVisible());
        assertTrue(versions.getText().contains(DocViewBundle.message("skill.version.available",
                BundledSkillPackage.load().manifest().skillVersion())));

        JComboBox<?> choices = component("skillScopeSelector", JComboBox.class);
        choices.setSelectedIndex(4);
        assertFalse(versions.isVisible());
        awaitPrimary("skill.action.install");
        Path antigravityTarget = CodexSkillScope.ANTIGRAVITY_USER.targetPath(home);
        assertEquals(antigravityTarget.toString(), path.getText());
        assertFalse(Files.exists(antigravityTarget));
        assertFalse(component("skillCodexDiagnostic", javax.swing.JPanel.class).isVisible());
        panel.getRootPanel().doLayout();
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
        assertEquals(0, candidateLookups.get());
    }

    public void testMissingOptionalCodexAllowsExplicitInstallInBothRanges() throws Exception {
        AtomicInteger probes = new AtomicInteger();
        createPanel(() -> { probes.incrementAndGet(); return List.of(); });
        JButton primary = component("skillPrimaryActionButton", JButton.class);
        ActionLink diagnostic = component("skillCodexDiagnosticAction", ActionLink.class);
        ActionLink check = component("skillCheckUpdatesAction", ActionLink.class);
        JComboBox<?> choices = component("skillScopeSelector", JComboBox.class);
        byte[] expected = BundledSkillPackage.load().files().get("SKILL.md");

        awaitPrimary("skill.action.install");
        assertFalse(check.isVisible());
        diagnostic.doClick();
        await(() -> diagnosticStatus().getText().equals(DocViewBundle.message("skill.codex.detected.missing")));
        assertEquals(1, probes.get());
        assertTrue(primary.isEnabled());
        assertTrue(component("codexExecutableField", TextFieldWithBrowseButton.class).isEnabled());

        primary.doClick();
        await(() -> check.isVisible() && check.isEnabled());
        assertArrayEquals(expected, Files.readAllBytes(CodexSkillScope.PROJECT.targetPath(projectRoot).resolve("SKILL.md")));
        Path userTarget = CodexSkillScope.USER.targetPath(home);
        assertFalse(Files.exists(userTarget));
        choices.setSelectedIndex(1);
        awaitPrimary("skill.action.install");
        primary.doClick();
        await(() -> check.isVisible() && check.isEnabled());
        assertArrayEquals(expected, Files.readAllBytes(userTarget.resolve("SKILL.md")));
        assertEquals(1, probes.get());
    }

    public void testExplicitRestoreMakesOldVersionAvailableForSeparateOfflineUpdate() throws Exception {
        CodexSkillScope scope = CodexSkillScope.PROJECT;
        Path target = scope.targetPath(projectRoot);
        Path body = target.resolve("SKILL.md");
        byte[] previous = "last complete version".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.createDirectories(target);
        Files.write(body, previous);
        SkillInstallMetadataStore store = new SkillInstallMetadataStore(projectRoot, scope, metadataRoot);
        var before = SkillFixtureFactory.fixture("1.7.0", Map.of("SKILL.md", previous));
        store.write(SkillInstallMetadata.from(scope, before.manifest(),
                SkillFixtureFactory.LEGACY_CLIENT, target.toString(), Instant.EPOCH));
        var after = SkillFixtureFactory.fixture("1.7.1", Map.of("SKILL.md", new byte[]{1}));
        try {
            new SkillInstallTransaction(scope, projectRoot, target, store, after.manifest(), after.files(),
                    "", "1.7.2", new EmptyProgressIndicator(), phase -> {
                if (phase == SkillInstallTransaction.Phase.OLD_BACKED_UP) throw new AssertionError("interrupted write");
            }).execute();
            fail("Expected an interrupted transaction");
        } catch (AssertionError interrupted) {
            assertEquals("interrupted write", interrupted.getMessage());
        }

        createPanel(() -> { throw new AssertionError("Local UI operations must not look for a CLI"); });
        awaitPrimary("skill.action.restore");
        assertTrue(Files.exists(store.journalFile()));
        assertFalse(Files.exists(body));
        JButton primary = component("skillPrimaryActionButton", JButton.class);
        primary.doClick();
        awaitPrimary("skill.action.update");
        assertArrayEquals(previous, Files.readAllBytes(body));
        assertFalse(Files.exists(store.journalFile()));
        primary.doClick();
        await(() -> component("skillCheckUpdatesAction", ActionLink.class).isEnabled());
        assertArrayEquals(BundledSkillPackage.load().files().get("SKILL.md"), Files.readAllBytes(body));
    }

    public void testDisposedPanelIgnoresLateDiagnostic() throws Exception {
        CountDownLatch probeEntered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        createPanel(() -> {
            probeEntered.countDown();
            try { release.await(10, TimeUnit.SECONDS); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            return List.of();
        });
        awaitPrimary("skill.action.install");
        component("skillCodexDiagnosticAction", ActionLink.class).doClick();
        try {
            await(() -> probeEntered.getCount() == 0);
            JBTextArea status = diagnosticStatus();
            String running = status.getText();
            panel.dispose();
            release.countDown();
            PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            assertEquals(running, status.getText());
        } finally {
            release.countDown();
        }
    }

    public void testDisposedPanelCanBeCollectedWhileItsSwingRootRemainsHeld() throws Exception {
        createPanel(List::of);
        awaitPrimary("skill.action.install");
        Container externallyHeldRoot = panel.getRootPanel();
        WeakReference<McpAiSettingsPanel> reference = new WeakReference<>(panel);
        panel.dispose();
        panel = null;
        PlatformTestUtil.waitForAllBackgroundActivityToCalmDown();
        PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();

        await(() -> {
            System.gc();
            return reference.get() == null;
        });
        assertTrue(externallyHeldRoot.getComponentCount() > 0);
        Reference.reachabilityFence(externallyHeldRoot);
    }

    private void createPanel(Supplier<List<Path>> candidates) throws Exception {
        Project real = getProject();
        Project project = (Project) Proxy.newProxyInstance(Project.class.getClassLoader(), new Class<?>[]{Project.class},
                (proxy, method, args) -> method.getName().equals("getBasePath") ? projectRoot.toString()
                        : method.invoke(real, args));
        var constructor = McpAiSettingsPanel.class.getDeclaredConstructor(Project.class,
                CodexSkillInstallService.class, Supplier.class);
        constructor.setAccessible(true);
        panel = constructor.newInstance(project, new CodexSkillInstallService(project, metadataRoot), candidates);
    }

    private JBTextArea diagnosticStatus() {
        return component("skillCodexDetectionStatus", JBTextArea.class);
    }

    private void awaitPrimary(String key) throws Exception {
        JButton button = component("skillPrimaryActionButton", JButton.class);
        await(() -> button.isVisible() && button.isEnabled() && button.getText().equals(DocViewBundle.message(key)));
    }

    private void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < end) {
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue();
            if (condition.getAsBoolean()) return;
            Thread.sleep(15);
        }
        fail("Expected background state did not arrive");
    }

    private <T extends Component> T component(String name, Class<T> type) {
        T found = find(panel.getRootPanel(), name, type);
        assertNotNull("Missing settings component " + name, found);
        return found;
    }

    private static <T extends Component> T find(Container parent, String name, Class<T> type) {
        for (Component child : parent.getComponents()) {
            if (name.equals(child.getName()) && type.isInstance(child)) return type.cast(child);
            if (child instanceof Container nested) {
                T found = find(nested, name, type);
                if (found != null) return found;
            }
        }
        return null;
    }
}
