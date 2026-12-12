package com.liuzhihang.doc.view.provider;

import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.impl.EditorTabTitleProvider;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.export.ProjectDocumentExporter;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/** Keeps the editor and file name intact while making adjacent API tabs readable. */
public final class ProjectDocumentTabTitleProvider implements EditorTabTitleProvider {
    private static final Pattern PAGE_NAME = Pattern.compile("[A-Za-z0-9._-]{3,97}-[a-f0-9]{64}\\.md");
    private static final Pattern JAVA_NAME = Pattern.compile("\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*");
    private static final Pattern TYPE_QUALIFIER = Pattern.compile(
            "(?<!\\p{javaJavaIdentifierPart})\\p{javaJavaIdentifierPart}++\\.(?!\\.)");
    private static final Pattern UNSAFE_TEXT = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final int NAME_BUDGET = 48 - ".() · 000000".length();

    @Override
    public @Nullable String getEditorTabTitle(@NotNull Project project, @NotNull VirtualFile file) {
        if (!file.isInLocalFileSystem() || !file.isValid() || !file.getName().endsWith(".md")
                || !PAGE_NAME.matcher(file.getName()).matches()) return null;
        String base = project.getBasePath();
        VirtualFile parent = file.getParent();
        if (base == null || parent == null || !FileUtil.pathsEqual(parent.getPath(),
                base + "/" + ProjectDocumentIndexService.DOCUMENT_ROOT + "/apis")) return null;

        Document document = FileDocumentManager.getInstance().getCachedDocument(file);
        if (document == null) return null;
        ProjectDocumentIdentity id = ProjectDocumentExporter.pageIdentityForDisplay(document.getImmutableCharSequence());
        if (id == null) return null;

        String type = StringUtil.getShortName(id.qualifiedClassName());
        if (!JAVA_NAME.matcher(type).matches() || !JAVA_NAME.matcher(id.methodName()).matches()
                || UNSAFE_TEXT.matcher(type).find() || UNSAFE_TEXT.matcher(id.displaySignature()).find()
                || !file.getName().equals(id.pageFileName())) return null;

        // Reserve room for both names, then let short fields donate their space to the others.
        int methodSpace = Math.min(10, length(id.methodName()));
        int parameterSpace = NAME_BUDGET - Math.min(16, length(type)) - methodSpace;
        String parameters = TYPE_QUALIFIER.matcher(String.join(", ", id.parameterTypes())).replaceAll("");
        String args = shorten(parameters, parameterSpace);
        int nameSpace = NAME_BUDGET - length(args);
        String owner = shorten(type, nameSpace - methodSpace);
        String method = shorten(id.methodName(), nameSpace - length(owner));
        return owner + "." + method + "(" + args + ") · " + id.sha256().substring(0, 6);
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String shorten(String value, int limit) {
        if (length(value) <= limit) return value;
        int first = limit / 2;
        int last = limit - first - 1;
        return value.substring(0, value.offsetByCodePoints(0, first)) + "…"
                + value.substring(value.offsetByCodePoints(value.length(), -last));
    }
}
