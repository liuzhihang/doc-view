package com.liuzhihang.doc.view.utils;

import com.intellij.openapi.progress.ProcessCanceledException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Operates on rendered files only. No PSI access or UI work while reading or publishing bytes. */
final class BatchMarkdownExportWriter {

    private BatchMarkdownExportWriter() {
    }

    record Result(List<String> names, int written, int failureIndex, boolean cancelled, boolean unsaved) {
        int skipped() {
            return names.size() - written - (failureIndex < 0 ? 0 : 1);
        }
    }

    private record Existing(Object fileKey, FileTime modified, Set<PosixFilePermission> permissions, String hash) {}

    static Result write(Path outputDirectory, List<BatchMarkdownExportFile> files, Runnable checkActive,
                        Predicate<List<String>> confirm) {
        List<String> names = files.stream().map(BatchMarkdownExportFile::fileName).toList();
        int written = 0;
        int current = 0;
        try (var drafts = new UnsavedDocumentOutputs()) {
            checkActive.run();
            Path directory = outputDirectory.toRealPath();
            var root = Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!root.isDirectory()) throw new IOException("Invalid destination");
            var existing = new LinkedHashMap<String, Existing>();
            var unique = new HashSet<String>();
            for (String name : names) {
                checkActive.run();
                if (!name.endsWith(".md") || name.contains("/") || name.contains("\\") || name.contains(":")
                        || !unique.add(BatchMarkdownExportFile.key(name))) {
                    throw new IOException("Invalid or duplicate target");
                }
                Path target = directory.resolve(name);
                if (drafts.contains(target)) return new Result(names, 0, current, false, true);
                Existing original = inspect(target, checkActive);
                if (original != null) existing.put(name, original);
                current++;
            }
            if (!existing.isEmpty() && !confirm.test(List.copyOf(existing.keySet()))) {
                return new Result(names, 0, -1, true, false);
            }
            for (current = 0; current < names.size(); current++) {
                checkActive.run();
                if (drafts.contains(directory.resolve(names.get(current)))) {
                    return new Result(names, 0, current, false, true);
                }
            }

            for (current = 0; current < files.size(); current++) {
                checkActive.run();
                var file = files.get(current);
                var now = Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!now.isDirectory() || !Objects.equals(root.fileKey(), now.fileKey())
                        || !directory.equals(outputDirectory.toRealPath())) {
                    throw new IOException("Destination changed");
                }
                if (!publish(directory, file, existing.get(file.fileName()), checkActive, drafts)) {
                    return new Result(names, written, current, false, true);
                }
                written++;
                // A fully written and verified file belongs to the completed subset even on cancellation.
                checkActive.run();
            }
            return new Result(names, written, -1, false, false);
        } catch (ProcessCanceledException cancelled) {
            return new Result(names, written, -1, true, false);
        } catch (IOException | SecurityException | UnsupportedOperationException failure) {
            return new Result(names, written, current, false, false);
        }
    }

    private static Existing inspect(Path target, Runnable checkActive) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            return null;
        }
        if (!attributes.isRegularFile() || !Files.isWritable(target)) throw new IOException("Target is not writable");
        var view = Files.getFileAttributeView(target, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        var permissions = view == null ? null : Set.copyOf(view.readAttributes().permissions());
        if (permissions != null && !permissions.contains(PosixFilePermission.OWNER_WRITE)
                && !permissions.contains(PosixFilePermission.GROUP_WRITE)
                && !permissions.contains(PosixFilePermission.OTHERS_WRITE)) {
            throw new IOException("Read-only permissions");
        }
        try (var input = Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[16384];
            for (int count; (count = input.read(buffer)) >= 0; ) {
                checkActive.run();
                digest.update(buffer, 0, count);
            }
            return new Existing(attributes.fileKey(), attributes.lastModifiedTime(), permissions,
                    HexFormat.of().formatHex(digest.digest()));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static boolean publish(Path directory, BatchMarkdownExportFile file, Existing approved,
                                   Runnable checkActive, UnsavedDocumentOutputs drafts) throws IOException {
        Path target = directory.resolve(file.fileName());
        if (approved == null) {
            if (drafts.contains(target)) return false;
            writeNew(target, file.markdown(), checkActive);
            return true;
        }
        Path staged = Files.createTempFile(directory, ".doc-view-", ".tmp");
        try {
            Files.writeString(staged, file.markdown());
            if (approved.permissions() != null) Files.setPosixFilePermissions(staged, approved.permissions());
            checkActive.run();
            if (!approved.equals(inspect(target, checkActive))) throw new IOException("Target changed");
            checkActive.run();
            if (drafts.contains(target)) return false;
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static void writeNew(Path target, String markdown, Runnable checkActive) throws IOException {
        byte[] bytes = markdown.getBytes(StandardCharsets.UTF_8);
        BasicFileAttributes created = null;
        checkActive.run();
        try (var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
            created = Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            for (int offset = 0; offset < bytes.length; ) {
                checkActive.run();
                int length = Math.min(64 * 1024, bytes.length - offset);
                output.write(bytes, offset, length);
                offset += length;
            }
        } catch (IOException | ProcessCanceledException failure) {
            // Never remove a competing file, including one that replaced our partial output.
            if (created != null && created.fileKey() != null) {
                try {
                    if (matchesCreated(target, created, bytes, true)) Files.deleteIfExists(target);
                } catch (IOException | SecurityException cleanup) {
                    failure.addSuppressed(cleanup);
                }
            }
            throw failure;
        }
        if (!matchesCreated(target, created, bytes, false)) {
            throw new IOException("New file changed during export");
        }
    }

    private static boolean matchesCreated(Path target, BasicFileAttributes created, byte[] expected,
                                          boolean allowPrefix) throws IOException {
        var current = Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!current.isRegularFile() || !Objects.equals(created.fileKey(), current.fileKey())
                || (created.fileKey() == null && !created.creationTime().equals(current.creationTime()))
                || current.size() > expected.length || (!allowPrefix && current.size() != expected.length)) return false;
        try (var input = Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)) {
            byte[] buffer = new byte[16384];
            int offset = 0;
            for (int count; (count = input.read(buffer)) >= 0; ) {
                if (count > expected.length - offset
                        || !Arrays.equals(expected, offset, offset + count, buffer, 0, count)) return false;
                offset += count;
            }
            if (offset != current.size()) return false;
        }
        var latest = Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return latest.isRegularFile() && Objects.equals(current.fileKey(), latest.fileKey())
                && current.creationTime().equals(latest.creationTime()) && current.size() == latest.size()
                && current.lastModifiedTime().equals(latest.lastModifiedTime());
    }
}
