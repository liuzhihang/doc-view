package com.liuzhihang.doc.view.service.impl;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.YuQueSettingsConfigurable;
import com.liuzhihang.doc.view.config.YuQueSettings;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.dto.DocViewData;
import com.liuzhihang.doc.view.integration.YuQueFacadeService;
import com.liuzhihang.doc.view.integration.dto.YuQueCreate;
import com.liuzhihang.doc.view.integration.dto.YuQueResponse;
import com.liuzhihang.doc.view.integration.dto.YuQueUpdate;
import com.liuzhihang.doc.view.integration.impl.YuQueFacadeServiceImpl;
import com.liuzhihang.doc.view.notification.DocViewNotification;
import com.liuzhihang.doc.view.enums.UploadPlatform;
import com.liuzhihang.doc.view.service.DocViewUploadService;
import com.liuzhihang.doc.view.service.UploadResult;
import com.liuzhihang.doc.view.service.UploadTarget;
import com.liuzhihang.doc.view.service.IntegrationCredentialService;
import com.liuzhihang.doc.view.service.document.ProjectDocumentFormat;
import com.liuzhihang.doc.view.utils.DocViewBackgroundTasks;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 上传文档到语雀
 *
 * @author liuzhihang
 * @date 2021/7/27 12:00
 */
@Service
public final class YuQueServiceImpl implements DocViewUploadService {

    @Override
    public @NotNull UploadPlatform platform() {
        return UploadPlatform.YUQUE;
    }

    @Override
    public boolean checkBatch(@NotNull Project project, @NotNull List<DocView> documents) {
        return DocViewUploadService.checkDistinct(project, documents, YuQueServiceImpl::slug, "notify.yuque.target.conflict");
    }

    private static String slug(DocView document) {
        String method = Objects.toString(document.getMethod(), "api").toLowerCase(Locale.ROOT);
        String path = Objects.toString(document.getPath(), "");
        String label = path.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (label.length() > 32) label = label.substring(0, 32);
        String identity = Objects.toString(document.getApiIdentity(), path);
        String hash = ProjectDocumentFormat.sha256((method + "\n" + identity).getBytes(StandardCharsets.UTF_8));
        return method + (label.isEmpty() ? "" : "-" + label) + "-" + hash.substring(0, 24);
    }

    @Override
    public boolean checkSettings(@NotNull Project project) {

        YuQueSettings apiSettings = YuQueSettings.getInstance(project);
        if (StringUtils.isBlank(apiSettings.getUrl())
                || StringUtils.isBlank(apiSettings.getApiUrl())
                || StringUtils.isBlank(apiSettings.getRepos())
                || StringUtils.isBlank(apiSettings.getLogin())) {
            // 说明没有配置语雀上传地址, 跳转到配置页面
            showConfiguration(project);
            return false;
        }
        boolean credentialConfigured = IntegrationCredentialService.getInstance(project)
                .readStatus(IntegrationCredentialService.Provider.YUQUE).apiTokenConfigured();
        ProgressManager.checkCanceled();
        if (!credentialConfigured) {
            showConfiguration(project);
            return false;
        }
        return true;
    }

    private static void showConfiguration(Project project) {
        var indicator = ProgressManager.getInstance().getProgressIndicator();
        DocViewBackgroundTasks.invokeLater(project, () -> {
            if (indicator != null && indicator.isCanceled()) return;
            DocViewNotification.notifyError(project, DocViewBundle.message("notify.yuque.info.settings"));
            ShowSettingsUtil.getInstance().showSettingsDialog(project, YuQueSettingsConfigurable.class);
        });
    }

    @Override
    public UploadResult doUpload(@NotNull Project project, @NotNull DocView docView, @NotNull UploadTarget target) {
        boolean writeStarted = false;
        try {
            ProgressManager.checkCanceled();
            if (project.isDisposed()) throw new ProcessCanceledException();
            String token = IntegrationCredentialService.getInstance(project).readToken(IntegrationCredentialService.Provider.YUQUE);
            if (StringUtils.isBlank(token)) return UploadResult.skipped();
            YuQueFacadeService facadeService = ApplicationManager.getApplication().getService(YuQueFacadeServiceImpl.class);
            String apiUrl = target.apiUrl();
            String siteUrl = target.url();
            String namespace = target.namespace();
            String slug = slug(docView);
            if (!target.current(project)) return UploadResult.skipped();
            YuQueResponse doc = facadeService.getDoc(apiUrl, token, namespace, slug);
            ProgressManager.checkCanceled();
            if (project.isDisposed()) throw new ProcessCanceledException();

            YuQueResponse yuQueResponse;
            if (doc == null) {
                // 文档不存在
                YuQueCreate yuQueCreate = new YuQueCreate();
                yuQueCreate.setTitle(docView.getName());
                yuQueCreate.setSlug(slug);
                yuQueCreate.setBody(DocViewData.markdownText(project, docView));
                if (!target.current(project)) return UploadResult.skipped();
                writeStarted = true;
                yuQueResponse = facadeService.create(apiUrl, token, namespace, yuQueCreate);

            } else {
                // 文档存在
                YuQueUpdate yuQueCreate = new YuQueUpdate();
                yuQueCreate.setTitle(docView.getName());
                yuQueCreate.setSlug(slug);
                yuQueCreate.setBody(DocViewData.markdownText(project, docView));
                if (!target.current(project)) return UploadResult.skipped();
                writeStarted = true;
                yuQueResponse = facadeService.update(apiUrl, token, namespace, doc.getData().getId(), yuQueCreate);
            }

            String yuQueDocUrl = siteUrl + "/" + namespace + "/" + yuQueResponse.getData().getSlug();
            if (project.isDisposed()) throw new ProcessCanceledException();
            return UploadResult.success(yuQueDocUrl);
        } catch (Exception error) {
            return UploadResult.failure(error, writeStarted);
        }
    }
}
