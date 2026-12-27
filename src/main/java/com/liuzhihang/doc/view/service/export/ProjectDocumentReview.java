package com.liuzhihang.doc.view.service.export;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.ApiData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.EntryData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.IndexData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentIndexStatus.IndexState;
import com.liuzhihang.doc.view.utils.UnsavedDocumentOutputs;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A one-shot, PSI-free comparison. Only changed candidates are retained for viewing. */
public record ProjectDocumentReview(List<Change> changes, ProjectDocumentSkips skipped, boolean hasUnsavedDocuments,
                                    Approval approval) {
    private static final Gson JSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().setPrettyPrinting().create();

    public enum Kind { ADDED, MODIFIED, REMOVED }
    public enum View { MARKDOWN, DETAIL }
    public record Difference(String before, String after) {}

    public record Change(Kind kind, ProjectDocumentIdentity identity, @Nullable EntryData before,
                         @Nullable ProjectDocumentPage after, boolean markdownChanged, boolean detailChanged) {
        public String name() {
            return after == null ? before.name() : after.data().name();
        }

        public String route() {
            String method = after == null ? before.httpMethod() : after.data().httpMethod();
            String path = after == null ? before.httpPath() : after.data().httpPath();
            return path == null ? "" : method == null ? path : method + " " + path;
        }

        public View initialView() {
            return !markdownChanged && detailChanged ? View.DETAIL : View.MARKDOWN;
        }
    }

    public ProjectDocumentReview {
        changes = List.copyOf(changes);
        java.util.Objects.requireNonNull(skipped);
    }

    public int skippedCount() {
        return skipped.count();
    }

    public int count(Kind kind) {
        return (int) changes.stream().filter(change -> change.kind() == kind).count();
    }

    public boolean firstGeneration() {
        return approval.baseline == null;
    }

    public boolean needsUpdate() {
        return firstGeneration() || !approval.candidateId.equals(approval.baseline.snapshotId());
    }

    static ProjectDocumentReview inspect(Path root, ProjectDocumentIndexService index, long epoch,
                                         ProjectDocumentSnapshot snapshot, ProgressIndicator indicator) throws IOException {
        Path canonical = root.toRealPath();
        List<ProjectDocumentPage> pages = ProjectDocumentExporter.normalizePages(snapshot.pages());
        // Finish the expensive candidate encoding before taking the final, verified baseline.
        String candidateId = ProjectDocumentExporter.previewId(canonical, snapshot, pages, indicator);
        var remaining = new HashMap<String, ProjectDocumentPage>();
        var output = new HashSet<String>();
        output.add("index.md");
        output.add("index.json");
        for (var page : pages) {
            remaining.put(page.identity().canonicalForm(), page);
            String name = page.identity().pageFileName();
            output.add("apis/" + name);
            output.add("apis/" + name.substring(0, name.length() - 3) + ".json");
        }
        var changes = new ArrayList<Change>();
        IndexData baseline = index.visitForReview(indicator, (markdown, detail) -> {
            EntryData old = markdown.summary();
            output.add(old.markdown().path());
            output.add(old.detail().path());
            var id = old.identity();
            var identity = ProjectDocumentIdentity.of(id.module(), old.source().path(), id.qualifiedClass(),
                    id.methodName(), id.parameterTypes());
            String body = ProjectDocumentExporter.snapshotMarkdown(canonical, identity, markdown.markdown());
            ProjectDocumentPage page = remaining.remove(id.canonicalForm());
            if (page == null) {
                changes.add(new Change(Kind.REMOVED, identity, old, null, !body.isEmpty(), true));
                return;
            }
            boolean text = !body.equals(ProjectDocumentExporter.pageMarkdown(page.markdown()));
            boolean fields = !detail.detail().equals(page.data()) && !fields(detail.detail()).equals(fields(page.data()));
            if (text || fields) changes.add(new Change(Kind.MODIFIED, identity, old, page, text, fields));
        });
        for (ProjectDocumentPage page : remaining.values()) {
            changes.add(new Change(Kind.ADDED, page.identity(), null, page, !page.markdown().isEmpty(), true));
        }
        changes.sort(Comparator.comparing(Change::kind)
                .thenComparing(change -> change.identity().moduleName())
                .thenComparing(change -> change.identity().qualifiedClassName())
                .thenComparing(change -> change.identity().displaySignature())
                .thenComparing(change -> change.identity().sourcePath()));
        var approval = new Approval(canonical, epoch, baseline, candidateId, snapshot.skippedCount(), Set.copyOf(output));
        approval.checkInputs(root, index);
        indicator.checkCanceled();
        return new ProjectDocumentReview(changes, snapshot.skipped(), snapshot.hasUnsavedDocuments(), approval);
    }

    /** Fetch only the selected side from the verified snapshot, never from a loose file on disk. */
    public Difference difference(Project project, Change change, View view, ProgressIndicator indicator) throws IOException {
        indicator.checkCanceled();
        var index = ProjectDocumentIndexService.getInstance(project);
        if (project.getBasePath() == null) throw stale();
        Path root = Path.of(project.getBasePath());
        approval.checkInputs(root, index);
        var old = change.before();
        var page = change.after();
        String before = "";
        if (old == null) {
            var status = index.status(indicator);
            if (firstGeneration() ? status.indexState() != IndexState.NOT_GENERATED
                    : !approval.baseline.snapshotId().equals(status.snapshotId())) throw stale();
        } else {
            String snapshotId = approval.baseline.snapshotId();
            if (view == View.MARKDOWN) {
                var result = index.getMarkdown(old.apiId(), snapshotId, indicator);
                before = ProjectDocumentExporter.snapshotMarkdown(approval.root, change.identity(), result.markdown());
            } else {
                before = JSON.toJson(fields(index.getDetail(old.apiId(), snapshotId, indicator).detail()));
            }
        }
        String after = page == null ? "" : view == View.MARKDOWN
                ? ProjectDocumentExporter.pageMarkdown(page.markdown()) : JSON.toJson(fields(page.data()));
        indicator.checkCanceled();
        approval.checkInputs(root, index);
        return new Difference(before, after);
    }

    private static JsonObject fields(ApiData data) {
        var fields = JSON.toJsonTree(data).getAsJsonObject();
        fields.remove("source");
        fields.remove("identity");
        fields.remove("apiId");
        return fields;
    }

    /** A confirmation is bound to a project, input generation, committed library and complete candidate. */
    public static final class Approval {
        private final Path root;
        private final long epoch;
        private final IndexData baseline;
        private final String candidateId;
        private final int skipped;
        private final Set<String> outputs;

        private Approval(Path root, long epoch, IndexData baseline, String candidateId, int skipped, Set<String> outputs) {
            this.root = root;
            this.epoch = epoch;
            this.baseline = baseline;
            this.candidateId = candidateId;
            this.skipped = skipped;
            this.outputs = outputs;
        }

        IndexData baseline() {
            return baseline;
        }

        void checkCandidate(String id, int skippedCount) {
            if (!candidateId.equals(id) || skipped != skippedCount) throw stale();
        }

        void checkInputs(Path basePath, ProjectDocumentIndexService index) throws IOException {
            if (!index.isInputEpochCurrent(epoch) || !root.equals(basePath.toRealPath())) throw stale();
            checkOutputEdits();
        }

        void checkOutputEdits() throws ProjectDocumentConflictException {
            Path directory = root.resolve(ProjectDocumentIndexService.DOCUMENT_ROOT);
            var conflicts = UnsavedDocumentOutputs.current().stream().filter(path -> path.startsWith(directory))
                    .map(path -> directory.relativize(path).toString().replace('\\', '/'))
                    .filter(outputs::contains)
                    .map(path -> ProjectDocumentIndexService.DOCUMENT_ROOT + "/" + path)
                    .sorted().toList();
            if (!conflicts.isEmpty()) throw new ProjectDocumentConflictException(conflicts);
        }
    }

    static ProjectDocumentGenerationException stale() {
        return new ProjectDocumentGenerationException(ProjectDocumentGenerationException.Code.SOURCE_CHANGED);
    }
}
