package com.liuzhihang.doc.view.utils;

import com.intellij.codeInsight.AnnotationUtil;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.util.Computable;
import com.intellij.psi.CommonClassNames;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiAnnotationMemberValue;
import com.intellij.psi.PsiArrayInitializerMemberValue;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiClassType;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiNameValuePair;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiModifierList;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiPrimitiveType;
import com.intellij.psi.PsiReferenceExpression;
import com.intellij.psi.PsiType;
import com.intellij.psi.impl.java.stubs.index.JavaAnnotationIndex;
import com.intellij.psi.javadoc.PsiDocComment;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.util.InheritanceUtil;
import com.intellij.psi.util.PsiTypesUtil;
import com.intellij.psi.util.PsiUtil;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.constant.FieldTypeConstant;
import com.liuzhihang.doc.view.constant.SpringConstant;
import com.liuzhihang.doc.view.constant.SwaggerConstant;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.Header;
import com.liuzhihang.doc.view.dto.Param;
import com.liuzhihang.doc.view.enums.ContentTypeEnum;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.stream.Collectors;

import static com.liuzhihang.doc.view.constant.MethodConstant.DELETE;
import static com.liuzhihang.doc.view.constant.MethodConstant.GET;
import static com.liuzhihang.doc.view.constant.MethodConstant.HEAD;
import static com.liuzhihang.doc.view.constant.MethodConstant.PATCH;
import static com.liuzhihang.doc.view.constant.MethodConstant.POST;
import static com.liuzhihang.doc.view.constant.MethodConstant.PUT;

/**
 * Spring 相关操作工具类
 *
 * @author liuzhihang
 * @date 2020/3/4 19:45
 */
public class SpringPsiUtils extends ParamPsiUtils {

    /**
     * 检查类或者接口是否是 Spring 接口
     *
     * @param psiClass
     * @return
     */
    public static boolean isSpringClass(@NotNull PsiClass psiClass) {

        return ApplicationManager.getApplication().runReadAction((Computable<Boolean>) () -> {

            Settings settings = Settings.getInstance(psiClass.getProject());

            return AnnotationUtil.isAnnotated(psiClass, settings.getContainClassAnnotationName(), 0);
        });

    }

    /**
     * 检查方法是否满足 Spring 相关条件
     * <p>
     * 不是构造方法, 且 公共 非静态, 有相关注解
     *
     * @param psiMethod
     * @return true 是spring 方法
     */
    public static boolean isSpringMethod(@NotNull PsiMethod psiMethod) {

        return ApplicationManager.getApplication().runReadAction((Computable<Boolean>) () -> {
            Settings settings = Settings.getInstance(psiMethod.getProject());

            return !psiMethod.isConstructor() && CustomPsiUtils.hasModifierProperty(psiMethod, PsiModifier.PUBLIC) && !CustomPsiUtils.hasModifierProperty(psiMethod, PsiModifier.STATIC) && AnnotationUtil.isAnnotated(psiMethod, settings.getContainMethodAnnotationName(), 0);
        });

    }

    /**
     * 从 module 中获取所有符合生成 DocView 文档的类
     *
     * @param module 项目 Module
     * @return 所有符合 DocView 文档类
     */
    public static List<PsiClass> findDocViewFromModule(Module module) {

        Collection<PsiAnnotation> psiAnnotations = new ArrayList<>(JavaAnnotationIndex.getInstance().getAnnotations("Controller", module.getProject(), GlobalSearchScope.moduleScope(module)));
        Collection<PsiAnnotation> restController = JavaAnnotationIndex.getInstance().getAnnotations("RestController", module.getProject(), GlobalSearchScope.moduleScope(module));
        psiAnnotations.addAll(restController);
        List<PsiClass> psiClasses = new LinkedList<>();

        for (PsiAnnotation psiAnnotation : psiAnnotations) {
            ProgressManager.checkCanceled();
            PsiModifierList psiModifierList = (PsiModifierList) psiAnnotation.getParent();
            PsiElement psiElement = psiModifierList.getParent();

            if (psiElement instanceof PsiClass && isSpringClass((PsiClass) psiElement)) {
                psiClasses.add((PsiClass) psiElement);
            }
        }
        return psiClasses;
    }

