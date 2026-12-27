package com.liuzhihang.doc.view.service.export;

import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;

import com.liuzhihang.doc.view.service.document.DocumentStoreLocks;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.*;
import com.liuzhihang.doc.view.service.document.ProjectDocumentFormat;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.utils.UnsavedDocumentOutputs;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.StandardOpenOption;
import java.nio.file.FileAlreadyExistsException;
import java.time.Duration;
import java.time.Instant;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CharacterCodingException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.function.BooleanSupplier;

/**
 * Publishes PSI-free API pages into a project directory.
 */
public final class ProjectDocumentExporter {

    private static final Pattern PAGE_MARKER = Pattern.compile(
            "^<!-- doc-view-page:v1 identity=([A-Za-z0-9_-]+) sha256=([a-f0-9]{64}) -->\\n");
    private static final Pattern INDEX_MARKER = Pattern.compile(
            "^<!-- doc-view-index:v1 sha256=([a-f0-9]{64}) -->\\n");
    private static final String OUTPUT_ROOT = "docs/doc-view";
    private static final String API_DIRECTORY = OUTPUT_ROOT + "/apis";
    private static final String INDEX_PATH = OUTPUT_ROOT + "/index.md";
    private static final String JSON_INDEX_PATH = OUTPUT_ROOT + "/index.json";
    private static final long MAX_PAGE_BYTES = 1024 * 1024;
    private static final long MAX_INDEX_BYTES = 32 * 1024 * 1024;
    private final ExportObserver observer;

    /** A bounded, in-memory label hint only. Ownership and body checks still run on the export and query paths. */
    public static ProjectDocumentIdentity pageIdentityForDisplay(CharSequence text) {
        Matcher marker = PAGE_MARKER.matcher(text).region(0, Math.min(text.length(), 8192));
        return marker.find() ? ProjectDocumentIdentity.decode(marker.group(1)) : null;
    }

    public ProjectDocumentExporter() {
        this(new ExportObserver() {
        });
    }

    ProjectDocumentExporter(ExportObserver observer) {
        this.observer = Objects.requireNonNull(observer, "observer");
    }

    public ProjectDocumentExportResult export(Path projectRoot, ProjectDocumentSnapshot snapshot) throws IOException {
        return export(projectRoot, snapshot, new EmptyProgressIndicator());
    }

    public ProjectDocumentExportResult export(Path projectRoot, ProjectDocumentSnapshot snapshot,
                                              ProgressIndicator indicator) throws IOException {
        return export(projectRoot, snapshot, indicator, () -> true, () -> {}, index -> {});
    }

    /** index.json is the commit point; the callback installs the already validated immutable snapshot. */
    public ProjectDocumentExportResult export(Path projectRoot, ProjectDocumentSnapshot snapshot,
                                              ProgressIndicator indicator, BooleanSupplier publicationAllowed,
                                              Runnable checkInputs, Consumer<IndexData> onCommitted) throws IOException {
        return export(projectRoot, snapshot, indicator, publicationAllowed, checkInputs, onCommitted, null);
    }

