package com.liuzhihang.doc.view.service.skill;

import com.google.gson.GsonBuilder;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.project.Project;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.DocViewBuildInfo;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Opt-in: bundled installation, explicit real-Codex discovery, and fresh-process recovery. */
public final class CodexSkillReleaseAcceptanceTest extends LightJavaCodeInsightFixtureTestCase {
    private static final List<CodexSkillScope> CODEX_SCOPES =
            List.of(CodexSkillScope.PROJECT, CodexSkillScope.USER);
    private static final List<SkillInstallTransaction.Phase> CRASH_PHASES =
            List.of(SkillInstallTransaction.Phase.READY, SkillInstallTransaction.Phase.OLD_BACKED_UP,
                    SkillInstallTransaction.Phase.NEW_IN_PLACE);
    private static final String CRASH_BASELINE_MARKER =
            "\n<!-- Isolated crash recovery baseline. -->\n";
    private static final Pattern CODEX_VERSION = Pattern.compile(
            "^codex-cli ([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:[-+][A-Za-z0-9.+-]+)?$");

    public void testFreshProcessJournalRecoveryForBothScopes() throws Exception {
        Path output = requiredPath("DOC_VIEW_ACCEPTANCE_OUTPUT");
        Files.createDirectories(output);
        Path runRoot = Files.createTempDirectory(output, "jvm-crash-recovery-").toRealPath();
        List<Map<String, Object>> checks = new ArrayList<>();
        String previousUserHome = System.getProperty("user.home");
        boolean passed = false;
        try {
            BundledSkillPackage bundled = BundledSkillPackage.load();
            Map<String, byte[]> baselineFiles = withMarker(bundled.files(), CRASH_BASELINE_MARKER);
            SkillFixtureFactory.Fixture baseline = SkillFixtureFactory.fixture("1.7.1", baselineFiles);

            for (CodexSkillScope scope : CODEX_SCOPES) {
                for (SkillInstallTransaction.Phase phase : CRASH_PHASES) {
                    Path scenario = Files.createDirectory(runRoot.resolve(scope.name().toLowerCase()
                            + "-" + phase.name().toLowerCase()));
                    Path projectRoot = Files.createDirectory(scenario.resolve("project"));
                    Path isolatedUser = Files.createDirectory(scenario.resolve("home"));
                    Path metadataRoot = Files.createDirectory(scenario.resolve("metadata"));
                    Path childTemp = Files.createDirectory(scenario.resolve("tmp"));
                    Path owner = scope == CodexSkillScope.PROJECT ? projectRoot : isolatedUser;
                    System.setProperty("user.home", isolatedUser.toString());
                    Project project = projectAt(projectRoot);
                    Path target = scope.targetPath(owner);
                    SkillInstallMetadataStore store = new SkillInstallMetadataStore(owner, scope, metadataRoot);
                    Path childLog = scenario.resolve("child.log");

                    Process child = startCrashChild(scope, owner, metadataRoot, childTemp, isolatedUser, phase, childLog);
                    try {
                        assertTrue("Crash child JVM must finish", child.waitFor(30, TimeUnit.SECONDS));
                        assertEquals(Files.readString(childLog), 73, child.exitValue());
                    } finally {
                        if (child.isAlive()) child.destroyForcibly();
                    }

                    assertTrue("The child must leave a durable transaction journal", Files.exists(store.journalFile()));
                    if (phase == SkillInstallTransaction.Phase.OLD_BACKED_UP) {
                        assertFalse("The target is absent between the two directory renames", Files.exists(target));
                    }

                    CodexSkillInstallService service = new CodexSkillInstallService(project, metadataRoot);
                    CodexSkillOperationResult restored = background(
                            () -> service.restore(scope, new EmptyProgressIndicator()));
                    assertTrue("The production restore API must restore the previous complete state", restored.changedFiles());
                    assertFalse("Recovery does not commit a new-version update", restored.committed());
                    assertEquals(CodexSkillStatus.State.UPDATE_AVAILABLE, restored.status().state());
                    assertEquals("1.7.1", restored.status().installedVersion());
                    assertFiles(baseline.files(), target);
                    SkillInstallMetadata metadata = store.read().orElseThrow();
                    assertEquals("1.7.1", metadata.skillVersion());
                    assertEquals("v1.7.1", metadata.releaseTag());
                    assertEquals("", metadata.clientVersion());
                    assertFalse(Files.exists(store.journalFile()));
                    assertNoTransactionDirectories(target.getParent(), store.directory());
                    record(checks, scope, "fresh-jvm-halt-" + phase.name().toLowerCase() + "-production-restore");
                }
            }
            passed = true;
        } finally {
            restoreUserHome(previousUserHome);
            Files.writeString(output.resolve("jvm-crash-recovery.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(Map.of(
                            "passed", passed,
                            "checks", checks,
                            "source", "bundled plugin resource plus local fixture metadata",
                            "scopeCount", CODEX_SCOPES.size(),
                            "crashPhaseCountPerScope", CRASH_PHASES.size(),
                            "actualJvmCrashTested", true,
                            "actualIdeRestartTested", false)));
        }
    }

    public void testBundledInstallUpdateAndRealCodexForBothScopes() throws Exception {
        Path output = requiredPath("DOC_VIEW_ACCEPTANCE_OUTPUT");
        Path cli = CodexClientProbe.checkedExecutable(requiredPath("DOC_VIEW_ACCEPTANCE_CODEX"));
        Files.createDirectories(output);
        Path runRoot = Files.createTempDirectory(output, "bundled-client-").toRealPath();
        Path projectRoot = Files.createDirectory(runRoot.resolve("project"));
        Path isolatedUser = discoveryHome(runRoot);
        Path metadataRoot = Files.createDirectory(runRoot.resolve("metadata"));
        initializeLocalProject(projectRoot);
        Project project = projectAt(projectRoot);
        BundledSkillPackage bundled = BundledSkillPackage.load();
        String previousUserHome = System.getProperty("user.home");
        List<Map<String, Object>> checks = new ArrayList<>();
        Map<String, String> clientVersions = new LinkedHashMap<>();
        boolean passed = false;
        try {
            System.setProperty("user.home", isolatedUser.toString());
            for (CodexSkillScope scope : CODEX_SCOPES) {
                Path owner = scope == CodexSkillScope.PROJECT ? projectRoot : isolatedUser;
                Path target = scope.targetPath(owner);
                Path otherTarget = scope == CodexSkillScope.PROJECT
                        ? CodexSkillScope.USER.targetPath(isolatedUser)
                        : CodexSkillScope.PROJECT.targetPath(projectRoot);
                Map<String, String> otherBefore = hashes(otherTarget);
                SkillInstallMetadataStore store = new SkillInstallMetadataStore(owner, scope, metadataRoot);
                CodexSkillInstallService service = new CodexSkillInstallService(project, metadataRoot);

                CodexSkillStatus initial = background(
                        () -> service.checkForUpdates(scope, new EmptyProgressIndicator()));
                assertEquals(CodexSkillStatus.State.NOT_INSTALLED, initial.state());
                assertNotNull(initial.lastSuccessfulCheckAt());
                assertFalse(Files.exists(target));
                assertFalse(Files.exists(store.metadataFile()));
                assertFalse(Files.exists(store.lockFile()));
                assertTrue(Files.exists(store.lastCheckFile()));
                byte[] lastCheckBeforeDiagnosis = Files.readAllBytes(store.lastCheckFile());
                record(checks, scope, "local-check-needs-no-cli-or-network");

                CodexSkillInstallService.CodexDiscovery absent = background(
                        () -> service.diagnoseCodex(scope, List.of(cli), new EmptyProgressIndicator()));
                assertEquals(CodexSkillInstallService.CodexDiscovery.State.VERSION_ONLY, absent.state());
                assertAtLeastCodex0171(absent.version());
                assertEquals(cli.toRealPath(), absent.executable());
                clientVersions.put(scope.name(), absent.version());
                assertFalse(Files.exists(target));
                assertFalse(Files.exists(store.metadataFile()));
                assertFalse(Files.exists(store.lockFile()));
                assertTrue(Arrays.equals(lastCheckBeforeDiagnosis, Files.readAllBytes(store.lastCheckFile())));
                record(checks, scope, "explicit-version-diagnosis-before-install");

                CodexSkillOperationResult installed = background(
                        () -> service.install(scope, new EmptyProgressIndicator()));
                assertTrue(installed.committed());
                assertEquals(CodexSkillStatus.State.CURRENT, installed.status().state());
                assertEquals(bundled.manifest().skillVersion(), installed.status().installedVersion());
                assertFiles(bundled.files(), target);
                SkillInstallMetadata installedMetadata = store.read().orElseThrow();
                assertEquals(scope, installedMetadata.scope());
                assertEquals(target.toString(), installedMetadata.targetPath());
                assertEquals(SkillReleaseManifest.BUNDLED_SOURCE, installedMetadata.releaseTag());
                assertEquals("", installedMetadata.clientVersion());
                assertEquals(otherBefore, hashes(otherTarget));
                record(checks, scope, "bundled-install");

                Map<String, byte[]> olderFiles = withMarker(bundled.files(),
                        "\n<!-- Isolated previous installation. -->\n");
                SkillFixtureFactory.Fixture older = SkillFixtureFactory.fixture("1.7.1", olderFiles);
                writeSeededInstallation(scope, target, store, older);
                assertEquals(CodexSkillStatus.State.UPDATE_AVAILABLE,
                        background(() -> service.checkForUpdates(scope, new EmptyProgressIndicator())).state());

                CodexSkillOperationResult updated = background(
                        () -> service.update(scope, new EmptyProgressIndicator()));
                assertTrue(updated.committed());
                assertEquals(CodexSkillStatus.State.CURRENT, updated.status().state());
                assertEquals(bundled.manifest().skillVersion(), updated.status().installedVersion());
                assertFiles(bundled.files(), target);
                byte[] metadataBeforeDiagnosis = Files.readAllBytes(store.metadataFile());
                byte[] lastCheckBeforeInstalledDiagnosis = Files.readAllBytes(store.lastCheckFile());
                byte[] lockBeforeDiagnosis = readIfPresent(store.lockFile());
                Map<String, String> installedTreeBeforeDiagnosis = hashes(target);

                CodexSkillInstallService.CodexDiscovery discovered = background(
                        () -> service.diagnoseCodex(scope, List.of(cli), new EmptyProgressIndicator()));
                assertEquals(CodexSkillInstallService.CodexDiscovery.State.DISCOVERED, discovered.state());
                assertAtLeastCodex0171(discovered.version());
                assertEquals(absent.version(), discovered.version());
                assertEquals(cli.toRealPath(), discovered.executable());
                clientVersions.put(scope.name(), discovered.version());
                assertEquals(installedTreeBeforeDiagnosis, hashes(target));
                assertTrue(Arrays.equals(metadataBeforeDiagnosis, Files.readAllBytes(store.metadataFile())));
                assertTrue(Arrays.equals(lastCheckBeforeInstalledDiagnosis, Files.readAllBytes(store.lastCheckFile())));
                assertTrue(Arrays.equals(lockBeforeDiagnosis, readIfPresent(store.lockFile())));
                assertEquals(otherBefore, hashes(otherTarget));
                record(checks, scope, "bundled-update-and-explicit-real-codex-skills-list");

                Files.writeString(target.resolve("SKILL.md"), "\nUser-owned edit.\n", StandardCharsets.UTF_8,
                        StandardOpenOption.APPEND);
                Map<String, String> modifiedTree = hashes(target);
                byte[] metadataBeforeConflict = Files.readAllBytes(store.metadataFile());
                assertEquals(CodexSkillStatus.State.MODIFIED_CONFLICT,
                        background(() -> service.checkForUpdates(scope, new EmptyProgressIndicator())).state());
                CodexSkillOperationResult rejected = background(
                        () -> service.update(scope, new EmptyProgressIndicator()));
                assertFalse(rejected.committed());
                assertEquals(modifiedTree, hashes(target));
                assertTrue(Arrays.equals(metadataBeforeConflict, Files.readAllBytes(store.metadataFile())));
                assertEquals(otherBefore, hashes(otherTarget));
                assertFalse(Files.exists(store.journalFile()));
                assertNoTransactionDirectories(target.getParent(), store.directory());
                record(checks, scope, "modified-skill-is-preserved-and-scopes-remain-isolated");
            }
            passed = true;
        } finally {
            restoreUserHome(previousUserHome);
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("passed", passed);
            report.put("minimumCodexVersion", "0.171.0");
            report.put("minimumCheckUsesNumericVersionCore", true);
            report.put("clientVersions", clientVersions);
            report.put("skillSource", "bundled plugin JAR resource");
            report.put("checks", checks);
            report.put("isolatedRoot", runRoot.toString());
            report.put("actualJvmCrashTested", false);
            report.put("disposableNativeWindowsProfileUsed", !isolatedUser.startsWith(runRoot));
            report.put("externalReleaseSourceUsed", false);
            report.put("releaseManifestOrArchiveInputUsed", false);
            Files.writeString(output.resolve("real-codex-lifecycle.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(report));
        }
    }

    private static Path discoveryHome(Path runRoot) throws IOException {
        String selectedProfile = System.getenv("DOC_VIEW_ACCEPTANCE_WINDOWS_PROFILE");
        if (java.io.File.separatorChar != '\\' || selectedProfile == null || selectedProfile.isBlank()) {
            return Files.createDirectory(runRoot.resolve("home"));
        }
        Path profile = requiredPath("DOC_VIEW_ACCEPTANCE_WINDOWS_PROFILE").toRealPath();
        assertEquals("Use a disposable Windows account with its native home",
                Path.of(System.getProperty("user.home")).toRealPath(), profile);
        assertFalse("The disposable profile must have no .agents directory before this test",
                Files.exists(profile.resolve(".agents"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
        return profile;
    }

    private static Process startCrashChild(CodexSkillScope scope, Path owner, Path metadataRoot, Path childTemp,
                                           Path isolatedUser, SkillInstallTransaction.Phase phase, Path childLog)
            throws IOException {
        String classpath = System.getProperty("docview.acceptance.classpath");
        if (classpath == null || classpath.isBlank()) {
            throw new IllegalStateException("The opt-in acceptance test classpath is unavailable");
        }
        String executable = Path.of(System.getProperty("java.home"), "bin",
                java.io.File.separatorChar == '\\' ? "java.exe" : "java").toString();
        ProcessBuilder builder = new ProcessBuilder(executable,
                "-Duser.home=" + isolatedUser,
                "-Djava.io.tmpdir=" + childTemp,
                "-cp", classpath,
                SkillCrashProcess.class.getName(),
                scope.name(), owner.toString(), metadataRoot.toString(), phase.name())
                .directory(owner.toFile())
                .redirectErrorStream(true)
                .redirectOutput(childLog.toFile());
        isolateChildEnvironment(builder, isolatedUser, childTemp);
        return builder.start();
    }

    private static void isolateChildEnvironment(ProcessBuilder builder, Path home, Path temp) {
        Map<String, String> environment = builder.environment();
        environment.clear();
        String path = System.getenv("PATH");
        if (path != null) environment.put("PATH", path);
        environment.put("HOME", home.toString());
        environment.put("TMPDIR", temp.toString());
        environment.put("LANG", "en_US.UTF-8");
        if (java.io.File.separatorChar == '\\') {
            environment.put("USERPROFILE", home.toString());
            String systemRoot = System.getenv("SystemRoot");
            if (systemRoot != null) environment.put("SystemRoot", systemRoot);
        }
    }

    private static void writeSeededInstallation(CodexSkillScope scope, Path target,
                                                SkillInstallMetadataStore store,
                                                SkillFixtureFactory.Fixture fixture) throws IOException {
        if (Files.exists(target)) {
            try (var walk = Files.walk(target)) {
                for (Path path : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        Files.createDirectories(target);
        for (var entry : fixture.files().entrySet()) {
            Path destination = target.resolve(entry.getKey()).normalize();
            if (!destination.startsWith(target)) throw new IOException("Fixture path escaped isolated target");
            if (destination.getParent() != null) Files.createDirectories(destination.getParent());
            Files.write(destination, entry.getValue());
        }
        store.write(SkillInstallMetadata.from(scope, fixture.manifest(), "", target.toString(),
                java.time.Instant.now()));
    }

    private static void initializeLocalProject(Path projectRoot) throws Exception {
        Process git = new ProcessBuilder("git", "init", "--quiet", projectRoot.toString())
                .redirectErrorStream(true).start();
        try {
            assertTrue("Local git init must finish", git.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, git.exitValue());
        } finally {
            if (git.isAlive()) git.destroyForcibly();
        }
    }

    private static void assertAtLeastCodex0171(String version) {
        Matcher matcher = CODEX_VERSION.matcher(version);
        assertTrue("Expected a Codex CLI 0.171.0+ build, received: " + version, matcher.matches());
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        int patch = Integer.parseInt(matcher.group(3));
        assertTrue("Expected numeric Codex version >= 0.171.0, received: " + version,
                major > 0 || minor > 171 || minor == 171 && patch >= 0);
    }

    private static Path requiredPath(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing opt-in acceptance input: " + name);
        }
        return Path.of(value).toAbsolutePath().normalize();
    }

    private static void restoreUserHome(String previousUserHome) {
        if (previousUserHome == null) System.clearProperty("user.home");
        else System.setProperty("user.home", previousUserHome);
    }

    private static void record(List<Map<String, Object>> checks, CodexSkillScope scope, String name) {
        checks.add(Map.of("scope", scope.name(), "case", name, "passed", true));
    }

    private static Map<String, byte[]> withMarker(Map<String, byte[]> files, String marker) {
        Map<String, byte[]> result = new LinkedHashMap<>(files);
        String skill = new String(result.get("SKILL.md"), StandardCharsets.UTF_8) + marker;
        result.put("SKILL.md", skill.getBytes(StandardCharsets.UTF_8));
        return result;
    }

    private static Map<String, String> hashes(Path root) throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        if (Files.exists(root)) try (var walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                result.put(root.relativize(file).toString().replace(java.io.File.separatorChar, '/'),
                        SkillReleaseManifest.sha256(Files.readAllBytes(file)));
            }
        }
        return result;
    }

    private static byte[] readIfPresent(Path file) throws IOException {
        return Files.exists(file) ? Files.readAllBytes(file) : null;
    }

    private static void assertFiles(Map<String, byte[]> files, Path root) throws Exception {
        Map<String, String> expected = new LinkedHashMap<>();
        for (var entry : files.entrySet()) {
            expected.put(entry.getKey(), SkillReleaseManifest.sha256(entry.getValue()));
        }
        assertEquals(expected, hashes(root));
    }

    private static void assertNoTransactionDirectories(Path... roots) throws IOException {
        for (Path root : roots) {
            if (Files.exists(root)) try (var stream = Files.list(root)) {
                assertFalse(stream.anyMatch(path -> path.getFileName().toString().startsWith(".doc-view-skill-stage-")
                        || path.getFileName().toString().startsWith(".doc-view-skill-backup-")
                        || path.getFileName().toString().startsWith(".metadata-backup-")));
            }
        }
    }

    private static <T> T background(Callable<T> call) throws Exception {
        var result = new java.util.concurrent.CompletableFuture<T>();
        var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            try {
                result.complete(call.call());
            } catch (Throwable error) {
                failure.set(error);
                result.complete(null);
            }
        });
        T value = result.get(90, TimeUnit.SECONDS);
        if (failure.get() instanceof Exception cause) throw cause;
        if (failure.get() instanceof Error cause) throw cause;
        return value;
    }

    private static Project projectAt(Path root) {
        return (Project) Proxy.newProxyInstance(Project.class.getClassLoader(), new Class<?>[]{Project.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBasePath" -> root.toString();
                    case "getName", "toString" -> "isolated-skill-acceptance";
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }
}
