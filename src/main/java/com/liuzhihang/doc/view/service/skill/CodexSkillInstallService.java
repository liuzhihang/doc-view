package com.liuzhihang.doc.view.service.skill;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBuildInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

import static com.liuzhihang.doc.view.service.skill.CodexSkillStatus.State;

/** Background operations for the plugin's bundled Agent Skill and optional Codex discovery. */
@Service(Service.Level.PROJECT)
public final class CodexSkillInstallService {
    private static final Path CHATGPT_CLI = Path.of(
            "/Applications/ChatGPT.app/Contents/Resources/codex-cli/bin/codex");

    private final Project project;
    private final CodexClientProbe clientProbe = new CodexClientProbe();
    private final Path metadataStorageRoot;

    public CodexSkillInstallService(@NotNull Project project) {
        this(project, null);
    }

    CodexSkillInstallService(@NotNull Project project, @Nullable Path metadataStorageRoot) {
        this.project = project;
        this.metadataStorageRoot = metadataStorageRoot;
    }

    public static @NotNull CodexSkillInstallService getInstance(@NotNull Project project) {
        return project.getService(CodexSkillInstallService.class);
    }

    /** Returns the selected destination without inspecting or creating it. */
    public static @NotNull Path targetPath(@NotNull Project project, @NotNull CodexSkillScope scope) {
        return CodexSkillTarget.displayPath(project, scope);
    }

    public synchronized @NotNull CodexSkillStatus checkForUpdates(@NotNull CodexSkillScope scope,
                                                                   @NotNull ProgressIndicator indicator) {
        requireBackgroundThread();
        try {
            return inspect(select(scope), indicator).status();
        } catch (IOException | RuntimeException failure) {
            return failed(scope, failure);
        }
    }

    public synchronized @NotNull CodexSkillOperationResult install(@NotNull CodexSkillScope scope,
                                                                    @NotNull ProgressIndicator indicator) {
        return installOrUpdate(scope, indicator, State.NOT_INSTALLED);
    }

    public synchronized @NotNull CodexSkillOperationResult update(@NotNull CodexSkillScope scope,
                                                                   @NotNull ProgressIndicator indicator) {
        return installOrUpdate(scope, indicator, State.UPDATE_AVAILABLE);
    }

    public synchronized @NotNull CodexSkillOperationResult restore(@NotNull CodexSkillScope scope,
                                                                    @NotNull ProgressIndicator indicator) {
        requireBackgroundThread();
        try {
            Selection selected = select(scope);
            CodexSkillStatus current = inspect(selected, indicator).status();
            if (current.state() != State.RECOVERY_PENDING) {
                return new CodexSkillOperationResult(current, false);
            }
            indicator.checkCanceled();
            CodexSkillTarget target = selected.target();
            if (!SkillInstallTransaction.recoverPending(target.ownerRoot(), target.targetPath(), selected.store())) {
                return new CodexSkillOperationResult(status(target, State.RECOVERY_BLOCKED,
                        "Skill recovery could not verify a complete state. The recovery materials were preserved.",
                        "", "", null), false);
            }
            try {
                return new CodexSkillOperationResult(checkForUpdates(scope, indicator), true);
            } catch (ProcessCanceledException cancelled) {
                return new CodexSkillOperationResult(status(target, State.RESTORED_CANCELLED, "", "", "", null), true);
            }
        } catch (IOException | RuntimeException failure) {
            return new CodexSkillOperationResult(failed(scope, failure), false);
        }
    }