    ProjectDocumentExportResult export(Path projectRoot, ProjectDocumentSnapshot snapshot,
                                       ProgressIndicator indicator, BooleanSupplier publicationAllowed,
                                       Runnable checkInputs, Consumer<IndexData> onCommitted,
                                       ProjectDocumentReview.Approval approval) throws IOException {
        Objects.requireNonNull(projectRoot, "projectRoot");
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(indicator, "indicator");
        Objects.requireNonNull(publicationAllowed, "publicationAllowed");
        Objects.requireNonNull(checkInputs, "checkInputs");
        Objects.requireNonNull(onCommitted, "onCommitted");
        checkPublication(indicator, publicationAllowed, checkInputs);
        Path root = projectRoot.toRealPath();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Project root is not a directory");
        }
        List<ProjectDocumentPage> pages = normalizePages(snapshot.pages());
        List<String> conflicts = preflight(root, pages, indicator);
        if (!conflicts.isEmpty()) {
            throw new ProjectDocumentConflictException(conflicts);
        }
        try (DocumentStoreLocks.Lease lease = DocumentStoreLocks.tryAcquireWrite(root, indicator, Duration.ofSeconds(1))) {
            if (lease == null) {
                throw busy();
            }
            ensureDirectory(root.resolve("docs"));
            validateExistingOutputDirectories(root);
            ensureDirectory(root.resolve(OUTPUT_ROOT));
            validateExistingOutputDirectories(root);
            ensureDirectory(root.resolve(API_DIRECTORY));
            validateOutputDirectories(root);
            Path lockPath = root.resolve(OUTPUT_ROOT).resolve(".doc-view.lock");
            if (Files.exists(lockPath, LinkOption.NOFOLLOW_LINKS)
                    && (Files.isSymbolicLink(lockPath) || !Files.isRegularFile(lockPath, LinkOption.NOFOLLOW_LINKS))) {
                throw new ProjectDocumentConflictException(List.of(OUTPUT_ROOT + "/.doc-view.lock"));
            }
            // Keep the lock inode after release: deleting it lets another IDE lock a different inode.
            try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                FileLock lock;
                try {
                    lock = channel.tryLock();
                } catch (OverlappingFileLockException overlap) {
                    throw busy();
                }
                if (lock == null) {
                    throw busy();
                }
                try (lock; var drafts = new UnsavedDocumentOutputs()) {
                    checkPublication(indicator, publicationAllowed, checkInputs);
                    return publish(root, snapshot, pages, indicator, publicationAllowed, checkInputs, onCommitted, approval, drafts);
                }
            }
        }
    }

    private static ProjectDocumentQueryException busy() {
        return new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.BUSY,
                "Project documentation is being generated");
    }

    private static void checkPublication(ProgressIndicator indicator, BooleanSupplier allowed, Runnable checkInputs) {
        indicator.checkCanceled();
        if (!allowed.getAsBoolean()) {
            throw new ProcessCanceledException();
        }
        checkInputs.run();
    }

    /** Encode using the publisher's exact rules, without retaining generated files or acquiring a write lock. */
    static String previewId(Path root, ProjectDocumentSnapshot snapshot, List<ProjectDocumentPage> pages,
                            ProgressIndicator indicator) throws IOException {
        List<String> conflicts = preflight(root, pages, indicator);
        if (!conflicts.isEmpty()) throw new ProjectDocumentConflictException(conflicts);
        IndexData index = prepare(root, snapshot, pages, indicator::checkCanceled, (path, content) -> {});
        ProjectDocumentFormat.writeIndex(index);
        return index.snapshotId();
    }

    private static IndexData prepare(Path canonicalRoot, ProjectDocumentSnapshot snapshot,
                                     List<ProjectDocumentPage> sortedPages, Runnable checkActive,
                                     BiConsumer<String, byte[]> output) {
        List<EntryData> entries = new ArrayList<>();
        for (ProjectDocumentPage page : sortedPages) {
            checkActive.run();
            String markdownPath = "apis/" + page.identity().pageFileName();
            String detailPath = markdownPath.substring(0, markdownPath.length() - 3) + ".json";
            byte[] markdown = markedContent("page", page.identity().canonicalForm(),
                    sourceHeader(canonicalRoot, page.identity()) + pageMarkdown(page.markdown()));
            if (markdown.length > MAX_PAGE_BYTES) {
                throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.LIMIT_EXCEEDED,
                        "Generated Markdown exceeds the page limit", markdownPath);
            }
            byte[] detail = ProjectDocumentFormat.writeApi(page.data());
            output.accept(OUTPUT_ROOT + "/" + markdownPath, markdown);
            output.accept(OUTPUT_ROOT + "/" + detailPath, detail);
            ApiData data = page.data();
            entries.add(new EntryData(data.apiId(), data.identity(), data.name(), data.description(), data.framework(),
                    data.httpMethod(), data.httpPath(), data.tags(), data.source(),
                    new FileData(markdownPath, sha256(markdown)), new FileData(detailPath, sha256(detail))));
        }
        byte[] markdownIndex = markedIndex(indexBody(canonicalRoot, sortedPages));
        if (markdownIndex.length > MAX_INDEX_BYTES) {
            throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.LIMIT_EXCEEDED,
                    "Generated Markdown index exceeds the index limit", "index.md");
        }
        output.accept(INDEX_PATH, markdownIndex);
        IndexData candidate = new IndexData("", Instant.now().toString(), snapshot.producerVersion(),
                snapshot.generatorFingerprint(), snapshot.hasUnsavedDocuments(),
                new FileData("index.md", sha256(markdownIndex)), entries);
        String snapshotId = ProjectDocumentFormat.computeSnapshotId(candidate);
        return new IndexData(snapshotId, candidate.generatedAt(), candidate.producerVersion(),
                candidate.generatorFingerprint(), candidate.hasUnsavedDocuments(), candidate.markdownIndex(), entries);
    }

    private ProjectDocumentExportResult publish(Path canonicalRoot, ProjectDocumentSnapshot snapshot,
                                                List<ProjectDocumentPage> sortedPages, ProgressIndicator indicator,
                                                BooleanSupplier publicationAllowed, Runnable checkInputs,
                                                Consumer<IndexData> onCommitted,
                                                ProjectDocumentReview.Approval approval,
                                                UnsavedDocumentOutputs drafts) throws IOException {
        LinkedHashMap<String, byte[]> contents = new LinkedHashMap<>();
        IndexData index = prepare(canonicalRoot, snapshot, sortedPages,
                () -> checkPublication(indicator, publicationAllowed, checkInputs), contents::put);
        if (approval != null) approval.checkCandidate(index.snapshotId(), snapshot.skippedCount());
        Path previousIndex = canonicalRoot.resolve(JSON_INDEX_PATH);
        if (Files.isRegularFile(previousIndex, LinkOption.NOFOLLOW_LINKS) && Files.size(previousIndex) <= MAX_INDEX_BYTES) {
            try {
                IndexData previous = ProjectDocumentFormat.readIndex(readBounded(previousIndex));
                if (index.snapshotId().equals(previous.snapshotId())) {
                    index = previous;
                }
            } catch (IllegalArgumentException ignored) {
                // Ownership is checked below. An unknown owned schema may be explicitly regenerated.
            }
        }
        contents.put(JSON_INDEX_PATH, ProjectDocumentFormat.writeIndex(index));
        // Capture before validating ownership. A file created during preflight is then a conflict,
        // never an accepted original that a later atomic move may replace.
        validateOutputDirectories(canonicalRoot);
        Map<Path, TargetState> expectedTargets = snapshotTargets(canonicalRoot, contents.keySet(), indicator);
        List<String> conflicts = preflight(canonicalRoot, sortedPages, indicator);
        if (!conflicts.isEmpty()) {
            throw new ProjectDocumentConflictException(conflicts);
        }
        if (approval != null) verifyBaseline(canonicalRoot, approval.baseline(), expectedTargets, indicator);
        Map<Path, byte[]> changed = new LinkedHashMap<>();
        List<String> unchanged = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : contents.entrySet()) {
            Path target = canonicalRoot.resolve(entry.getKey());
            TargetState state = expectedTargets.get(target);
            if (state.exists() && MessageDigest.isEqual(state.bytes(), entry.getValue())) {
                unchanged.add(entry.getKey());
            } else {
                changed.put(target, entry.getValue());
            }
        }
        checkDrafts(canonicalRoot, changed.keySet(), drafts, indicator);
        List<StagedFile> staged = new ArrayList<>();
        // Capture page-level statistics under both writer locks, before target states change during publication.
        int createdPages = 0;
        int updatedPages = 0;
        int unchangedPages = 0;
        boolean previousIndexExisted = expectedTargets.get(previousIndex).exists();
        for (ProjectDocumentPage page : sortedPages) {
            String markdownPath = OUTPUT_ROOT + "/apis/" + page.identity().pageFileName();
            Path markdownTarget = canonicalRoot.resolve(markdownPath);
            Path detailTarget = canonicalRoot.resolve(markdownPath.substring(0, markdownPath.length() - 3) + ".json");
            if (!expectedTargets.get(markdownTarget).exists() && !expectedTargets.get(detailTarget).exists()) createdPages++;
            else if (changed.containsKey(markdownTarget) || changed.containsKey(detailTarget)) updatedPages++;
            else unchangedPages++;
        }
        try {
            for (Map.Entry<Path, byte[]> entry : changed.entrySet()) {
                checkPublication(indicator, publicationAllowed, checkInputs);
                validateOutputDirectories(canonicalRoot);
                Path temporary = Files.createTempFile(entry.getKey().getParent(), ".doc-view-", ".tmp");
                staged.add(new StagedFile(entry.getKey(), temporary, entry.getValue(), relative(canonicalRoot, entry.getKey())));
                Files.write(temporary, entry.getValue());
            }
            observer.afterStaging(canonicalRoot);
            checkDrafts(canonicalRoot, changed.keySet(), drafts, indicator);
            if (approval != null) approval.checkOutputEdits();
            checkPublication(indicator, publicationAllowed, checkInputs);
            validateOutputDirectories(canonicalRoot);
            conflicts = changedTargets(canonicalRoot, expectedTargets);
            if (!conflicts.isEmpty()) {
                throw new ProjectDocumentConflictException(conflicts);
            }
        } catch (IOException | RuntimeException | Error throwable) {
            List<String> leftovers = cleanup(canonicalRoot, staged);
            if (!leftovers.isEmpty()) {
                throw new ProjectDocumentTemporaryCleanupException(leftovers, throwable);
            }
            throw throwable;
        }
        List<String> published = new ArrayList<>();
        StagedFile current = null;
        try {
            // LinkedHashMap insertion order guarantees that index.json is always the final move.
            for (StagedFile file : staged) {
                current = file;
                checkPublication(indicator, publicationAllowed, checkInputs);
                observer.beforeMove(file.relativePath());
                checkPublication(indicator, publicationAllowed, checkInputs);
                validateOutputDirectories(canonicalRoot);
                if (!expectedTargets.get(file.target()).matches(file.target())) {
                    throw new ProjectDocumentConflictException(List.of(file.relativePath()));
                }
                if (file.relativePath().equals(JSON_INDEX_PATH)) {
                    conflicts = changedTargets(canonicalRoot, expectedTargets);
                    if (!conflicts.isEmpty()) {
                        throw new ProjectDocumentConflictException(conflicts);
                    }
                    checkPublication(indicator, publicationAllowed, checkInputs);
                }
                if (drafts.contains(file.target())) throw new ProjectDocumentConflictException(List.of(file.relativePath()));
                atomicReplace(file);
                published.add(file.relativePath());
                expectedTargets.put(file.target(), TargetState.of(file.content()));
                if (!file.relativePath().equals(JSON_INDEX_PATH)) {
                    observer.afterMove(file.relativePath());
                    checkPublication(indicator, publicationAllowed, checkInputs);
                }
            }
        } catch (IOException | RuntimeException exception) {
            List<String> leftovers = cleanup(canonicalRoot, staged);
            if (published.isEmpty()) {
                if (!leftovers.isEmpty()) {
                    throw new ProjectDocumentTemporaryCleanupException(leftovers, exception);
                }
                throw exception;
            }
            String failedPath = current == null || published.contains(current.relativePath())
                    ? null : current.relativePath();
            throw new ProjectDocumentPublishException(exception, published, failedPath, leftovers);
        }
        // A late cancellation cannot turn a committed generation into a cancelled result.
        try {
            onCommitted.accept(index);
        } catch (ProcessCanceledException lateCancellation) {
            // The final move already committed; only the optional derived-cache installation was interrupted.
        } catch (RuntimeException cacheFailure) {
            com.intellij.openapi.diagnostic.Logger.getInstance(ProjectDocumentExporter.class)
                    .warn("Project documents were committed but their derived cache could not be installed", cacheFailure);
        }
        return new ProjectDocumentExportResult(sortedPages.size(), published, unchanged, index.snapshotId(),
                previousIndexExisted, createdPages, updatedPages, unchangedPages);
    }

    private static void checkDrafts(Path root, Iterable<Path> targets, UnsavedDocumentOutputs drafts,
                                    ProgressIndicator indicator) throws ProjectDocumentConflictException {
        List<String> conflicts = new ArrayList<>();
        for (Path target : targets) {
            indicator.checkCanceled();
            if (drafts.contains(target)) conflicts.add(relative(root, target));
        }
        if (!conflicts.isEmpty()) throw new ProjectDocumentConflictException(conflicts.stream().sorted().toList());
    }

    static List<ProjectDocumentPage> normalizePages(List<ProjectDocumentPage> pages) {
        TreeMap<String, ProjectDocumentPage> byIdentity = new TreeMap<>();
        for (ProjectDocumentPage page : pages) {
            Objects.requireNonNull(page, "pages must not contain null");
            ProjectDocumentPage previous = byIdentity.putIfAbsent(page.identity().canonicalForm(), page);
            if (previous != null && (!previous.markdown().equals(page.markdown()) || !previous.data().equals(page.data()))) {
                throw new IllegalArgumentException("Duplicate project document identity has different content");
            }
        }
        return List.copyOf(byIdentity.values());
    }

    private static String sourceHeader(Path projectRoot, ProjectDocumentIdentity identity) {
        String sourceHref = relativeHref(projectRoot, projectRoot.resolve(API_DIRECTORY), identity.sourcePath());
        String sourceLabel = escapeMarkdown(identity.sourcePath());
        return "## Source\n\n[" + sourceLabel + "](" + sourceHref + ")\n\n";
    }

    public static String pageMarkdown(String markdown) {
        return markdown.isEmpty() || markdown.endsWith("\n") ? markdown : markdown + "\n";
    }

    /** Unwrap exactly one exported page after the index reader has verified its raw bytes. */
    public static String snapshotMarkdown(Path root, ProjectDocumentIdentity identity, String page) {
        String body = verifiedBody(identity, page);
        String header = sourceHeader(root, identity);
        if (body == null || !body.startsWith(header)) {
            throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.INDEX_INCONSISTENT,
                    "The selected Markdown does not match its page identity", "apis/" + identity.pageFileName());
        }
        return body.substring(header.length());
    }

    private static String indexBody(Path projectRoot, List<ProjectDocumentPage> pages) {
        StringBuilder body = new StringBuilder("# Doc View API Index\n\n")
                .append("Generated from the current project source by Doc View.\n\n");
        Path indexParent = projectRoot.resolve(INDEX_PATH).getParent();
        TreeMap<String, TreeMap<String, List<ProjectDocumentPage>>> byModuleAndClass = new TreeMap<>();
        for (ProjectDocumentPage page : pages) {
            ProjectDocumentIdentity identity = page.identity();
            byModuleAndClass.computeIfAbsent(identity.moduleName(), ignored -> new TreeMap<>())
                    .computeIfAbsent(identity.qualifiedClassName(), ignored -> new ArrayList<>())
                    .add(page);
        }
        Comparator<ProjectDocumentPage> byDisplaySignature = Comparator
                .comparing((ProjectDocumentPage page) -> page.identity().displaySignature())
                .thenComparing(page -> page.identity().canonicalForm());
        for (Map.Entry<String, TreeMap<String, List<ProjectDocumentPage>>> moduleEntry : byModuleAndClass.entrySet()) {
            body.append("## Module: ").append(inlineCode(moduleEntry.getKey())).append("\n\n");
            for (Map.Entry<String, List<ProjectDocumentPage>> classEntry : moduleEntry.getValue().entrySet()) {
                body.append("### ").append(inlineCode(classEntry.getKey())).append("\n\n");
                classEntry.getValue().sort(byDisplaySignature);
                for (ProjectDocumentPage page : classEntry.getValue()) {
                    ProjectDocumentIdentity identity = page.identity();
                    String sourceHref = relativeHref(projectRoot, indexParent, identity.sourcePath());
                    String pageHref = relativeHref(projectRoot, indexParent,
                            API_DIRECTORY + "/" + identity.pageFileName());
                    body.append("<!-- doc-view-entry:v1 identity=").append(identity.canonicalForm())
                            .append(" sha256=").append(identity.sha256()).append(" -->\n")
                            .append("- ").append(inlineCode(identity.displaySignature()))
                            .append(" · ").append(inlineCode(page.framework()))
                            .append(" · [Document](").append(pageHref).append(")")
                            .append(" · [Source](").append(sourceHref).append(")\n\n");
                }
            }
        }
        return body.toString();
    }

    private static String inlineCode(String value) {
        String delimiter = "`";
        while (value.contains(delimiter)) {
            delimiter += "`";
        }
        boolean needsPadding = value.startsWith(" ") || value.endsWith(" ")
                || value.startsWith("`") || value.endsWith("`");
        return delimiter + (needsPadding ? " " : "") + value + (needsPadding ? " " : "") + delimiter;
    }

    private static byte[] markedContent(String type, String canonicalIdentity, String body) {
        String marker = "<!-- doc-view-" + type + ":v1 identity=" + canonicalIdentity
                + " sha256=" + sha256(body.getBytes(StandardCharsets.UTF_8)) + " -->\n";
        return (marker + body).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] markedIndex(String body) {
        String marker = "<!-- doc-view-index:v1 sha256="
                + sha256(body.getBytes(StandardCharsets.UTF_8)) + " -->\n";
        return (marker + body).getBytes(StandardCharsets.UTF_8);
    }

    // Only confirmed reviews require the exact old snapshot. Direct generation retains its recovery semantics.
    private static void verifyBaseline(Path root, IndexData baseline, Map<Path, TargetState> targets,
                                       ProgressIndicator indicator) throws IOException {
        TargetState json = targets.get(root.resolve(JSON_INDEX_PATH));
        if (baseline == null) {
            if (json.exists() || targets.get(root.resolve(INDEX_PATH)).exists()) throw ProjectDocumentReview.stale();
            return;
        }
        if (!json.exists() || !MessageDigest.isEqual(json.content(), ProjectDocumentFormat.writeIndex(baseline))) {
            throw ProjectDocumentReview.stale();
        }
        verifyFile(root, baseline.markdownIndex(), targets);
        for (EntryData entry : baseline.entries()) {
            indicator.checkCanceled();
            verifyFile(root, entry.markdown(), targets);
            verifyFile(root, entry.detail(), targets);
        }
    }

    private static void verifyFile(Path root, FileData file, Map<Path, TargetState> targets) throws IOException {
        Path target = root.resolve(OUTPUT_ROOT).resolve(file.path());
        TargetState state = targets.get(target);
        // Removed pages still belong to the reviewed baseline, but are never publication targets.
        if (state == null && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) throw ProjectDocumentReview.stale();
        byte[] bytes = state == null ? readBounded(target) : state.content();
        if (bytes == null || !sha256(bytes).equals(file.sha256())) throw ProjectDocumentReview.stale();
    }

    private static List<String> preflight(Path projectRoot, List<ProjectDocumentPage> pages,
                                          ProgressIndicator indicator) throws IOException {
        List<String> conflicts = new ArrayList<>();
        checkDirectory(projectRoot, "docs", conflicts);
        checkDirectory(projectRoot, OUTPUT_ROOT, conflicts);
        checkDirectory(projectRoot, API_DIRECTORY, conflicts);
        if (!conflicts.isEmpty()) {
            return conflicts.stream().distinct().sorted().toList();
        }

        Path lock = projectRoot.resolve(OUTPUT_ROOT).resolve(".doc-view.lock");
        if (Files.exists(lock, LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(lock, LinkOption.NOFOLLOW_LINKS)) {
            conflicts.add(OUTPUT_ROOT + "/.doc-view.lock");
        }
        for (ProjectDocumentPage page : pages) {
            indicator.checkCanceled();
            String relativePath = API_DIRECTORY + "/" + page.identity().pageFileName();
            checkPageTarget(projectRoot.resolve(relativePath), page.identity(), relativePath, conflicts);
            String jsonPath = relativePath.substring(0, relativePath.length() - 3) + ".json";
            checkJsonTarget(projectRoot.resolve(jsonPath), "api", page.identity(), jsonPath, conflicts);
        }
        checkIndexTarget(projectRoot.resolve(INDEX_PATH), INDEX_PATH, conflicts);
        checkJsonTarget(projectRoot.resolve(JSON_INDEX_PATH), "index", null, JSON_INDEX_PATH, conflicts);
        return conflicts.stream().distinct().sorted().toList();
    }

    private static void checkJsonTarget(Path target, String kind, ProjectDocumentIdentity identity,
                                        String relative, List<String> conflicts) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (Files.isSymbolicLink(target) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                || Files.size(target) > (kind.equals("index") ? MAX_INDEX_BYTES : MAX_PAGE_BYTES)) {
            conflicts.add(relative);
            return;
        }
        try {
            ProjectDocumentFormat.validateOwnedJson(readBounded(target), kind, identity);
        } catch (IllegalArgumentException invalid) {
            conflicts.add(relative);
        }
    }

    private static Map<Path, TargetState> snapshotTargets(Path projectRoot,
                                                          Iterable<String> relativePaths,
                                                          ProgressIndicator indicator) throws IOException {
        Map<Path, TargetState> states = new LinkedHashMap<>();
        for (String relativePath : relativePaths) {
            indicator.checkCanceled();
            Path target = projectRoot.resolve(relativePath);
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                states.put(target, TargetState.absent());
            } else if (Files.isSymbolicLink(target)
                    || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new ProjectDocumentConflictException(List.of(relativePath));
            } else {
                states.put(target, TargetState.of(readBounded(target)));
            }
        }
        return states;
    }

    private static List<String> changedTargets(Path projectRoot, Map<Path, TargetState> expectedTargets)
            throws IOException {
        List<String> conflicts = new ArrayList<>();
        for (Map.Entry<Path, TargetState> entry : expectedTargets.entrySet()) {
            if (!entry.getValue().matches(entry.getKey())) {
                conflicts.add(relative(projectRoot, entry.getKey()));
            }
        }
        return conflicts.stream().distinct().sorted().toList();
    }

    private static void validateOutputDirectories(Path projectRoot) throws IOException {
        validateDirectories(projectRoot, true);
    }

    private static void validateExistingOutputDirectories(Path projectRoot) throws IOException {
        validateDirectories(projectRoot, false);
    }

    private static void validateDirectories(Path projectRoot, boolean requireAll) throws IOException {
        for (String relative : List.of("docs", OUTPUT_ROOT, API_DIRECTORY)) {
            Path directory = projectRoot.resolve(relative);
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
                if (requireAll) {
                    throw new IOException("Project documentation directory is missing: " + relative);
                }
                break;
            }
            if (Files.isSymbolicLink(directory)
                    || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Project documentation directory changed: " + relative);
            }
            Path realDirectory = directory.toRealPath();
            if (!realDirectory.startsWith(projectRoot)) {
                throw new IOException("Project documentation directory escapes the project: " + relative);
            }
        }
    }

    private static void checkDirectory(Path projectRoot, String relative, List<String> conflicts) {
        Path directory = projectRoot.resolve(relative);
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (Files.isSymbolicLink(directory) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            conflicts.add(relative);
        }
    }

    private static void checkPageTarget(Path target,
                                        ProjectDocumentIdentity expectedIdentity,
                                        String relative,
                                        List<String> conflicts) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (Files.isSymbolicLink(target) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            conflicts.add(relative);
            return;
        }
        if (Files.size(target) > (relative.equals(INDEX_PATH) ? MAX_INDEX_BYTES : MAX_PAGE_BYTES)) {
            conflicts.add(relative);
            return;
        }
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(readBounded(target))).toString();
        } catch (CharacterCodingException invalidUtf8) {
            conflicts.add(relative);
            return;
        }
        if (verifiedBody(expectedIdentity, content) == null) conflicts.add(relative);
    }

    private static String verifiedBody(ProjectDocumentIdentity identity, String content) {
        Matcher marker = PAGE_MARKER.matcher(content);
        if (!marker.find() || !marker.group(1).equals(identity.canonicalForm())) return null;
        String body = content.substring(marker.end());
        return marker.group(2).equals(sha256(body.getBytes(StandardCharsets.UTF_8))) ? body : null;
    }

    private static void checkIndexTarget(Path target, String relative, List<String> conflicts) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (Files.isSymbolicLink(target) || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            conflicts.add(relative);
            return;
        }
        if (Files.size(target) > (relative.equals(INDEX_PATH) ? MAX_INDEX_BYTES : MAX_PAGE_BYTES)) {
            conflicts.add(relative);
            return;
        }
        String content;
        try {
            content = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(readBounded(target))).toString();
        } catch (CharacterCodingException invalidUtf8) {
            conflicts.add(relative);
            return;
        }
        Matcher marker = INDEX_MARKER.matcher(content);
        if (!marker.find()) {
            conflicts.add(relative);
            return;
        }
        String body = content.substring(marker.end());
        if (!marker.group(1).equals(sha256(body.getBytes(StandardCharsets.UTF_8)))) {
            conflicts.add(relative);
        }
    }

    private static void ensureDirectory(Path directory) throws IOException {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            try {
                Files.createDirectory(directory);
            } catch (FileAlreadyExistsException raced) {
                // Another IDE may have created the same directory; validate it below.
            }
        }
        if (Files.isSymbolicLink(directory) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Project documentation path is not a regular directory: " + directory.getFileName());
        }
    }

    private static void atomicReplace(StagedFile file) throws IOException {
        try {
            Files.move(file.temporary(), file.target(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            throw new IOException("Atomic replacement is unavailable for " + file.relativePath(), exception);
        }
    }

    private static List<String> cleanup(Path projectRoot, List<StagedFile> staged) {
        List<String> leftovers = new ArrayList<>();
        for (StagedFile file : staged) {
            try {
                validateOutputDirectories(projectRoot);
                Files.deleteIfExists(file.temporary());
            } catch (IOException ignored) {
                leftovers.add(relative(projectRoot, file.temporary()));
            }
        }
        return leftovers.stream().distinct().sorted().toList();
    }

    private static byte[] readBounded(Path path) throws IOException {
        long limit = path.getFileName().toString().startsWith("index.") ? MAX_INDEX_BYTES : MAX_PAGE_BYTES;
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes((int) limit + 1);
            if (bytes.length > limit) {
                throw new IOException("Project document exceeds its size limit");
            }
            return bytes;
        }
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    private static String relativeHref(Path projectRoot, Path fromDirectory, String projectRelativeTarget) {
        Path target = projectRoot.resolve(projectRelativeTarget);
        String relative = fromDirectory.relativize(target).toString().replace('\\', '/');
        return percentEncodePath(relative);
    }

    private static String percentEncodePath(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        StringBuilder encoded = new StringBuilder(bytes.length);
        for (byte valueByte : bytes) {
            int valueUnsigned = valueByte & 0xff;
            if ((valueUnsigned >= 'a' && valueUnsigned <= 'z') || (valueUnsigned >= 'A' && valueUnsigned <= 'Z')
                    || (valueUnsigned >= '0' && valueUnsigned <= '9') || valueUnsigned == '-' || valueUnsigned == '_'
                    || valueUnsigned == '.' || valueUnsigned == '/' || valueUnsigned == '~') {
                encoded.append((char) valueUnsigned);
            } else {
                encoded.append('%').append(HexFormat.of().withUpperCase().toHexDigits((byte) valueUnsigned));
            }
        }
        return encoded.toString();
    }

    private static String escapeMarkdown(String value) {
        return value.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]");
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private record StagedFile(Path target, Path temporary, byte[] content, String relativePath) {
    }

    interface ExportObserver {
        default void afterStaging(Path projectRoot) throws IOException {
        }

        default void beforeMove(String relativePath) throws IOException {
        }

        default void afterMove(String relativePath) throws IOException {
        }
    }

    private record TargetState(boolean exists, byte[] content) {
        private TargetState {
            content = content == null ? null : content.clone();
        }

        private static TargetState absent() {
            return new TargetState(false, null);
        }

        private static TargetState of(byte[] content) {
            return new TargetState(true, content);
        }

        private byte[] bytes() {
            return content == null ? null : content.clone();
        }

        private boolean matches(Path target) throws IOException {
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                return !exists;
            }
            return exists && !Files.isSymbolicLink(target)
                    && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                    && MessageDigest.isEqual(content, readBounded(target));
        }
    }
}
