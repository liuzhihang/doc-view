package com.liuzhihang.doc.view.service.skill;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;

import java.lang.reflect.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static com.liuzhihang.doc.view.service.skill.CodexSkillStatus.State;
import static org.junit.Assert.assertArrayEquals;

public final class CodexSkillInstallServiceTest extends LightJavaCodeInsightFixtureTestCase {
    private Path root;
    private Path home;
    private Path projectRoot;
    private Path metadataRoot;
    private CodexSkillInstallService service;
    private String previousHome;

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        root = Files.createTempDirectory("doc-view-bundled-skill-test-").toRealPath();
        home = Files.createDirectory(root.resolve("home"));
        projectRoot = Files.createDirectory(root.resolve("project"));
        metadataRoot = Files.createDirectory(root.resolve("metadata"));
        previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        service = new CodexSkillInstallService(projectAt(projectRoot), metadataRoot);
    }

    @Override
    protected void tearDown() throws Exception {
        try {
            if (previousHome != null) System.setProperty("user.home", previousHome);
            if (root != null) try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        } finally {
            super.tearDown();
        }
    }

    public void testLocalCheckDoesNotCreateTargetRecordOrWriterLock() throws Exception {
        for (CodexSkillScope scope : CodexSkillScope.values()) {
            CodexSkillStatus status = check(scope);
            SkillInstallMetadataStore store = store(scope);
            assertEquals(State.NOT_INSTALLED, status.state());
            assertEquals(scope, status.scope());
            assertEquals(target(scope), status.targetPath());
            assertFalse(Files.exists(target(scope)));
            assertFalse(Files.exists(store.metadataFile()));
            assertFalse(Files.exists(store.journalFile()));
            assertFalse(Files.exists(store.lockFile()));
            assertEquals(status.lastSuccessfulCheckAt(), new SkillLastCheckStore(store.lastCheckFile()).read().orElseThrow());
        }
    }

    public void testEveryPresetInstallsResourceAndSharesNeitherSkillNorRecord() throws Exception {
        BundledSkillPackage bundled = BundledSkillPackage.load();
        for (CodexSkillScope scope : CodexSkillScope.values()) {
            CodexSkillOperationResult result = inBackground(() -> service.install(scope, indicator()));
            assertTrue(result.status().toString(), result.committed());
            assertEquals(State.CURRENT, result.status().state());
            assertArrayEquals(bundled.files().get("SKILL.md"), Files.readAllBytes(target(scope).resolve("SKILL.md")));
            SkillInstallMetadata metadata = store(scope).read().orElseThrow();
            assertEquals(scope, metadata.scope());
            assertEquals("bundled", metadata.releaseTag());
            assertEquals("", metadata.clientVersion());
            assertEquals(bundled.manifest().toolContractFingerprint(), metadata.toolContractFingerprint());
        }
        assertEquals(CodexSkillScope.values().length,
                List.of(CodexSkillScope.values()).stream().map(this::target).distinct().count());
    }

    public void testLegacyInstallUpdatesWithoutCodexAndDoesNotDowngradeNewerInstall() throws Exception {
        writeManaged(CodexSkillScope.PROJECT, "1.7.1", "previous bytes");
        writeManaged(CodexSkillScope.USER, "9.0.0", "newer bytes");
        byte[] userMetadata = Files.readAllBytes(store(CodexSkillScope.USER).metadataFile());
        byte[] originalProjectRecord = Files.readAllBytes(store(CodexSkillScope.PROJECT).metadataFile());

        assertEquals(State.UPDATE_AVAILABLE, check(CodexSkillScope.PROJECT).state());
        assertArrayEquals(originalProjectRecord, Files.readAllBytes(store(CodexSkillScope.PROJECT).metadataFile()));
        assertTrue(inBackground(() -> service.update(CodexSkillScope.PROJECT, indicator())).committed());
        assertEquals(State.CURRENT, check(CodexSkillScope.USER).state());
        assertFalse(inBackground(() -> service.update(CodexSkillScope.USER, indicator())).changedFiles());

        assertArrayEquals(BundledSkillPackage.load().files().get("SKILL.md"),
                Files.readAllBytes(target(CodexSkillScope.PROJECT).resolve("SKILL.md")));
        assertEquals("newer bytes", Files.readString(target(CodexSkillScope.USER).resolve("SKILL.md")));
        assertArrayEquals(userMetadata, Files.readAllBytes(store(CodexSkillScope.USER).metadataFile()));
    }

    public void testSameVersionDifferentInventoryUpdatesOnce() throws Exception {
        CodexSkillScope scope = CodexSkillScope.PROJECT;
        writeManaged(scope, BundledSkillPackage.load().manifest().skillVersion(), "same version, other bytes");
        assertEquals(State.UPDATE_AVAILABLE, check(scope).state());
        assertTrue(inBackground(() -> service.update(scope, indicator())).committed());
        assertEquals(State.CURRENT, check(scope).state());
        assertFalse(inBackground(() -> service.update(scope, indicator())).changedFiles());
    }

    public void testRestoreAndUpdateBothScopesWithNoClientOrReleaseLookup() throws Exception {
        AtomicInteger releaseRequests = new AtomicInteger();
        ProxySelector previous = ProxySelector.getDefault();
        ProxySelector.setDefault(new ProxySelector() {
            @Override
            public List<java.net.Proxy> select(URI uri) {
                if ("api.github.com".equalsIgnoreCase(uri.getHost()) || "github.com".equalsIgnoreCase(uri.getHost())) {
                    releaseRequests.incrementAndGet();
                    throw new AssertionError("Skill operations must not resolve the release server");
                }
                return previous == null ? List.of(java.net.Proxy.NO_PROXY) : previous.select(uri);
            }

            @Override
            public void connectFailed(URI uri, SocketAddress address, IOException failure) {
                if (previous != null) previous.connectFailed(uri, address, failure);
            }
        });
        try {
            for (CodexSkillScope scope : List.of(CodexSkillScope.PROJECT, CodexSkillScope.USER)) {
                assertTrue(inBackground(() -> service.install(scope, indicator())).committed());
                writeManaged(scope, "1.7.0", "last complete Skill");
                SkillInstallMetadataStore store = store(scope);
                byte[] oldMetadata = Files.readAllBytes(store.metadataFile());
                interruptUpdate(scope, store);
                byte[] originalJournal = Files.readAllBytes(store.journalFile());

                assertEquals(State.RECOVERY_PENDING, check(scope).state());
                assertFalse(inBackground(() -> service.update(scope, indicator())).changedFiles());
                assertArrayEquals(originalJournal, Files.readAllBytes(store.journalFile()));
                CodexSkillOperationResult restored = inBackground(() -> service.restore(scope, indicator()));
                assertTrue(restored.changedFiles());
                assertFalse(restored.committed());
                assertEquals(State.UPDATE_AVAILABLE, restored.status().state());
                assertEquals("last complete Skill", Files.readString(target(scope).resolve("SKILL.md")));
                assertArrayEquals(oldMetadata, Files.readAllBytes(store.metadataFile()));
                assertFalse(Files.exists(store.journalFile()));
                assertTrue(inBackground(() -> service.update(scope, indicator())).committed());
            }
        } finally {
            ProxySelector.setDefault(previous);
        }
        assertEquals(0, releaseRequests.get());
    }

    public void testRestoreUsesItsJournalBeforeReadingInvalidCheckTime() throws Exception {
        CodexSkillScope scope = CodexSkillScope.USER;
        writeManaged(scope, "1.7.0", "recoverable original");
        SkillInstallMetadataStore store = store(scope);
        interruptUpdate(scope, store);
        Files.writeString(store.lastCheckFile(), "{invalid}");
        assertEquals(State.RECOVERY_PENDING, check(scope).state());

        CodexSkillOperationResult result = inBackground(() -> service.restore(scope, indicator()));

        assertTrue(result.changedFiles());
        assertEquals(State.ERROR, result.status().state());
        assertEquals("recoverable original", Files.readString(target(scope).resolve("SKILL.md")));
        assertFalse(Files.exists(store.journalFile()));
    }

    public void testCancelledReadbackReportsCompletedRestore() throws Exception {
        CodexSkillScope scope = CodexSkillScope.PROJECT;
        writeManaged(scope, "1.7.0", "completed recovery");
        SkillInstallMetadataStore store = store(scope);
        interruptUpdate(scope, store);

        ProgressIndicator delegate = indicator();
        ProgressIndicator cancelAfterRestore = (ProgressIndicator) Proxy.newProxyInstance(
                ProgressIndicator.class.getClassLoader(), new Class<?>[]{ProgressIndicator.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("checkCanceled") && !Files.exists(store.journalFile())) {
                        throw new ProcessCanceledException();
                    }
                    return method.invoke(delegate, arguments);
                });
        CodexSkillOperationResult restored = inBackground(() -> service.restore(scope, cancelAfterRestore));

        assertTrue(restored.changedFiles());
        assertFalse(restored.committed());
        assertEquals(State.RESTORED_CANCELLED, restored.status().state());
        assertEquals("completed recovery", Files.readString(target(scope).resolve("SKILL.md")));
        assertFalse(Files.exists(store.journalFile()));
    }

    public void testExistingUnmanagedOrEditedFilesRemainUntouched() throws Exception {
        CodexSkillScope modified = CodexSkillScope.PROJECT;
        CodexSkillScope unmanaged = CodexSkillScope.CLAUDE_PROJECT;
        writeManaged(modified, "1.7.1", "original");
        byte[] metadata = Files.readAllBytes(store(modified).metadataFile());
        Files.writeString(target(modified).resolve("SKILL.md"), "user edits");
        Files.createDirectories(target(unmanaged));
        Files.writeString(target(unmanaged).resolve("SKILL.md"), "existing user Skill");

        assertEquals(State.MODIFIED_CONFLICT, check(modified).state());
        assertEquals(State.UNMANAGED_CONFLICT, check(unmanaged).state());
        assertFalse(inBackground(() -> service.update(modified, indicator())).changedFiles());
        assertFalse(inBackground(() -> service.install(unmanaged, indicator())).changedFiles());
        assertEquals("user edits", Files.readString(target(modified).resolve("SKILL.md")));
        assertEquals("existing user Skill", Files.readString(target(unmanaged).resolve("SKILL.md")));
        assertArrayEquals(metadata, Files.readAllBytes(store(modified).metadataFile()));
    }

    public void testLinkedPresetParentIsLeftUntouched() throws Exception {
        Path outside = Files.createDirectory(root.resolve("outside"));
        Files.createSymbolicLink(home.resolve(".gemini"), outside);

        CodexSkillOperationResult result = inBackground(() -> service.install(CodexSkillScope.ANTIGRAVITY_USER, indicator()));

        assertEquals(State.ERROR, result.status().state());
        assertFalse(result.changedFiles());
        assertFalse(Files.exists(outside.resolve("config")));
    }

    private void writeManaged(CodexSkillScope scope, String version, String body) throws Exception {
        var fixture = SkillFixtureFactory.fixture(version, Map.of("SKILL.md", body.getBytes(StandardCharsets.UTF_8)));
        Files.createDirectories(target(scope));
        Files.writeString(target(scope).resolve("SKILL.md"), body);
        store(scope).write(SkillInstallMetadata.from(scope, fixture.manifest(),
                SkillFixtureFactory.LEGACY_CLIENT, target(scope).toString(), Instant.EPOCH));
    }

    private void interruptUpdate(CodexSkillScope scope, SkillInstallMetadataStore store) throws Exception {
        var fixture = SkillFixtureFactory.fixture("1.7.1", Map.of("SKILL.md", "interrupted".getBytes(StandardCharsets.UTF_8)));
        try {
            new SkillInstallTransaction(scope, owner(scope), target(scope), store, fixture.manifest(), fixture.files(),
                    SkillFixtureFactory.LEGACY_CLIENT, "1.7.2", indicator(), phase -> {
                if (phase == SkillInstallTransaction.Phase.OLD_BACKED_UP) throw new SimulatedExit();
            }).execute();
            fail("The test must leave an interrupted transaction");
        } catch (SimulatedExit expected) {
            assertFalse(Files.exists(target(scope)));
        }
    }

    private CodexSkillStatus check(CodexSkillScope scope) throws Exception {
        return inBackground(() -> service.checkForUpdates(scope, indicator()));
    }

    private Path owner(CodexSkillScope scope) {
        return scope.isGlobal() ? home : projectRoot;
    }

    private Path target(CodexSkillScope scope) {
        return scope.targetPath(owner(scope));
    }

    private SkillInstallMetadataStore store(CodexSkillScope scope) throws IOException {
        return new SkillInstallMetadataStore(owner(scope), scope, metadataRoot);
    }

    private Project projectAt(Path directory) {
        Project real = getProject();
        return (Project) Proxy.newProxyInstance(Project.class.getClassLoader(), new Class<?>[]{Project.class},
                (proxy, method, args) -> method.getName().equals("getBasePath") ? directory.toString()
                        : method.invoke(real, args));
    }

    private static EmptyProgressIndicator indicator() {
        return new EmptyProgressIndicator();
    }

    private static <T> T inBackground(Callable<T> action) throws Exception {
        return ApplicationManager.getApplication().executeOnPooledThread(action).get(15, TimeUnit.SECONDS);
    }

    private static final class SimulatedExit extends Error {}
}
