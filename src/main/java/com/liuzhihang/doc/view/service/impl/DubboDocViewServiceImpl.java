package com.liuzhihang.doc.view.service.impl;

import com.intellij.openapi.module.ModuleUtilCore;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiType;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import com.liuzhihang.doc.view.service.DtoSchemaCacheService;
import com.liuzhihang.doc.view.service.DocViewService;
import com.liuzhihang.doc.view.utils.CustomPsiCommentUtils;
import com.liuzhihang.doc.view.utils.DocViewUtils;
import com.liuzhihang.doc.view.utils.DubboPsiUtils;
import com.liuzhihang.doc.view.utils.ParamPsiUtils;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Dubbo 处理服务
 *
 * @author liuzhihang
 * @date 2020/11/16 18:28
 */
public class DubboDocViewServiceImpl implements DocViewService {


    /**
     * 校验方法是否为符合条件
     *
     * @param targetMethod 当前方法
     * @return 是否
     */
    @Override
    public boolean checkMethod(@NotNull PsiMethod targetMethod) {
        return DubboPsiUtils.isDubboMethod(targetMethod);
    }

    /**
     * 创建类的文档
     * <p>
     * 可能会存在重载方法，所以这里需要对重载进行处理
     *
     * @param psiClass 当前类
     * @return 类的所有接口文档
     */
    @Override
    public List<DocView> buildClassDoc(@NotNull PsiClass psiClass) {

        List<DocView> docViewList = new LinkedList<>();

        for (PsiMethod method : psiClass.getMethods()) {
            ProgressManager.checkCanceled();
            if (!DubboPsiUtils.isDubboMethod(method)) {
                continue;
            }

            DocView docView = buildClassMethodDoc(psiClass, method);
            docViewList.add(docView);
        }

        return docViewList;

    }

    /**
     * 构造当前类方法的文档
     *
     * @param psiClass  当前类
     * @param psiMethod 当前方法
     * @return
     */
    @NotNull
    @Override
    public DocView buildClassMethodDoc(@NotNull PsiClass psiClass, @NotNull PsiMethod psiMethod) {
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
        docView.setPath(psiClass.getName() + "#" + psiMethod.getName());
        docView.setApiIdentity(methodIdentity(psiClass, psiMethod));
        docView.setMethod("Dubbo");
        // docView.setDomain();
        docView.setType(FrameworkEnum.DUBBO);

        // 有参数
        if (psiMethod.hasParameters()) {
            docView.setReqBody(cachedBody(psiClass, "dubbo-request-body", docView.getApiIdentity(),
                    () -> DubboPsiUtils.buildBody(psiMethod)));
            docView.setContentType(ContentTypeEnum.JSON);
            docView.setReqBodyExample(DubboPsiUtils.getReqBodyJson(psiMethod));
        }

        PsiType returnType = psiMethod.getReturnType();
        // 返回代码相同
        if (returnType != null && returnType.isValid() && !returnType.equalsToText("void")) {
            docView.setRespBody(cachedBody(psiClass, "dubbo-response-body", returnType.getCanonicalText(),
                    () -> ParamPsiUtils.buildRespBody(returnType)));
            docView.setRespExample(ParamPsiUtils.getRespBodyJson(returnType));
        }
        return docView;

    }

    private Body cachedBody(@NotNull PsiClass psiClass, @NotNull String role, @NotNull String typeIdentity,
                            @NotNull Supplier<Body> bodySupplier) {
        DtoSchemaCacheService cacheService = DtoSchemaCacheService.getInstance(psiClass.getProject());
        var key = cacheService.key(ModuleUtilCore.findModuleForPsiElement(psiClass), role, typeIdentity);
        Body cachedBody = cacheService.getBody(key);
        if (cachedBody != null) {
            return cachedBody;
        }
        Body body = bodySupplier.get();
        cacheService.putBody(key, body);
        return body;
    }

    private String methodIdentity(@NotNull PsiClass psiClass, @NotNull PsiMethod psiMethod) {
        var module = ModuleUtilCore.findModuleForPsiElement(psiClass);
        String parameterTypes = Arrays.stream(psiMethod.getParameterList().getParameters())
                .map(parameter -> parameter.getType().getCanonicalText()).collect(Collectors.joining(","));
        return (module == null ? "" : module.getName()) + ":" + psiClass.getQualifiedName() + "#"
                + psiMethod.getName() + "(" + parameterTypes + ")";
    }
}
