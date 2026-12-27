package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.dto.DocViewData;
import com.liuzhihang.doc.view.dto.Header;
import com.liuzhihang.doc.view.dto.Param;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.utils.VelocityUtils;

import java.util.List;

/** Renders templates against fixed fictional API data without scanning project PSI. */
public final class TemplatePreviewRenderer {

    private TemplatePreviewRenderer() {
    }

    public static String render(Project project, String template, FrameworkEnum framework) {
        DocView sample = sample(framework);
        return VelocityUtils.render(template, new DocViewData(project, sample));
    }

    private static DocView sample(FrameworkEnum framework) {
        boolean dubbo = framework == FrameworkEnum.DUBBO;
        DocView docView = new DocView(DocViewBundle.message("template.sample.title"));
        docView.setClassDesc(DocViewBundle.message("template.sample.class"));
        docView.setDesc(DocViewBundle.message("template.sample.description"));
        docView.setPath(dubbo ? "com.example.demo.DemoUserService.updateUser" : "/api/demo/users/{userId}");
        docView.setMethod(dubbo ? "Dubbo" : "PUT");
        docView.setType(framework);

        Header header = new Header();
        header.setName("X-Request-Id");
        header.setValue("demo-request-001");
        header.setRequired(true);
        header.setDesc(DocViewBundle.message("template.sample.trace"));
        docView.setHeaderList(List.of(header));

        Param userId = new Param();
        userId.setName("userId");
        userId.setType("Long");
        userId.setRequired(true);
        userId.setDesc(DocViewBundle.message("template.sample.id"));
        userId.setExample("42");
        docView.setReqParamList(List.of(userId));

        String displayName = DocViewBundle.message("template.sample.display.name");
        Body requestUser = body("user", "DemoUser", true, DocViewBundle.message("template.sample.profile"));
        requestUser.getChildList().add(body("displayName", "String", true, displayName));
        requestUser.getChildList().add(body("active", "Boolean", false, DocViewBundle.message("template.sample.active")));
        docView.getReqBody().setChildList(List.of(requestUser));

        Body responseUser = body("user", "DemoUser", true, DocViewBundle.message("template.sample.updated"));
        responseUser.getChildList().add(body("userId", "Long", true, userId.getDesc()));
        responseUser.getChildList().add(body("displayName", "String", true, displayName));
        docView.getRespBody().setChildList(List.of(responseUser));

        docView.setReqBodyExample("{\"user\":{\"displayName\":\"Alex\",\"active\":true}}");
        docView.setRespExample("{\"user\":{\"userId\":42,\"displayName\":\"Alex\"}}");
        return docView;
    }

    private static Body body(String name, String type, boolean required, String description) {
        Body body = new Body();
        body.setName(name);
        body.setType(type);
        body.setRequired(required);
        body.setDesc(description);
        return body;
    }
}
