package com.liuzhihang.doc.view.service;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.UploadPlatform;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** One row per confirmed member. The report can outlive the PSI objects and the preview. */
public record UploadReport(List<Entry> rows, boolean cancelled) {
    public record Entry(int number, String title, UploadResult result) {
        private Entry withResult(UploadResult outcome) {
            return new Entry(number, title, outcome);
        }

        public boolean issue() {
            return result.status() != UploadResult.Status.SUCCESS;
        }
    }

    public UploadReport {
        rows = List.copyOf(rows);
    }

    static UploadReport run(Project project, DocViewUploadService service, List<DocView> documents,
                            UploadTarget target, ProgressIndicator indicator) {
        var rows = pending(documents, target.platform());
        indicator.setIndeterminate(false);
        int inFlight = -1;
        try {
            for (int i = 0; i < documents.size(); i++) {
                indicator.checkCanceled();
                if (!target.current(project)) break;
                inFlight = i;
                var result = service.doUpload(project, documents.get(i), target);
                rows.set(i, rows.get(i).withResult(result));
                inFlight = -1;
                indicator.checkCanceled();
                if (result.status() == UploadResult.Status.SKIPPED) break;
                indicator.setFraction((double) (i + 1) / documents.size());
            }
        } catch (ProcessCanceledException cancelled) {
            if (documents.size() == 1 || project.isDisposed()) throw cancelled;
            if (inFlight >= 0 && !(cancelled instanceof UploadResult.CancelledBeforeWrite)) {
                var uncertain = new UploadResult(UploadResult.Status.UNCERTAIN, null);
                rows.set(inFlight, rows.get(inFlight).withResult(uncertain));
            }
            // Keep cancellation observable by the background task, even for an interrupted service.
            indicator.cancel();
            return new UploadReport(rows, true);
        }
        return new UploadReport(rows, false);
    }

    static List<Entry> pending(List<DocView> documents, UploadPlatform platform) {
        var seen = new HashSet<String>();
        var repeated = new HashSet<String>();
        for (var doc : documents) {
            if (!seen.add(doc.getName())) repeated.add(doc.getName());
        }
        var rows = new ArrayList<Entry>(documents.size());
        for (var doc : documents) {
            String label = repeated.contains(doc.getName()) ? qualifiedTitle(doc, platform) : doc.getName();
            rows.add(new Entry(rows.size() + 1, label, UploadResult.skipped()));
        }
        return rows;
    }

    private static String qualifiedTitle(DocView doc, UploadPlatform platform) {
        String detail;
        if (platform == UploadPlatform.SHOW_DOC) {
            detail = doc.getDocTitle();
        } else if ("Dubbo".equals(doc.getMethod())) {
            detail = doc.getApiIdentity();
        } else {
            String path = doc.getPath();
            if (path == null || !path.startsWith("/")) return doc.getName();
            int query = path.indexOf('?');
            detail = doc.getMethod() + " " + (query < 0 ? path : path.substring(0, query));
        }
        return detail == null || detail.isBlank() ? doc.getName() : doc.getName() + "  ·  " + detail;
    }

    public long count(UploadResult.Status status) {
        return rows.stream().filter(item -> item.result().status() == status).count();
    }

    List<DocView> failedDocuments(List<DocView> documents) {
        if (cancelled) return List.of();
        var failed = new ArrayList<DocView>();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).result().status() == UploadResult.Status.FAILED) failed.add(documents.get(i));
        }
        return List.copyOf(failed);
    }

    public String summary() {
        return DocViewBundle.message("upload.batch.summary", count(UploadResult.Status.SUCCESS),
                count(UploadResult.Status.FAILED), count(UploadResult.Status.UNCERTAIN), count(UploadResult.Status.SKIPPED));
    }
}
