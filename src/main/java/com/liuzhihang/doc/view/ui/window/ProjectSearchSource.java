package com.liuzhihang.doc.view.ui.window;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.PsiMethod;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.EntryData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.IdentityData;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;

/** Resolves only the selected result's file in a committed background read action. */
final class ProjectSearchSource {
    private ProjectSearchSource() {}

    static @Nullable PsiMethod resolve(Project project, EntryData entry) {
        if (project.isDisposed() || DumbService.isDumb(project) || project.getBasePath() == null) return null;
        Path path = sourcePath(Path.of(project.getBasePath()), entry.source().path());
        if (path == null) return null;
        var file = LocalFileSystem.getInstance().findFileByNioFile(path);
        if (file == null || !file.isValid()) return null;
        return PsiManager.getInstance(project).findFile(file) instanceof PsiJavaFile javaFile
                ? match(javaFile, entry.identity()) : null;
    }

    static @Nullable Path sourcePath(Path base, String relative) {
        try {
            Path root = base.toRealPath();
            Path path = Path.of(relative);
            if (path.isAbsolute() || !path.normalize().equals(path) || path.startsWith("..")) return null;
            Path source = root.resolve(path);
            return source.startsWith(root) && source.equals(source.toRealPath()) ? source : null;
        } catch (IOException | InvalidPathException ignored) {
            return null;
        }
    }

    static @Nullable PsiMethod match(PsiJavaFile file, IdentityData id) {
        var module = ProjectFileIndex.getInstance(file.getProject()).getModuleForFile(file.getVirtualFile());
        if (module == null || module.isDisposed() || !id.module().equals(module.getName())) return null;
        var classes = new ArrayDeque<>(List.of(file.getClasses()));
        PsiMethod result = null;
        while (!classes.isEmpty()) {
            ProgressManager.checkCanceled();
            PsiClass owner = classes.removeFirst();
            classes.addAll(List.of(owner.getInnerClasses()));
            if (!id.qualifiedClass().equals(owner.getQualifiedName())) continue;
            for (PsiMethod method : owner.findMethodsByName(id.methodName(), false)) {
                ProgressManager.checkCanceled();
                if (method.isConstructor() || !method.isValid() || !matchesParameters(method, id.parameterTypes())) continue;
                if (result != null) return null;
                result = method;
            }
        }
        return result;
    }

    private static boolean matchesParameters(PsiMethod method, List<String> expected) {
        var parameters = method.getParameterList().getParameters();
        if (parameters.length != expected.size()) return false;
        for (int i = 0; i < parameters.length; i++) {
            var type = parameters[i].getType();
            if (!type.isValid() || !expected.get(i).equals(type.getCanonicalText())) return false;
        }
        return true;
    }
}
