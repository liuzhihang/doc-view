package com.liuzhihang.doc.view.service;

import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.UploadPlatform;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** One row per confirmed member. The report can outlive the PSI objects and the preview. */
public record UploadReport(List<Entry> rows) {
    public record Entry(String title, UploadResult result) {}

    public UploadReport {
        rows = List.copyOf(rows);
    }

    static UploadReport run(Project project, DocViewUploadService service, List<DocView> documents,
                            UploadTarget target, ProgressIndicator indicator) {
        var seen = new HashSet<String>();
        var repeated = new HashSet<String>();
        for (var doc : documents) {
            indicator.checkCanceled();
            if (!seen.add(doc.getName())) repeated.add(doc.getName());
        }
        var rows = new ArrayList<Entry>(documents.size());
        indicator.setIndeterminate(false);
        boolean stopped = false;
        for (DocView doc : documents) {
            indicator.checkCanceled();
            var result = stopped || !target.current(project) ? UploadResult.skipped()
                    : service.doUpload(project, doc, target);
            indicator.checkCanceled();
            stopped = result.status() == UploadResult.Status.SKIPPED;
            String label = repeated.contains(doc.getName()) ? qualifiedTitle(doc, target.platform()) : doc.getName();
            rows.add(new Entry(label, result));
            indicator.setFraction((double) rows.size() / documents.size());
        }
        return new UploadReport(rows);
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
