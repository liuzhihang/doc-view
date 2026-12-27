package com.liuzhihang.doc.view.utils;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.EditorFactory;
import com.intellij.openapi.editor.event.DocumentEvent;
import com.intellij.openapi.editor.event.DocumentListener;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VFileProperty;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks local editor drafts for the lifetime of one export, without loading or saving documents. */
public final class UnsavedDocumentOutputs implements AutoCloseable {
    private final Set<Document> edits = ConcurrentHashMap.newKeySet();
    private final Disposable lifetime;
    private final Map<String, Set<Document>> byName = new HashMap<>();

    public UnsavedDocumentOutputs() {
        if (ApplicationManager.getApplication() == null) {
            lifetime = null;
            return;
        }
        lifetime = Disposer.newDisposable();
        EditorFactory.getInstance().getEventMulticaster().addDocumentListener(new DocumentListener() {
            @Override
            public void documentChanged(@NotNull DocumentEvent event) {
                edits.add(event.getDocument());
            }
        }, lifetime);
        edits.addAll(java.util.List.of(FileDocumentManager.getInstance().getUnsavedDocuments()));
    }

    /** Resolve directory aliases even if the file is open through a different project. */
    public static Set<Path> current() {
        var outputs = new HashSet<Path>();
        for (var document : FileDocumentManager.getInstance().getUnsavedDocuments()) {
            Path path = localOutput(document);
            if (path != null) outputs.add(canonical(path));
        }
        return outputs;
    }

    private static @Nullable Path localOutput(Document document) {
        var file = FileDocumentManager.getInstance().getFile(document);
        if (file == null || !file.isInLocalFileSystem()) return null;
        String extension = file.getExtension();
        return "md".equalsIgnoreCase(extension) || "json".equalsIgnoreCase(extension) ? file.toNioPath() : null;
    }

    private static Path canonical(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException unavailable) {
            return path;
        }
    }

    private static String key(Path path) {
        return BatchMarkdownExportFile.key(path.getFileName().toString());
    }

    /** A recursive directory refresh can miss replacements until a file watcher catches up. */
    public static void refreshWritten(Path root, List<String> written) {
        if (written.isEmpty()) return;
        var system = LocalFileSystem.getInstance();
        var manager = FileDocumentManager.getInstance();
        var clean = new ArrayList<VirtualFile>();
        for (String name : written) {
            var file = system.findFileByPathIfCached(FileUtil.toSystemIndependentName(root.resolve(name).toString()));
            if (file == null || !file.isValid() || file.isDirectory() || file.is(VFileProperty.SYMLINK)) continue;
            var document = manager.getCachedDocument(file);
            if (document != null && !manager.isDocumentUnsaved(document)) clean.add(file);
        }
        if (!clean.isEmpty()) system.refreshFiles(clean, false, false, null);
    }

    /** Only process new edits between writes. The listener never performs IO on the EDT. */
    public boolean contains(Path target) {
        if (!edits.isEmpty()) {
            for (Document edit : edits) {
                edits.remove(edit);
                var path = localOutput(edit);
                if (path != null) byName.computeIfAbsent(key(canonical(path)), ignored -> new HashSet<>()).add(edit);
            }
        }
        if (byName.isEmpty()) return false;
        // A folded name only narrows the candidates. Let the target filesystem decide case and directory aliases.
        for (Document document : byName.getOrDefault(key(target), Set.of())) {
            if (!FileDocumentManager.getInstance().isDocumentUnsaved(document)) continue;
            Path path = localOutput(document);
            if (path == null) continue;
            if (target.equals(path)) return true;
            try {
                if (Files.isSameFile(path, target)) return true;
            } catch (IOException unavailable) {
                // A new destination need not have a file identity yet.
            }
        }
        return false;
    }

    @Override
    public void close() {
        if (lifetime != null) Disposer.dispose(lifetime);
    }
}