    @NotNull
    public static String method(PsiMethod psiMethod) {

        String method;

        if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.GET_MAPPING, 0)) {
            method = GET;
        } else if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.POST_MAPPING, 0)) {
            method = POST;
        } else if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.PUT_MAPPING, 0)) {
            method = PUT;
        } else if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.DELETE_MAPPING, 0)) {
            method = DELETE;
        } else if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.PATCH_MAPPING, 0)) {
            method = PATCH;
        } else if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.REQUEST_MAPPING, 0)) {
            PsiAnnotation annotation = AnnotationUtil.findAnnotation(psiMethod, SpringConstant.REQUEST_MAPPING);
            if (annotation == null) {
                method = GET;
            } else {
                PsiAnnotationMemberValue methodValue = annotation.findAttributeValue("method");
                if (methodValue instanceof PsiArrayInitializerMemberValue array) {
                    PsiAnnotationMemberValue[] values = array.getInitializers();
                    methodValue = values.length == 0 ? null : values[0];
                }
                if (methodValue instanceof PsiReferenceExpression reference) {
                    method = reference.getReferenceName();
                } else {
                    String value = AnnotationUtil.getStringAttributeValue(annotation, "method");
                    method = value == null ? GET : value;
                }
                if (StringUtils.isBlank(method)) {
                    method = GET;
                }
            }
        } else {
            method = GET;
        }

        return method.toUpperCase();
    }

    /**
     * 从类注解中解析出请求路径
     *
     * @param psiClass  类
     * @param psiMethod 方法
     * @return 路径, 路径开头为 /
     * @see SpringPsiUtils#path(PsiAnnotation)
     */
    @NotNull
    public static String path(PsiClass psiClass, @NotNull PsiMethod psiMethod) {

        String classPath = classPath(psiClass);
        String methodPath = methodPath(psiMethod);

        if (StringUtils.isBlank(classPath)) {
            return methodPath;
        }

        if (StringUtils.isBlank(methodPath)) {
            return classPath;
        }

        // 拼接最终结果
        return classPath + methodPath;
    }

    /**
     * 获取类的路径, 比如 @RequestMapping("/xxx")
     *
     * @param psiClass 类
     * @return 路径
     */
    @NotNull
    public static String classPath(PsiClass psiClass) {
        String mappingPath = path(AnnotationUtil.findAnnotation(psiClass, SpringConstant.REQUEST_MAPPING));
        String feignPath = normalizePath(firstDeclaredPath(
                AnnotationUtil.findAnnotation(psiClass, SpringConstant.FEIGN_CLIENT), "path"));
        if (StringUtils.isBlank(feignPath)) {
            return mappingPath;
        }
        return StringUtils.isBlank(mappingPath) ? feignPath : feignPath + mappingPath;
    }

    /**
     * 根据方法获取请求路径, 就是方法注解中写的路径
     *
     * @param psiMethod 方法
     * @return 请求方式
     */
    public static String methodPath(PsiMethod psiMethod) {

        String url = "";

        // 是否包含 Spring xxxMapping 注解
        if (AnnotationUtil.isAnnotated(psiMethod, SpringConstant.MAPPING_ANNOTATIONS, 0)) {
            url = path(AnnotationUtil.findAnnotation(psiMethod, SpringConstant.MAPPING_ANNOTATIONS));
        }
        return url;
    }

    /**
     * 从注解中解析路径, 路径结构都为 /xxx
     * <p>
     * 开头为 /
     * 结束没有 /
     * 空时为 ""
     *
     * @param annotation 需要解析路径的注解, 可能是 xxxController 也可能是 xxxMapping
     * @return 注解 value 字段对应的路径
     */
    @NotNull
    private static String path(PsiAnnotation annotation) {
        if (annotation == null) {
            return "";
        }
        String path = firstDeclaredPath(annotation, "value");
        if (path == null) {
            path = firstDeclaredPath(annotation, "path");
        }
        if (path != null) {
            return normalizePath(path);
        }
        return "";
    }

    private static String normalizePath(String path) {
        if (StringUtils.isBlank(path)) {
            return "";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String firstDeclaredPath(PsiAnnotation annotation, String attribute) {
        if (annotation == null) {
            return null;
        }
        PsiAnnotationMemberValue value = annotation.findDeclaredAttributeValue(attribute);
        if (value instanceof PsiArrayInitializerMemberValue array) {
            PsiAnnotationMemberValue[] values = array.getInitializers();
            value = values.length == 0 ? null : values[0];
        }
        if (value == null) {
            return null;
        }
        Object evaluated = JavaPsiFacade.getInstance(annotation.getProject())
                .getConstantEvaluationHelper().computeConstantExpression(value);
        return evaluated instanceof String text ? text : null;
    }

    /**
     * 获取当前方法的 Context-Type
     *
     * @param psiMethod 方法
     * @return Context-Type
     */
    public static ContentTypeEnum contentType(@NotNull PsiMethod psiMethod) {

        PsiParameter[] parameters = psiMethod.getParameterList().getParameters();

        for (PsiParameter parameter : parameters) {
            ProgressManager.checkCanceled();

            // 通用排除字段
            if (DocViewUtils.isExcludeParameter(parameter)) {
                continue;
            }

            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_BODY, 0)) {
                return ContentTypeEnum.JSON;
            }
        }
        return ContentTypeEnum.FORM;
    }

    /**
     * 获取被 RequestBody 注解修饰的参数, 只需要获取第一个即可, 因为多个不会生效.
     *
     * @param psiMethod 方法
     * @return 被 @RequestBody 修饰的参数
     */
    public static PsiParameter requestBodyParam(@NotNull PsiMethod psiMethod) {
        PsiParameter[] parameters = psiMethod.getParameterList().getParameters();

        for (PsiParameter parameter : parameters) {
            ProgressManager.checkCanceled();

            // 通用排除字段
            if (DocViewUtils.isExcludeParameter(parameter)) {
                continue;
            }

            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_BODY, 0)) {
                return parameter;
            }
        }
        return null;
    }

    /**
     * 构建 Header
     *
     * @param psiMethod
     * @return
     */
    @NotNull
    public static List<Header> buildHeader(@NotNull PsiMethod psiMethod) {
        List<Header> list = new ArrayList<>();

        // 保留 DocView 的 FORM 兼容类型，但不把无 body 的 GET/HEAD 推断为表单请求头。
        ContentTypeEnum contentType = contentType(psiMethod);
        String requestMethod = method(psiMethod);
        if (contentType == ContentTypeEnum.JSON
                || (!GET.equals(requestMethod) && !HEAD.equals(requestMethod))) {
            Header contentTypeHeader = new Header();
            contentTypeHeader.setRequired(true);
            contentTypeHeader.setName(contentType.getKey());
            contentTypeHeader.setValue(contentType.getValue());
            list.add(contentTypeHeader);
        }

        // 判断有无 @Header 注解的参数
        PsiParameter[] parameters = psiMethod.getParameterList().getParameters();

        for (PsiParameter parameter : parameters) {
            ProgressManager.checkCanceled();

            if (!AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_HEADER, 0)) {
                continue;
            }

            PsiType type = parameter.getType();

            // 不是 String 就不处理了
            if (!"String".equals(type.getPresentableText())) {
                continue;
            }

            Header header = new Header();
            header.setRequired(isParameterRequired(parameter));
            header.setName(parameterName(parameter));

            String description = parameterMetadata(parameter, "description");
            if (description != null) {
                header.setDesc(description);
            }

            String example = parameterMetadata(parameter, "example");
            if (example != null) {
                header.setValue(example);
            }

            list.add(header);
        }
        return list;
    }

    /**
     * 构建请求 body
     *
     * @param parameter 请求参数
     * @return Body
     */
    @NotNull
    public static Body buildBody(@NotNull PsiParameter parameter) {
        Body root = new Body();
        PsiType type = parameter.getType();
        // 基本类型
        if (type instanceof PsiPrimitiveType || FieldTypeConstant.FIELD_TYPE.containsKey(type.getPresentableText())) {
            Body body = new Body();
            body.setRequired(DocViewUtils.isRequired(parameter));
            body.setName(parameter.getName());
            body.setType(parameter.getType().getPresentableText());
            body.setParent(root);
            // 子集合只有一个
            root.getChildList().add(body);
            return root;
        }

        // 对象类型：对对象进行解析
        PsiClass psiClass = PsiUtil.resolveClassInType(type);
        if (psiClass != null) {
            root.setQualifiedNameForClassType(psiClass.getQualifiedName());
            // 获取请求的参数中，是否存在泛型，将泛型与原始对象存储到 map 中
            PsiClassType psiClassType = (PsiClassType) type;
            Map<String, PsiType> genericsMap = CustomPsiUtils.getGenericsMap(psiClassType);
            for (PsiField field : psiClass.getAllFields()) {
                ProgressManager.checkCanceled();
                // 通用排除字段
                if (DocViewUtils.isExcludeField(field)) {
                    continue;
                }
                // 增加 genericsMap 参数传入，用于将泛型 T 替换为原始对象
                ParamPsiUtils.buildBodyParam(field, genericsMap, root, new HashMap<>());
            }
        }
        return root;
    }

    /**
     * 请求对象的 Json 格式
     *
     * @param parameter 参数
     * @return json 字符串
     */
    @NotNull
    public static String reqBodyJson(@NotNull PsiParameter parameter) {
        Map<String, Object> fieldMap = new LinkedHashMap<>();
        String name = parameter.getName();
        PsiType type = parameter.getType();

        if (type instanceof PsiPrimitiveType) {
            fieldMap.put(name, PsiTypesUtil.getDefaultValue(type));
        } else if (FieldTypeConstant.FIELD_TYPE.containsKey(type.getPresentableText())) {
            fieldMap.put(name, FieldTypeConstant.FIELD_TYPE.get(type.getPresentableText()));
        } else {
            PsiClass psiClass = PsiUtil.resolveClassInType(type);
            if (psiClass != null) {
                fieldMap = ParamPsiUtils.getFieldsAndDefaultValue(psiClass, null);
            }
        }

        return GsonFormatUtil.gsonFormat(fieldMap);

    }

    /**
     * 拼装为 kv 形式的键值对
     *
     * @param requestParam
     * @return
     */
    @NotNull
    public static String reqParamKV(List<Param> requestParam) {

        if (requestParam == null || requestParam.isEmpty()) {
            return "";
        }

        StringBuilder paramKV = new StringBuilder();

        for (Param param : requestParam) {
            ProgressManager.checkCanceled();
            paramKV.append("&").append(param.getName()).append("=").append(param.getExample());
        }

        return paramKV.substring(1);
    }

    /**
     * 解析方法中的参数
     *
     * @param psiMethod 方法
     * @return 参数
     */
    public static List<Param> buildFormParam(PsiMethod psiMethod) {

        if (!psiMethod.hasParameters()) {
            return null;
        }

        PsiParameter[] parameters = psiMethod.getParameterList().getParameters();

        Set<String> paramNameSet = new HashSet<>();
        List<Param> list = new ArrayList<>();
        for (PsiParameter parameter : parameters) {
            ProgressManager.checkCanceled();

            // 有 @RequestBody 注解
            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_BODY, 0)) {
                continue;
            }

            // 有 @RequestHeader 注解
            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_HEADER, 0)) {
                continue;
            }

            // 需要排除的字段
            if (DocViewUtils.isExcludeParameter(parameter)) {
                continue;
            }

            // 已经包含该字段
            if (!paramNameSet.add(parameter.getName())) {
                continue;
            }

            PsiType type = parameter.getType();

            if (type instanceof PsiPrimitiveType || FieldTypeConstant.FIELD_TYPE.containsKey(type.getPresentableText())) {
                list.add(buildPramFromParameter(psiMethod, parameter));
            } else if (InheritanceUtil.isInheritor(type, "org.springframework.core.io.InputStreamSource")) {
                list.add(buildPramFromParameter(psiMethod, parameter));
            } else if (InheritanceUtil.isInheritor(type, CommonClassNames.JAVA_UTIL_COLLECTION)) {
                list.add(buildPramFromParameter(psiMethod, parameter));
            } else if (InheritanceUtil.isInheritor(type, CommonClassNames.JAVA_UTIL_MAP)) {
                list.add(buildPramFromParameter(psiMethod, parameter));
            } else {
                PsiClass fieldClass = PsiUtil.resolveClassInClassTypeOnly(type);
                if (fieldClass == null) {
                    continue;
                }
                // 参数是类, get 请求只有一层
                PsiField[] psiFields = fieldClass.getAllFields();
                for (PsiField field : psiFields) {
                    ProgressManager.checkCanceled();
                    // 已经包含该字段
                    if (!paramNameSet.add(field.getName())) {
                        continue;
                    }
                    if (field.getType() instanceof PsiPrimitiveType || FieldTypeConstant.FIELD_TYPE.containsKey(field.getType().getPresentableText())) {
                        list.add(buildPramFromField(field));
                    }

                }
            }

        }
        return list;

    }

    @NotNull
    private static Param buildPramFromField(PsiField field) {

        Param param = new Param();
        param.setPsiElement(field);
        param.setRequired(DocViewUtils.isRequired(field));
        param.setName(field.getName());
        param.setDesc(DocViewUtils.fieldDesc(field));
        param.setType(field.getType().getPresentableText());
        PsiDocComment comment = DependencySourceComments.documentationField(field).getDocComment();
        param.setSince(CustomPsiCommentUtils.tagDocComment(comment, "since"));
        param.setVersion(CustomPsiCommentUtils.tagDocComment(comment, "version"));

        return param;
    }

    @NotNull
    private static Param buildPramFromParameter(PsiMethod psiMethod, PsiParameter parameter) {

        Param param = new Param();
        param.setRequired(isParameterRequired(parameter));
        param.setName(parameterName(parameter));
        param.setType(parameter.getType().getPresentableText());

        String description = parameterMetadata(parameter, "description");
        if (description != null) {
            param.setDesc(description);
        }

        String example = parameterMetadata(parameter, "example");
        if (example != null) {
            param.setExample(example);
        }

        // 备注需要从注释中获取
        PsiDocComment docComment = psiMethod.getDocComment();
        if (docComment != null && param.getDesc() == null) {
            param.setDesc(CustomPsiCommentUtils.paramDocComment(docComment, parameter));
        }

        param.setSince(CustomPsiCommentUtils.tagDocComment(docComment, "since"));
        param.setVersion(CustomPsiCommentUtils.tagDocComment(docComment, "version"));

        return param;
    }

    private static String parameterName(PsiParameter parameter) {
        PsiAnnotation springAnnotation = springBindingAnnotation(parameter);
        if (springAnnotation != null) {
            String springName = AnnotationUtil.getStringAttributeValue(springAnnotation, "name");
            String springValue = AnnotationUtil.getStringAttributeValue(springAnnotation, "value");
            boolean hasName = StringUtils.isNotBlank(springName);
            boolean hasValue = StringUtils.isNotBlank(springValue);

            if (hasName && hasValue && !springName.equals(springValue)) {
                return parameter.getName();
            }
            if (hasName) {
                return springName;
            }
            if (hasValue) {
                return springValue;
            }
        }

        String openApiName = parameterMetadata(parameter, "name");
        return openApiName == null ? parameter.getName() : openApiName;
    }

    private static String parameterMetadata(PsiParameter parameter, String attributeName) {
        PsiAnnotation openApiParameter = parameter.getAnnotation(SwaggerConstant.PARAMETER);
        if (openApiParameter == null) {
            return null;
        }

        if ("example".equals(attributeName) && hasCompoundParameterExample(openApiParameter)) {
            return null;
        }

        String value = AnnotationUtil.getStringAttributeValue(openApiParameter, attributeName);
        return StringUtils.isNotBlank(value) ? value : null;
    }

    private static boolean hasCompoundParameterExample(PsiAnnotation openApiParameter) {
        return hasNonEmptyCompoundMember(openApiParameter, "examples")
                || hasNonEmptyCompoundMember(openApiParameter, "content")
                || hasNonEmptyCompoundMember(openApiParameter, "array");
    }

    private static boolean hasNonEmptyCompoundMember(PsiAnnotation annotation, String attributeName) {
        for (PsiNameValuePair attribute : annotation.getParameterList().getAttributes()) {
            ProgressManager.checkCanceled();
            if (attributeName.equals(attribute.getAttributeName())) {
                PsiAnnotationMemberValue value = attribute.getValue();
                if (value instanceof PsiArrayInitializerMemberValue arrayValue) {
                    return arrayValue.getInitializers().length > 0;
                }
                if (value instanceof PsiAnnotation nestedAnnotation) {
                    return nestedAnnotation.getParameterList().getAttributes().length > 0;
                }
                return false;
            }
        }
        return false;
    }

    private static PsiAnnotation springBindingAnnotation(PsiParameter parameter) {
        for (String annotationName : List.of(SpringConstant.REQUEST_PARAM, SpringConstant.PATH_VARIABLE,
                SpringConstant.REQUEST_HEADER)) {
            ProgressManager.checkCanceled();
            PsiAnnotation annotation = parameter.getAnnotation(annotationName);
            if (annotation != null) {
                return annotation;
            }
        }
        return null;
    }

    private static boolean isParameterRequired(PsiParameter parameter) {
        Settings settings = Settings.getInstance(parameter.getProject());
        if (AnnotationUtil.isAnnotated(parameter, settings.getRequiredFieldAnnotation(), 0)) {
            return true;
        }

        PsiAnnotation springAnnotation = springBindingAnnotation(parameter);
        if (springAnnotation != null) {
            String annotationName = springAnnotation.getQualifiedName();
            if ((SpringConstant.REQUEST_PARAM.equals(annotationName) || SpringConstant.REQUEST_HEADER.equals(annotationName))
                    && hasCustomSpringDefaultValue(springAnnotation)) {
                return false;
            }

            Boolean required = declaredBooleanValue(springAnnotation, "required");
            return required == null || required;
        }

        PsiAnnotation openApiParameter = parameter.getAnnotation(SwaggerConstant.PARAMETER);
        Boolean openApiRequired = openApiParameter == null ? null : declaredBooleanValue(openApiParameter, "required");
        return openApiRequired == null ? DocViewUtils.isRequired(parameter) : openApiRequired;
    }

    private static boolean hasCustomSpringDefaultValue(PsiAnnotation annotation) {
        String defaultValue = AnnotationUtil.getStringAttributeValue(annotation, "defaultValue");
        return defaultValue != null && !SpringConstant.DEFAULT_VALUE_SENTINEL.equals(defaultValue);
    }

    private static Boolean declaredBooleanValue(PsiAnnotation annotation, String attributeName) {
        for (PsiNameValuePair attribute : annotation.getParameterList().getAttributes()) {
            ProgressManager.checkCanceled();
            if (attributeName.equals(attribute.getAttributeName())) {
                String value = attribute.getLiteralValue();
                if ("true".equalsIgnoreCase(value)) {
                    return true;
                }
                if ("false".equalsIgnoreCase(value)) {
                    return false;
                }
                return null;
            }
        }
        return null;
    }

}
