package com.liuzhihang.doc.view.utils;

import com.intellij.openapi.progress.ProcessCanceledException;
import junit.framework.TestCase;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

public final class BatchExportOverwriteTest extends TestCase {

    private Path outputDirectory;

    @Override
    protected void setUp() throws Exception {
        outputDirectory = Files.createTempDirectory("doc-view-batch-export-test-");
    }

    @Override
    protected void tearDown() throws Exception {
        if (outputDirectory != null && Files.exists(outputDirectory)) {
            try (var paths = Files.walk(outputDirectory)) {
                for (Path path : paths.sorted((a, b) -> b.getNameCount() - a.getNameCount()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    public void testConfirmedBatchWriteReplacesInsteadOfAppending() throws Exception {
        Path target = outputDirectory.resolve("DocView.md");
        Files.writeString(target, "old document\n", StandardCharsets.UTF_8);

        BatchMarkdownExportWriter.write(outputDirectory,
                List.of(new BatchMarkdownExportFile("DocView.md", "current document\n")),
                () -> {}, names -> true);

        assertEquals("current document\n", Files.readString(target));
    }

    public void testAllTargetsAreValidatedBeforeAnyBatchWrite() throws Exception {
        Path firstTarget = outputDirectory.resolve("first.md");
        Path invalidTarget = outputDirectory.resolve("invalid.md");
        Files.writeString(firstTarget, "old first\n", StandardCharsets.UTF_8);
        Files.createDirectory(invalidTarget);

        var result = BatchMarkdownExportWriter.write(outputDirectory, List.of(
                new BatchMarkdownExportFile("first.md", "new first\n"),
                new BatchMarkdownExportFile("invalid.md", "new invalid\n")
        ), () -> {}, names -> true);
        assertEquals(1, result.failureIndex());
        assertEquals(0, result.written());
        assertEquals(1, result.skipped());
        assertEquals("old first\n", Files.readString(firstTarget));
    }

    public void testOneConfirmationCoversOnlyExistingFilesAndDecliningCancelsAll() throws Exception {
        var files = files();
        Files.writeString(outputDirectory.resolve("one.md"), "old");
        Files.writeString(outputDirectory.resolve("three.md"), "old");
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var result = BatchMarkdownExportWriter.write(outputDirectory, files, () -> {}, names -> {
            assertEquals(List.of("one.md", "three.md"), names);
            calls.incrementAndGet();
            return false;
        });
        assertTrue(result.cancelled());
        assertEquals(1, calls.get());
        assertEquals(3, result.skipped());
        assertFalse(Files.exists(outputDirectory.resolve("two.md")));
        assertEquals("old", Files.readString(outputDirectory.resolve("one.md")));
    }

    public void testTargetAppearingDuringConfirmationStopsBeforeOverwrite() throws Exception {
        Files.writeString(outputDirectory.resolve("one.md"), "old");
        var result = BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {}, names -> {
            writeExternal("two.md");
            return true;
        });
        assertEquals("external", Files.readString(outputDirectory.resolve("two.md")));
        assertEquals(1, result.failureIndex());
        assertFalse(Files.exists(outputDirectory.resolve("three.md")));
    }

    public void testApprovedTargetEditedDuringConfirmationIsPreserved() throws Exception {
        Files.writeString(outputDirectory.resolve("one.md"), "old");
        var result = BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {}, names -> {
            writeExternal("one.md");
            return true;
        });
        assertEquals(0, result.failureIndex());
        assertEquals("external", Files.readString(outputDirectory.resolve("one.md")));
        assertFalse(Files.exists(outputDirectory.resolve("two.md")));
    }

    public void testSymlinkAndPathTraversalAreRejectedBeforeAnyPublish() throws Exception {
        Path link = outputDirectory.resolve("two.md");
        Files.createSymbolicLink(link, Path.of("one.md"));
        assertEquals(1, BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {},
                names -> true).failureIndex());
        assertTrue(Files.isSymbolicLink(link));
        assertFalse(Files.exists(outputDirectory.resolve("one.md")));
        assertEquals(0, BatchMarkdownExportWriter.write(outputDirectory, List.of(
                new BatchMarkdownExportFile("../escape.md", "bad")), () -> {},
                names -> true).failureIndex());
    }

    public void testCancelBetweenFilesReportsPublishedSubset() throws Exception {
        var result = BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {
            if (outputDirectory.resolve("one.md").toFile().length() == 1) throw new ProcessCanceledException();
        }, names -> false);
        assertTrue(result.cancelled());
        assertEquals(1, result.written());
        assertEquals(2, result.skipped());
        assertEquals(-1, result.failureIndex());
        assertEquals("1", Files.readString(outputDirectory.resolve("one.md")));
        assertFalse(Files.exists(outputDirectory.resolve("two.md")));
        try (var paths = Files.list(outputDirectory)) {
            assertEquals(1, paths.count());
        }
    }

    public void testCancellationDuringNewFileWriteOnlyRemovesOurOwnIncompleteFile() throws Exception {
        Path output = outputDirectory.resolve("one.md");
        for (boolean replace : List.of(false, true)) {
            var result = BatchMarkdownExportWriter.write(outputDirectory,
                    List.of(new BatchMarkdownExportFile("one.md", "x".repeat(100_000))), () -> {
                        if (output.toFile().length() == 0) return;
                        if (replace) {
                            try {
                                Files.move(output, outputDirectory.resolve("moved.md"));
                                writeExternal("one.md");
                            } catch (java.io.IOException error) {
                                throw new AssertionError(error);
                            }
                        }
                        throw new ProcessCanceledException();
                    }, names -> false);
            assertTrue(result.cancelled());
            assertEquals(0, result.written());
            if (replace) assertEquals("external", Files.readString(output));
            else assertFalse(Files.exists(output));
        }
    }

    public void testSafeNamesRemainSingleSegmentsAndKeepNaturalTitles() {
        assertEquals("DocView", BatchMarkdownExportFile.base(".."));
        assertEquals("_NUL", BatchMarkdownExportFile.base("NUL."));
        assertEquals("_com1.txt", BatchMarkdownExportFile.base("com1.txt"));
        assertEquals("_escape", BatchMarkdownExportFile.base("../escape"));
        assertEquals("hello_world", BatchMarkdownExportFile.base("hello\nworld"));
        assertEquals("查看用户", BatchMarkdownExportFile.base(" 查看用户 "));
        assertEquals(BatchMarkdownExportFile.key("café"), BatchMarkdownExportFile.key("CAFE\u0301"));
    }

    public void testReadOnlyTargetFailsBeforeConfirmationAndBeforeWritingAnyFiles() throws Exception {
        if (!outputDirectory.getFileSystem().supportedFileAttributeViews().contains("posix")) return;
        Path target = Files.writeString(outputDirectory.resolve("two.md"), "keep");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("r--r--r--"));
        var result = BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {}, names -> {
            throw new AssertionError("A read-only target cannot be approved");
        });
        assertEquals(1, result.failureIndex());
        assertEquals(0, result.written());
        assertFalse(Files.exists(outputDirectory.resolve("one.md")));
        assertEquals("keep", Files.readString(target));
    }

    public void testApprovedWritableTargetKeepsItsPosixPermissions() throws Exception {
        if (!outputDirectory.getFileSystem().supportedFileAttributeViews().contains("posix")) return;
        Path target = Files.writeString(outputDirectory.resolve("one.md"), "keep");
        var mode = PosixFilePermissions.fromString("rw-r-----");
        Files.setPosixFilePermissions(target, mode);
        var result = BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {}, names -> true);
        assertEquals(3, result.written());
        assertEquals(mode, Files.getPosixFilePermissions(target));
    }

    public void testChangedPermissionsInvalidateConfirmedTarget() throws Exception {
        if (!outputDirectory.getFileSystem().supportedFileAttributeViews().contains("posix")) return;
        Path target = Files.writeString(outputDirectory.resolve("one.md"), "keep");
        for (String mode : List.of("rw-r--r--", "r--r--r--")) {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-------"));
            var result = BatchMarkdownExportWriter.write(outputDirectory, files(), () -> {}, names -> {
                try {
                    Files.setPosixFilePermissions(target, PosixFilePermissions.fromString(mode));
                } catch (java.io.IOException error) {
                    throw new AssertionError(error);
                }
                return true;
            });
            assertEquals(0, result.failureIndex());
            assertEquals("keep", Files.readString(target));
            assertEquals(mode, PosixFilePermissions.toString(Files.getPosixFilePermissions(target)));
            assertFalse(Files.exists(outputDirectory.resolve("two.md")));
        }
    }

    public void testNewTargetReplacedWithIdenticalBytesIsNotReportedAsOurFile() throws Exception {
        verifyExternalChange(true);
    }

    public void testNewTargetEditedInPlaceIsNotReportedAsOurFile() throws Exception {
        verifyExternalChange(false);
    }

    public void testCancellationAfterFinalWriteCountsTheVerifiedFile() throws Exception {
        String body = "a".repeat(48_000);
        Path target = outputDirectory.resolve("one.md");
        var result = BatchMarkdownExportWriter.write(outputDirectory, List.of(
                new BatchMarkdownExportFile("one.md", body), new BatchMarkdownExportFile("two.md", "2")), () -> {
            if (target.toFile().length() == body.length()) throw new ProcessCanceledException();
        }, names -> false);
        assertTrue(result.cancelled());
        assertEquals(1, result.written());
        assertEquals(1, result.skipped());
        assertEquals(body, Files.readString(target));
        assertFalse(Files.exists(outputDirectory.resolve("two.md")));
    }

    private void verifyExternalChange(boolean replace) throws Exception {
        String body = "x".repeat(100_000);
        Path output = outputDirectory.resolve("one.md");
        var changed = new java.util.concurrent.atomic.AtomicBoolean();
        var result = BatchMarkdownExportWriter.write(outputDirectory, List.of(
                new BatchMarkdownExportFile("one.md", body), new BatchMarkdownExportFile("two.md", "2")), () -> {
            if (output.toFile().length() == 0 || !changed.compareAndSet(false, true)) return;
            try {
                if (replace) {
                    Files.move(output, outputDirectory.resolve("moved.md"));
                    Files.writeString(output, body);
                } else {
                    Files.writeString(output, "y", java.nio.file.StandardOpenOption.WRITE);
                }
            } catch (java.io.IOException error) {
                throw new AssertionError(error);
            }
        }, names -> false);
        assertTrue(changed.get());
        assertEquals(0, result.failureIndex());
        assertEquals(0, result.written());
        assertEquals(1, result.skipped());
        assertEquals(replace ? body : "y" + body.substring(1), Files.readString(output));
        assertFalse(Files.exists(outputDirectory.resolve("two.md")));
    }

    private void writeExternal(String name) {
        try {
            Files.writeString(outputDirectory.resolve(name), "external");
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    private static List<BatchMarkdownExportFile> files() {
        return List.of(new BatchMarkdownExportFile("one.md", "1"),
                new BatchMarkdownExportFile("two.md", "2"),
                new BatchMarkdownExportFile("three.md", "3"));
    }
}
