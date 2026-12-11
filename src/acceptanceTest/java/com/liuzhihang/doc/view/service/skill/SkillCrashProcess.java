package com.liuzhihang.doc.view.service.skill;

import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.liuzhihang.doc.view.DocViewBuildInfo;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Test-only child JVM. Halts without rollback so the production restore API can recover the journal. */
public final class SkillCrashProcess {
    private static final String BASELINE_MARKER =
            "\n<!-- Isolated crash recovery baseline. -->\n";
    private static final String UPDATE_MARKER =
            "\n<!-- Isolated crash recovery update. -->\n";

    public static void main(String[] args) throws Exception {
        CodexSkillScope scope = CodexSkillScope.valueOf(args[0]);
        Path owner = Path.of(args[1]).toRealPath();
        Path target = scope.targetPath(owner);
        SkillInstallMetadataStore store = new SkillInstallMetadataStore(owner, scope, Path.of(args[2]));
        SkillFixtureFactory.Fixture baseline = SkillFixtureFactory.fixture("1.7.1",
                markedFiles(BundledSkillPackage.load().files(), BASELINE_MARKER));
        var indicator = new EmptyProgressIndicator(ModalityState.nonModal());
        var installed = new SkillInstallTransaction(scope, owner, target, store, baseline.manifest(),
                baseline.files(), "", DocViewBuildInfo.version(), indicator).execute();
        if (!installed.committed()) throw new IllegalStateException("Baseline install failed");

        SkillFixtureFactory.Fixture update = SkillFixtureFactory.fixture("1.7.2",
                markedFiles(baseline.files(), UPDATE_MARKER));
        SkillInstallTransaction.Phase stop = SkillInstallTransaction.Phase.valueOf(args[3]);
        new SkillInstallTransaction(scope, owner, target, store, update.manifest(), update.files(),
                "", DocViewBuildInfo.version(), indicator, phase -> {
                    if (phase == stop) Runtime.getRuntime().halt(73);
                }).execute();
        throw new IllegalStateException("Crash phase was not reached");
    }

    private static java.util.Map<String, byte[]> markedFiles(java.util.Map<String, byte[]> files, String marker) {
        java.util.Map<String, byte[]> result = new java.util.LinkedHashMap<>(files);
        String skill = new String(result.get("SKILL.md"), StandardCharsets.UTF_8) + marker;
        result.put("SKILL.md", skill.getBytes(StandardCharsets.UTF_8));
        return result;
    }
}
