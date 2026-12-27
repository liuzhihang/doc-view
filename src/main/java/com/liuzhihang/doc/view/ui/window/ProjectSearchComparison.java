package com.liuzhihang.doc.view.ui.window;

import com.intellij.diff.DiffContentFactory;
import com.intellij.diff.requests.SimpleDiffRequest;
import com.intellij.diff.util.DiffUserDataKeys;
import com.intellij.openapi.fileTypes.FileTypeManager;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.EntryData;
import com.liuzhihang.doc.view.service.document.ProjectDocumentMarkdownResult;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentExporter;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;

import java.nio.file.Path;

record ProjectSearchComparison(String snapshot, String current) {
    static String snapshot(Project project, EntryData selected, ProjectDocumentMarkdownResult result) {
        if (!selected.equals(result.summary())) {
            throw new ProjectDocumentQueryException(ProjectDocumentQueryException.Code.INDEX_INCONSISTENT,
                    "The selected result has changed", result.relativePath());
        }
        var id = selected.identity();
        var identity = ProjectDocumentIdentity.of(id.module(), selected.source().path(), id.qualifiedClass(),
                id.methodName(), id.parameterTypes());
        return ProjectDocumentExporter.snapshotMarkdown(Path.of(project.getBasePath()), identity, result.markdown());
    }

    SimpleDiffRequest request(Project project, String signature) {
        var factory = DiffContentFactory.getInstance();
        var markdown = FileTypeManager.getInstance().getFileTypeByExtension("md");
        var request = new SimpleDiffRequest(DocViewBundle.message("search.compare.title", signature),
                factory.create(project, snapshot, markdown), factory.create(project, current, markdown),
                DocViewBundle.message("search.compare.snapshot"), DocViewBundle.message("search.compare.current"));
        request.putUserData(DiffUserDataKeys.FORCE_READ_ONLY, true);
        return request;
    }
}