    private CodexSkillOperationResult installOrUpdate(CodexSkillScope scope, ProgressIndicator indicator,
                                                      State requiredState) {
        requireBackgroundThread();
        try {
            Selection selected = select(scope);
            Inspection checked = inspect(selected, indicator);
            if (checked.status().state() != requiredState) {
                return new CodexSkillOperationResult(checked.status(), false);
            }
            CodexSkillTarget target = selected.target();
            BundledSkillPackage bundled = checked.bundled();
            SkillInstallTransaction transaction = new SkillInstallTransaction(scope, target.ownerRoot(),
                    target.targetPath(), selected.store(), bundled.manifest(), bundled.files(), "",
                    DocViewBuildInfo.version(), indicator);
            SkillInstallTransaction.Outcome outcome = transaction.execute();
            CodexSkillStatus result = outcome.recoveryPending()
                    ? status(target, State.RECOVERY_PENDING, "The Skill transaction needs recovery.",
                            checked.status().installedVersion(), checked.status().availableVersion(),
                            checked.status().lastSuccessfulCheckAt())
                    : status(target, State.CURRENT, "", bundled.manifest().skillVersion(),
                            bundled.manifest().skillVersion(), checked.status().lastSuccessfulCheckAt());
            return new CodexSkillOperationResult(result, outcome.filesChanged(), outcome.committed());
        } catch (SkillInstallTransaction.RecoveryPendingException pending) {
            return new CodexSkillOperationResult(new CodexSkillStatus(State.RECOVERY_PENDING, pending.getMessage(),
                    targetPath(project, scope), "", "", scope, null), true);
        } catch (IOException | RuntimeException failure) {
            return new CodexSkillOperationResult(failed(scope, failure), false);
        }
    }

    private Inspection inspect(Selection selected, ProgressIndicator indicator) throws IOException {
        indicator.checkCanceled();
        CodexSkillTarget target = selected.target();
        Path path = target.targetPath();
        if (Files.isSymbolicLink(path)) {
            return new Inspection(status(target, State.UNMANAGED_CONFLICT,
                    "The Skill target is a symbolic link and was left untouched.", "", "", null), null);
        }
        SkillInstallMetadataStore.rejectPathLinks(path);
        SkillInstallMetadataStore store = selected.store();
        Path journal = store.journalFile();
        SkillInstallMetadataStore.rejectPathLinks(journal);
        if (Files.exists(journal, LinkOption.NOFOLLOW_LINKS)) {
            return new Inspection(status(target, State.RECOVERY_PENDING, "", "", "", null), null);
        }
        SkillLastCheckStore checks = new SkillLastCheckStore(store.lastCheckFile());
        Instant previousCheck = checks.read().orElse(null);
        SkillInstallMetadata metadata;
        try {
            metadata = store.read().orElse(null);
        } catch (IOException corrupt) {
            return new Inspection(status(target, State.MODIFIED_CONFLICT,
                    "The installation record could not be read.", "", "", previousCheck), null);
        }
        if (metadata != null && (metadata.scope() != target.scope() || !metadata.targetPath().equals(path.toString()))) {
            return new Inspection(status(target, State.MODIFIED_CONFLICT,
                    "The installation record belongs to a different Skill target.",
                    metadata.skillVersion(), "", previousCheck), null);
        }
        boolean installed = Files.exists(path, LinkOption.NOFOLLOW_LINKS);
        if (installed && metadata == null) {
            return new Inspection(status(target, State.UNMANAGED_CONFLICT, "", "", "", previousCheck), null);
        }
        if (installed && !SkillTreeVerifier.matches(path, metadata)) {
            return new Inspection(status(target, State.MODIFIED_CONFLICT,
                    "The Skill differs from the installation record.", metadata.skillVersion(), "", previousCheck), null);
        }

        BundledSkillPackage bundled = BundledSkillPackage.load();
        SkillReleaseManifest manifest = bundled.manifest();
        State state = !installed ? State.NOT_INSTALLED
                : manifest.canReplace(metadata) ? State.UPDATE_AVAILABLE : State.CURRENT;
        indicator.checkCanceled();
        Instant now = Instant.now();
        checks.write(now);
        return new Inspection(status(target, state, "", installed ? metadata.skillVersion() : "",
                manifest.skillVersion(), now), bundled);
    }

    public record CodexDiscovery(State state, String version, @Nullable Path executable) {
        public enum State { MISSING, FAILED, VERSION_ONLY, DISCOVERED, NOT_DISCOVERED }
    }

