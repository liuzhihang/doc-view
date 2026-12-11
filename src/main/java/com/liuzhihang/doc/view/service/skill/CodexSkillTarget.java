package com.liuzhihang.doc.view.service.skill;

import com.intellij.openapi.project.Project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Canonical owner root and fixed destination for a Skill installation choice. */
record CodexSkillTarget(CodexSkillScope scope, Path ownerRoot, Path targetPath) {
    static CodexSkillTarget resolve(Project project, CodexSkillScope scope) throws IOException {
        String rawRoot = ownerPath(project, scope);
        if (rawRoot == null || rawRoot.isBlank()) {
            throw new IOException(scope.isGlobal()
                    ? "The current user home directory could not be determined."
                    : "Open a local project before using Project Skill scope.");
        }
        return forOwnerRoot(Path.of(rawRoot), scope);
    }

    static CodexSkillTarget forOwnerRoot(Path path, CodexSkillScope scope) throws IOException {
        if (!path.isAbsolute() || !Files.isDirectory(path)) {
            throw new IOException("The selected Skill scope does not have a local directory.");
        }
        Path root = path.toRealPath();
        return new CodexSkillTarget(scope, root, scope.targetPath(root));
    }

    static Path displayPath(Project project, CodexSkillScope scope) {
        String rawRoot = ownerPath(project, scope);
        Path root = rawRoot == null || rawRoot.isBlank() ? Path.of(".") : Path.of(rawRoot);
        return scope.targetPath(root.toAbsolutePath().normalize());
    }

    private static String ownerPath(Project project, CodexSkillScope scope) {
        return scope.isGlobal() ? System.getProperty("user.home") : project == null ? null : project.getBasePath();
    }

    Path discoveryRoot() {
        return scope.discoveryRoot(ownerRoot);
    }
}
