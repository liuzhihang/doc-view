package com.liuzhihang.doc.view.service.impl;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressManager;
import com.google.gson.Gson;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.YApiSettings;
import com.liuzhihang.doc.view.config.YApiSettingsConfigurable;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.dto.Header;
import com.liuzhihang.doc.view.dto.Param;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import com.liuzhihang.doc.view.integration.YApiFacadeService;
import com.liuzhihang.doc.view.integration.dto.YApiBodyForm;
import com.liuzhihang.doc.view.integration.dto.YApiCat;
import com.liuzhihang.doc.view.integration.dto.YApiParam;
import com.liuzhihang.doc.view.integration.dto.YApiHeader;
import com.liuzhihang.doc.view.integration.dto.YApiQuery;
import com.liuzhihang.doc.view.integration.dto.YapiSave;
import com.liuzhihang.doc.view.integration.impl.YApiFacadeServiceImpl;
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
import java.util.*;
import java.util.stream.Collectors;

/**
 * 上传到 yapi
 * <p>
 * 将 docViewMap 转换为 YApi 对象并调用 YApiFacadeService
 *
 * @author liuzhihang
 * @date 2021/6/8 23:57
 */
@Service
public final class YApiServiceImpl implements DocViewUploadService {


    @Override
    public @NotNull UploadPlatform platform() {
        return UploadPlatform.YAPI;
    }

    private record Endpoint(String method, String path) {}

    private static Endpoint endpoint(DocView doc) {
        if (!"Dubbo".equals(doc.getMethod())) return new Endpoint(doc.getMethod(), doc.getPath());
        String name = StringUtils.substringAfterLast(doc.getPath(), "#");
        String hash = ProjectDocumentFormat.sha256(doc.getApiIdentity().getBytes(StandardCharsets.UTF_8));
        return new Endpoint("POST", "/Dubbo/" + name + "-" + hash.substring(0, 24));
    }

    @Override
    public boolean checkBatch(@NotNull Project project, @NotNull List<DocView> documents) {
        return DocViewUploadService.checkDistinct(project, documents, YApiServiceImpl::endpoint, "notify.yapi.target.conflict");
    }