    /** Checks an explicitly requested Codex client without changing installation state. */
    public @NotNull CodexDiscovery diagnoseCodex(@NotNull CodexSkillScope scope, @NotNull List<Path> candidates,
                                                 @NotNull ProgressIndicator indicator) {
        requireBackgroundThread();
        if (!scope.supportsCodexDiscovery() || project.isDisposed()) {
            return new CodexDiscovery(CodexDiscovery.State.FAILED, "", null);
        }
        for (Path candidate : candidates) {
            indicator.checkCanceled();
            String version = "";
            try {
                Path projectRoot = CodexSkillTarget.resolve(project, CodexSkillScope.PROJECT).ownerRoot();
                version = clientProbe.version(candidate, projectRoot, indicator);
                CodexSkillTarget target = CodexSkillTarget.resolve(project, scope);
                SkillInstallMetadataStore.rejectPathLinks(target.targetPath());
                if (!Files.isRegularFile(target.targetPath().resolve("SKILL.md"), LinkOption.NOFOLLOW_LINKS)) {
                    return new CodexDiscovery(CodexDiscovery.State.VERSION_ONLY, version, candidate);
                }
                boolean found = clientProbe.discover(candidate, projectRoot, target, indicator).discovered();
                return new CodexDiscovery(found ? CodexDiscovery.State.DISCOVERED : CodexDiscovery.State.NOT_DISCOVERED,
                        version, candidate);
            } catch (IOException | SecurityException failure) {
                if (!version.isEmpty() || candidate.equals(candidates.getLast())) {
                    return new CodexDiscovery(CodexDiscovery.State.FAILED, version, candidate);
                }
            }
        }
        return new CodexDiscovery(CodexDiscovery.State.MISSING, "", null);
    }

    /** PATH takes precedence over the optional ChatGPT app bundle. Call only for explicit diagnostics. */
    public static @NotNull List<Path> codexExecutableCandidates() {
        LinkedHashSet<Path> candidates = new LinkedHashSet<>();
        String path = System.getenv().getOrDefault("PATH", "");
        String executableName = File.separatorChar == '\\' ? "codex.exe" : "codex";
        for (String entry : path.split(Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) continue;
            try {
                candidates.add(CodexClientProbe.checkedExecutable(Path.of(entry).resolve(executableName)));
            } catch (IOException | RuntimeException invalid) {
                // Ignore missing executables and malformed PATH entries.
            }
        }
        if (File.separatorChar == '/') {
            try {
                candidates.add(CodexClientProbe.checkedExecutable(CHATGPT_CLI));
            } catch (IOException | SecurityException missing) {
                // The app bundle is optional.
            }
        }
        return List.copyOf(candidates);
    }

    private Selection select(CodexSkillScope scope) throws IOException {
        if (project.isDisposed()) throw new UnsupportedScopeException("The project has closed.");
        CodexSkillTarget target;
        try {
            target = CodexSkillTarget.resolve(project, scope);
        } catch (IOException unavailable) {
            throw new UnsupportedScopeException(unavailable.getMessage());
        }
        SkillInstallMetadataStore store = metadataStorageRoot == null
                ? new SkillInstallMetadataStore(target.ownerRoot(), scope)
                : new SkillInstallMetadataStore(target.ownerRoot(), scope, metadataStorageRoot);
        return new Selection(target, store);
    }

    private CodexSkillStatus failed(CodexSkillScope scope, Throwable failure) {
        if (failure instanceof ProcessCanceledException cancelled) throw cancelled;
        return new CodexSkillStatus(failure instanceof UnsupportedScopeException ? State.UNSUPPORTED_SCOPE : State.ERROR,
                failure.getMessage() == null ? "" : failure.getMessage(), targetPath(project, scope), "", "", scope, null);
    }

    private static CodexSkillStatus status(CodexSkillTarget target, State state, String message,
                                           String installed, String available, Instant checkedAt) {
        return new CodexSkillStatus(state, message, target.targetPath(), installed, available, target.scope(), checkedAt);
    }

    private static void requireBackgroundThread() {
        if (ApplicationManager.getApplication().isDispatchThread()
                || ApplicationManager.getApplication().isReadAccessAllowed()) {
            throw new IllegalStateException("Skill operations require a background task without read access");
        }
    }

    private record Selection(CodexSkillTarget target, SkillInstallMetadataStore store) {}

    private record Inspection(CodexSkillStatus status, @Nullable BundledSkillPackage bundled) {}

    private static final class UnsupportedScopeException extends IOException {
        private UnsupportedScopeException(String message) { super(message); }
    }
}
