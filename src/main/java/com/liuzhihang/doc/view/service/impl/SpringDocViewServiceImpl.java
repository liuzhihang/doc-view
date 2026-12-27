package com.liuzhihang.doc.view.service.impl;

import com.intellij.openapi.module.ModuleUtilCore;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiType;
import com.intellij.psi.PsiTypes;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.service.DtoSchemaCacheService;
import com.liuzhihang.doc.view.service.DocViewService;
import com.liuzhihang.doc.view.utils.DocViewUtils;
import com.liuzhihang.doc.view.utils.CustomPsiCommentUtils;
import com.liuzhihang.doc.view.utils.ParamPsiUtils;
import com.liuzhihang.doc.view.utils.SpringPsiUtils;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Supplier;

/**
 * @author liuzhihang
 * @date 2020/3/3 13:32
 */
public class SpringDocViewServiceImpl implements DocViewService {

    @Override
    public boolean checkMethod(@NotNull PsiMethod targetMethod) {
        return SpringPsiUtils.isSpringMethod(targetMethod);
    }

    @NotNull
    @Override
    public List<DocView> buildClassDoc(@NotNull PsiClass psiClass) {

        List<DocView> docViewList = new LinkedList<>();

        for (PsiMethod method : psiClass.getMethods()) {
            ProgressManager.checkCanceled();

            if (!SpringPsiUtils.isSpringMethod(method)) {
                continue;
            }

            DocView docView = buildClassMethodDoc(psiClass, method);
            docViewList.add(docView);
        }

        return docViewList;
    }

    @NotNull
    @Override
    public DocView buildClassMethodDoc(PsiClass psiClass, @NotNull PsiMethod psiMethod) {
        ProgressManager.checkCanceled();

        DocView docView = new DocView();
        docView.setPsiClass(psiClass);
        docView.setPsiMethod(psiMethod);
        docView.setDocTitle(DocViewUtils.getTitle(psiClass));
        docView.setClassDesc(DocViewUtils.getClassDesc(psiClass));
        docView.setName(DocViewUtils.getName(psiMethod));
        docView.setDesc(DocViewUtils.getMethodDesc(psiMethod));
        docView.setSince(CustomPsiCommentUtils.tagDocComment(psiMethod.getDocComment(), "since"));
        docView.setVersion(CustomPsiCommentUtils.tagDocComment(psiMethod.getDocComment(), "version"));
        docView.setPath(SpringPsiUtils.path(psiClass, psiMethod));
        docView.setMethod(SpringPsiUtils.method(psiMethod));
        docView.setDomain(Collections.emptyList());
        docView.setType(FrameworkEnum.SPRING);

        // 有参数
        if (psiMethod.hasParameters()) {

            ContentTypeEnum contentType = SpringPsiUtils.contentType(psiMethod);
            docView.setContentType(contentType);

            // 请求中的 form 参数, url 后面拼接的 kv
            docView.setReqParamList(SpringPsiUtils.buildFormParam(psiMethod, docView.getMethod(), contentType));
            docView.setReqFormExample(SpringPsiUtils.reqParamKV(docView.getReqParamList()));

            if (contentType == ContentTypeEnum.JSON) {
                // JSON 请求可能会有 body
                PsiParameter requestBodyParam = SpringPsiUtils.requestBodyParam(psiMethod);
                if (requestBodyParam != null) {
                    docView.setReqBody(cachedBody(psiClass, "spring-request-body", requestBodyParam.getType(),
                            () -> SpringPsiUtils.buildBody(requestBodyParam)));
                    docView.setReqBodyExample(SpringPsiUtils.reqBodyJson(requestBodyParam));
                }
            }
        } else {
            docView.setContentType(ContentTypeEnum.FORM);
        }

        docView.setHeaderList(SpringPsiUtils.buildHeader(psiMethod, docView.getContentType(), docView.getMethod()));

        PsiType returnType = psiMethod.getReturnType();
        if (returnType != null && returnType.isValid() && !PsiTypes.voidType().equals(returnType)) {
            docView.setRespBody(cachedBody(psiClass, "spring-response-body", returnType,
                    () -> ParamPsiUtils.buildRespBody(returnType)));
            docView.setRespExample(ParamPsiUtils.getRespBodyJson(returnType));
        }
        return docView;
    }

    private Body cachedBody(@NotNull PsiClass psiClass, @NotNull String role, @NotNull PsiType type,
                            @NotNull Supplier<Body> bodySupplier) {
        DtoSchemaCacheService cacheService = DtoSchemaCacheService.getInstance(psiClass.getProject());
        var key = cacheService.key(ModuleUtilCore.findModuleForPsiElement(psiClass), role, type.getCanonicalText());
        Body cachedBody = cacheService.getBody(key);
        if (cachedBody != null) {
            return cachedBody;
        }
        Body body = bodySupplier.get();
        cacheService.putBody(key, body);
        return body;
    }

}