    @Override
    public boolean checkSettings(@NotNull Project project) {

        YApiSettings apiSettings = YApiSettings.getInstance(project);
        if (StringUtils.isBlank(apiSettings.getUrl())
                || apiSettings.getProjectId() == null) {
            // 说明没有配置 YApi 上传地址, 跳转到配置页面
            showConfiguration(project);
            return false;
        }
        boolean credentialConfigured = IntegrationCredentialService.getInstance(project)
                .readStatus(IntegrationCredentialService.Provider.YAPI).apiTokenConfigured();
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
            DocViewNotification.notifyError(project, DocViewBundle.message("notify.yapi.info.settings"));
            ShowSettingsUtil.getInstance().showSettingsDialog(project, YApiSettingsConfigurable.class);
        });
    }

    @Override
    public UploadResult doUpload(@NotNull Project project, @NotNull DocView docView, @NotNull UploadTarget target) {
        boolean writeStarted = false;
        boolean categoryCreated = false;
        try {
            ProgressManager.checkCanceled();
            if (project.isDisposed()) throw new ProcessCanceledException();
            String token = IntegrationCredentialService.getInstance(project).readToken(IntegrationCredentialService.Provider.YAPI);
            if (StringUtils.isBlank(token)) return UploadResult.skipped();

            YApiFacadeService facadeService = ApplicationManager.getApplication().getService(YApiFacadeServiceImpl.class);

            YapiSave save = buildRequest(docView);
            save.setYapiUrl(target.url());
            save.setToken(token);
            save.setProjectId(target.projectId());
            if (!target.current(project)) return UploadResult.skipped();
            List<YApiCat> categories = facadeService.getCatMenu(target.url(), target.projectId(), token);
            YApiCat cat = categories.stream().filter(item -> Objects.equals(item.getName(), docView.getDocTitle()))
                    .findFirst().orElse(null);
            if (cat == null) {
                cat = new YApiCat();
                cat.setYapiUrl(target.url());
                cat.setProjectId(target.projectId());
                cat.setName(docView.getDocTitle());
                cat.setToken(token);
                if (!target.current(project)) return UploadResult.skipped();
                writeStarted = true;
                cat = facadeService.addCat(cat);
                categoryCreated = true;
            }
            save.setCatId(cat.getId());
            if (!target.current(project)) return UploadResult.skipped();
            writeStarted = true;
            facadeService.save(save);

            String yapiInterfaceUrl = target.url() + "/project/" + target.projectId() + "/interface/api/cat_" + cat.getId();

            if (project.isDisposed()) throw new ProcessCanceledException();
            return UploadResult.success(yapiInterfaceUrl);
        } catch (Exception error) {
            // A cancelled save may still leave a newly created remote category.
            if (categoryCreated && error instanceof ProcessCanceledException cancelled) throw cancelled;
            return UploadResult.failure(error, writeStarted);
        }
    }

    private YapiSave buildRequest(DocView doc) {
        Endpoint target = endpoint(doc);
        ContentTypeEnum type = "Dubbo".equals(doc.getMethod()) ? ContentTypeEnum.JSON : doc.getContentType();
        YapiSave save = new YapiSave();
        save.setMethod(target.method());
        save.setPath(target.path());
        save.setTitle(doc.getName());
        save.setReqBodyType(type.name().toLowerCase(Locale.ROOT));
        save.setReqHeaders(buildReqHeaders(doc.getHeaderList()));
        var path = new ArrayList<YApiParam>();
        var form = new ArrayList<YApiBodyForm>();
        var query = new ArrayList<Param>();
        if (doc.getReqParamList() != null) {
            for (Param param : doc.getReqParamList()) {
                ProgressManager.checkCanceled();
                switch (param.getLocation()) {
                    case PATH -> {
                        var item = new YApiParam();
                        item.setName(bindingName(param));
                        item.setExample(param.getExample());
                        item.setDesc(param.getDesc());
                        path.add(item);
                    }
                    case FORM -> {
                        var item = new YApiBodyForm();
                        item.setName(bindingName(param));
                        item.setType("text");
                        item.setExample(param.getExample());
                        item.setDesc(param.getDesc());
                        item.setRequired(Boolean.TRUE.equals(param.getRequired()) ? "1" : "0");
                        form.add(item);
                    }
                    case QUERY -> query.add(param);
                    case OMITTED -> { /* Documented binding with no matching YApi parameter section. */ }
                }
            }
        }
        save.setReqParams(path);
        save.setReqBodyForm(form);
        save.setReqQuery(buildReqQuery(query));
        if (type == ContentTypeEnum.JSON) {
            save.setReqBodyIsJsonSchema(true);
            save.setReqBodyOther(buildJsonSchema(doc.getReqBody().getChildList()));
        }
        save.setResBody(buildJsonSchema(doc.getRespBody().getChildList()));
        save.setMarkdown(buildDesc(doc, type));
        return save;
    }

    private static String bindingName(Param param) {
        return StringUtils.defaultIfBlank(param.getBindingName(), param.getName());
    }

    /**
     * 构造描述信息
     */
    @NotNull
    private String buildDesc(DocView docView, ContentTypeEnum type) {


        return "**接口名称:**\n\n"
                + docView.getName() + "\n\n"
                + "**接口描述:**\n\n"
                + StringUtils.defaultString(docView.getDesc()) + "\n\n"
                + "**请求示例:**\n\n"
                + "```" + type + "\n" +
                (docView.getReqBodyExample() == null ? "" : docView.getReqBodyExample()) + "\n" +
                "```" + "\n\n"
                + "**返回示例:**\n\n"
                + "```json\n" +
                (docView.getRespExample() == null ? "" : docView.getRespExample()) + "\n" +
                "```\n\n";
    }

    /**
     * JsonSchema 信息如下
     * <p>
     * type: 数据类型 object array
     * required: 必填字段列表
     * title:标题
     * description:描述
     * properties: 字段列表
     * <p>
     * items: 数组类型时内部元素
     */
    private String buildJsonSchema(List<Body> bodyList) {

        List<String> requiredList = new LinkedList<>();

        Map<String, Object> properties = new LinkedHashMap<>();

        buildProperties(requiredList, properties, bodyList);

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("required", requiredList);
        schema.put("title", " ");
        schema.put("description", " ");
        schema.put("properties", properties);

        return new Gson().toJson(schema);
    }

    /**
     * {
     * "type": "String",
     * "mock": {
     * "mock": "@string"
     * }
     * }
     */
    private void buildProperties(List<String> requiredList, Map<String, Object> properties, List<Body> bodyList) {

        for (Body body : bodyList) {

            Map<String, Object> innerProperties = new LinkedHashMap<>();
            // mock 数据先不填充

            List<Body> childList = body.getChildList();
            if (childList == null) {
                childList = Collections.emptyList();
            }
            Body.SchemaType schemaType = body.getSchemaType();
            if (schemaType == null) {
                schemaType = childList.isEmpty() ? Body.SchemaType.SCALAR : Body.SchemaType.OBJECT;
            }

            switch (schemaType) {
                case ARRAY -> {
                    List<String> itemRequiredList = new LinkedList<>();
                    Map<String, Object> itemProperties = new LinkedHashMap<>();
                    buildProperties(itemRequiredList, itemProperties, childList);

                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("type", "object");
                    item.put("required", itemRequiredList);
                    item.put("description", body.getType());
                    item.put("properties", itemProperties);

                    innerProperties.put("type", "array");
                    innerProperties.put("description", body.getType());
                    innerProperties.put("items", item);
                }
                case OBJECT -> {
                    List<String> objectRequiredList = new LinkedList<>();
                    Map<String, Object> objectProperties = new LinkedHashMap<>();
                    buildProperties(objectRequiredList, objectProperties, childList);

                    innerProperties.put("type", "object");
                    innerProperties.put("required", objectRequiredList);
                    innerProperties.put("description", body.getType());
                    innerProperties.put("properties", objectProperties);
                }
                case SCALAR -> {
                    innerProperties.put("type", body.getType());
                    innerProperties.put("description", body.getDesc());
                }
            }

            if (body.getRequired()) {
                requiredList.add(body.getName());
            }
            properties.put(body.getName(), innerProperties);

        }

    }


    private List<YApiQuery> buildReqQuery(List<Param> paramList) {

        if (paramList == null || paramList.isEmpty()) {
            return new ArrayList<>();
        }

        return paramList.stream().map(param -> {
            YApiQuery apiQuery = new YApiQuery();
            apiQuery.setName(bindingName(param));
            apiQuery.setType(param.getType());
            apiQuery.setExample(param.getExample());
            apiQuery.setDesc(param.getDesc());
            apiQuery.setRequired(Boolean.TRUE.equals(param.getRequired()) ? "1" : "0");
            return apiQuery;
        }).collect(Collectors.toList());

    }

    private List<YApiHeader> buildReqHeaders(List<Header> headerList) {

        if (headerList == null || headerList.isEmpty()) {
            return new ArrayList<>();
        }

        return headerList.stream().map(header -> {
            YApiHeader apiHeader = new YApiHeader();
            apiHeader.setName(StringUtils.defaultIfBlank(header.getBindingName(), header.getName()));
            apiHeader.setDesc(header.getDesc());
            apiHeader.setValue(header.getValue());
            apiHeader.setRequired(header.getRequired() ? "1" : "0");
            return apiHeader;
        }).collect(Collectors.toList());


    }
}
