package com.liuzhihang.doc.view.service.skill;

import java.nio.file.Path;

/** Fixed installation choices for project and global Agent Skills. */
public enum CodexSkillScope {
    PROJECT(false, ".agents/skills"),
    USER(true, ".agents/skills"),
    CLAUDE_PROJECT(false, ".claude/skills"),
    CLAUDE_USER(true, ".claude/skills"),
    ANTIGRAVITY_USER(true, ".gemini/config/skills");

    private final boolean global;
    private final Path relativeRoot;

    CodexSkillScope(boolean global, String relativeRoot) {
        this.global = global;
        this.relativeRoot = Path.of(relativeRoot);
    }

    public boolean supportsCodexDiscovery() {
        return this == PROJECT || this == USER;
    }

    boolean isGlobal() {
        return global;
    }

    Path discoveryRoot(Path ownerRoot) {
        return ownerRoot.resolve(relativeRoot);
    }

    Path targetPath(Path ownerRoot) {
        return discoveryRoot(ownerRoot).resolve("doc-view");
    }

    Path globalStateRoot(Path ownerRoot) {
        return ownerRoot.resolve(relativeRoot.getName(0)).resolve(".doc-view-skill-state");
    }

    int parentDepth() {
        return relativeRoot.getNameCount();
    }
}
