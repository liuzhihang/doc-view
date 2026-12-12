package com.liuzhihang.doc.view.service;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.config.ShowDocSettings;
import com.liuzhihang.doc.view.config.YApiSettings;
import com.liuzhihang.doc.view.config.YuQueSettings;
import com.liuzhihang.doc.view.enums.UploadPlatform;

/** Non-credential settings captured before confirmation. Never display the configured URLs. */
public record UploadTarget(UploadPlatform platform, String url, String apiUrl, Long projectId, String namespace,
                           long credentialRevision) {

    public static UploadTarget capture(Project project, UploadPlatform platform) {
        long revision = IntegrationCredentialService.getInstance(project).credentialRevision(platform);
        return switch (platform) {
            case YAPI -> {
                var settings = YApiSettings.getInstance(project);
                yield new UploadTarget(platform, settings.getUrl(), null, settings.getProjectId(), null, revision);
            }
            case SHOW_DOC -> new UploadTarget(platform, ShowDocSettings.getInstance(project).getUrl(), null, null, null, revision);
            case YUQUE -> {
                var settings = YuQueSettings.getInstance(project);
                yield new UploadTarget(platform, settings.getUrl(), settings.getApiUrl(), null, settings.getNamespace(), revision);
            }
        };
    }

    public boolean current(Project project) {
        ProgressManager.checkCanceled();
        if (project.isDisposed()) throw new ProcessCanceledException();
        // An odd revision means a credential update is still in progress.
        return (credentialRevision & 1L) == 0 && equals(capture(project, platform));
    }

    String displayName() {
        String label = platform.getDisplayName();
        if (projectId != null) return label + " #" + projectId;
        if (namespace != null) {
            String repo = namespace.substring(namespace.lastIndexOf('/') + 1);
            if (!"null".equals(repo) && repo.matches("[a-zA-Z0-9_.-]{1,80}")) return label + " / " + repo;
        }
        return label;
    }

    @Override
    public String toString() {
        return platform.getId();
    }
}
