package com.liuzhihang.doc.view.service.skill;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.time.Instant;

/** Immutable local installation state for one MCP / AI settings target. */
public record CodexSkillStatus(
        @NotNull State state,
        @NotNull String message,
        @NotNull Path targetPath,
        @NotNull String installedVersion,
        @NotNull String availableVersion,
        @NotNull CodexSkillScope scope,
        @Nullable Instant lastSuccessfulCheckAt) {

    public enum State {
        UNKNOWN,
        UNSUPPORTED_SCOPE,
        NOT_INSTALLED,
        CURRENT,
        UPDATE_AVAILABLE,
        UNMANAGED_CONFLICT,
        MODIFIED_CONFLICT,
        RECOVERY_PENDING,
        RECOVERY_BLOCKED,
        RESTORED_CANCELLED,
        ERROR
    }

    public static CodexSkillStatus unknown(CodexSkillScope scope, Path targetPath) {
        return new CodexSkillStatus(State.UNKNOWN, "", targetPath, "", "", scope, null);
    }
}
