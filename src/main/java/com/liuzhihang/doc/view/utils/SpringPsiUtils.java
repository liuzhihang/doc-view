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

    private static final Set<String> OTHER_BINDINGS = Set.of(SpringConstant.COOKIE_VALUE,
            SpringConstant.REQUEST_ATTRIBUTE, SpringConstant.SESSION_ATTRIBUTE, SpringConstant.MATRIX_VARIABLE,
            SpringConstant.REQUEST_PART);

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
        PsiAnnotation mapping = AnnotationUtil.findAnnotation(psiMethod, SpringConstant.MAPPING_ANNOTATIONS);
        if (mapping == null) {
            return GET;
        }
        List<String> methods = mappingMethods(mapping);
        PsiClass owner = psiMethod.getContainingClass();
        PsiAnnotation parent = methods.isEmpty() && owner != null
                ? AnnotationUtil.findAnnotation(owner, SpringConstant.REQUEST_MAPPING) : null;
        return StringUtils.defaultIfBlank(effectiveMethod(mappingMethods(parent), methods), GET);
    }

    /** Preserve all declarations so HTTP generation can reject ambiguous mappings. */
    public static List<String> mappingMethods(PsiAnnotation mapping) {
        if (mapping == null) {
            return List.of();
        }
        String fixed = switch (mapping.getQualifiedName()) {
            case SpringConstant.GET_MAPPING -> GET;
            case SpringConstant.POST_MAPPING -> POST;
            case SpringConstant.PUT_MAPPING -> PUT;
            case SpringConstant.DELETE_MAPPING -> DELETE;
            case SpringConstant.PATCH_MAPPING -> PATCH;
            case null, default -> null;
        };
        if (fixed != null) {
            return List.of(fixed);
        }
        PsiAnnotationMemberValue value = mapping.findDeclaredAttributeValue("method");
        if (value == null) {
            return List.of();
        }
        PsiAnnotationMemberValue[] items = value instanceof PsiArrayInitializerMemberValue array
                ? array.getInitializers() : new PsiAnnotationMemberValue[]{value};
        List<String> names = new ArrayList<>(items.length);
        for (PsiAnnotationMemberValue item : items) {
            ProgressManager.checkCanceled();
            String name = item instanceof PsiReferenceExpression reference ? reference.getReferenceName()
                    : constantString(item);
            names.add(StringUtils.defaultString(name));
        }
        return names;
    }

    public static String effectiveMethod(List<String> classMethods, List<String> methodMethods) {
        List<String> methods = methodMethods.isEmpty() ? classMethods : methodMethods;
        return methods.isEmpty() ? "" : methods.getFirst().toUpperCase(Locale.ROOT);
    }

    @NotNull
    public static String path(PsiClass psiClass, @NotNull PsiMethod psiMethod) {
        return joinPath(classPath(psiClass), methodPath(psiMethod));
    }

    @NotNull
    public static String classPath(PsiClass psiClass) {
        String mappingPath = path(AnnotationUtil.findAnnotation(psiClass, SpringConstant.REQUEST_MAPPING));
        String feignPath = firstDeclaredString(
                AnnotationUtil.findAnnotation(psiClass, SpringConstant.FEIGN_CLIENT), "path");
        return joinPath(feignPath, mappingPath);
    }

    public static String methodPath(PsiMethod psiMethod) {
        return path(AnnotationUtil.findAnnotation(psiMethod, SpringConstant.MAPPING_ANNOTATIONS));
    }

    private static String path(PsiAnnotation annotation) {
        String value = firstDeclaredString(annotation, "value");
        return normalizePath(StringUtils.isBlank(value) ? firstDeclaredString(annotation, "path") : value);
    }

    /** Trim only the boundary between path segments. A final slash is part of the route. */
    public static String joinPath(String prefix, String suffix) {
        String left = normalizePath(prefix);
        String right = normalizePath(suffix);
        return right.isEmpty() ? left : StringUtils.stripEnd(left, "/") + right;
    }

    private static String normalizePath(String path) {
        return StringUtils.isBlank(path) ? "" : "/" + StringUtils.stripStart(path.trim(), "/");
    }

    private static String firstDeclaredString(PsiAnnotation annotation, String attribute) {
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
        return constantString(value);
    }

    private static String constantString(PsiAnnotationMemberValue value) {
        Object evaluated = JavaPsiFacade.getInstance(value.getProject())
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
        return buildHeader(psiMethod, contentType(psiMethod), method(psiMethod));
    }

    public static List<Header> buildHeader(@NotNull PsiMethod psiMethod, @NotNull ContentTypeEnum contentType,
                                            @NotNull String requestMethod) {
        List<Header> list = new ArrayList<>();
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
            String alias = bindingAlias(parameter);
            header.setName(parameterName(parameter, alias));
            header.setBindingName(StringUtils.defaultIfBlank(alias, parameter.getName()));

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

        if (list.stream().noneMatch(header -> contentType.getKey().equalsIgnoreCase(header.getName()))
                && (contentType == ContentTypeEnum.JSON || hasFormBody(psiMethod, requestMethod))) {
            Header inferred = new Header();
            inferred.setRequired(true);
            inferred.setName(contentType.getKey());
            inferred.setValue(contentType.getValue());
            list.addFirst(inferred);
        }
        return list;
    }

    private static boolean hasFormBody(PsiMethod method, String requestMethod) {
        if (GET.equals(requestMethod) || HEAD.equals(requestMethod)) {
            return false;
        }
        boolean requestParam = false;
        for (PsiParameter parameter : method.getParameterList().getParameters()) {
            ProgressManager.checkCanceled();
            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_HEADER, 0)
                    || AnnotationUtil.isAnnotated(parameter, SpringConstant.PATH_VARIABLE, 0)
                    || DocViewUtils.isExcludeParameter(parameter)) {
                continue;
            }
            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_PARAM, 0)) {
                requestParam = true;
            } else if (!AnnotationUtil.isAnnotated(parameter, OTHER_BINDINGS, 0)) {
                // The legacy unannotated form object still contributes a body.
                return true;
            }
        }
        return requestParam && consumesForm(method);
    }

    private static boolean consumesForm(PsiMethod method) {
        String consumes = firstDeclaredString(AnnotationUtil.findAnnotation(method, SpringConstant.MAPPING_ANNOTATIONS),
                "consumes");
        PsiClass owner = method.getContainingClass();
        if (StringUtils.isBlank(consumes) && owner != null) {
            consumes = firstDeclaredString(AnnotationUtil.findAnnotation(owner, SpringConstant.REQUEST_MAPPING), "consumes");
        }
        return ContentTypeEnum.FORM.getValue().equalsIgnoreCase(StringUtils.trim(StringUtils.substringBefore(consumes, ";")));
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
        return buildFormParam(psiMethod, method(psiMethod), contentType(psiMethod));
    }

    public static List<Param> buildFormParam(PsiMethod psiMethod, String requestMethod, ContentTypeEnum contentType) {
        if (!psiMethod.hasParameters()) {
            return null;
        }

        PsiParameter[] parameters = psiMethod.getParameterList().getParameters();

        boolean mayHaveForm = contentType == ContentTypeEnum.FORM && !GET.equals(requestMethod) && !HEAD.equals(requestMethod);
        boolean explicitForm = mayHaveForm && consumesForm(psiMethod);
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

            Param.Location location = Param.Location.QUERY;
            if (AnnotationUtil.isAnnotated(parameter, SpringConstant.PATH_VARIABLE, 0)) {
                location = Param.Location.PATH;
            } else if (AnnotationUtil.isAnnotated(parameter, OTHER_BINDINGS, 0)) {
                location = Param.Location.OMITTED;
            } else if (mayHaveForm && (explicitForm || !AnnotationUtil.isAnnotated(parameter, SpringConstant.REQUEST_PARAM, 0))) {
                location = Param.Location.FORM;
            }
            PsiType type = parameter.getType();
            if (type instanceof PsiPrimitiveType || FieldTypeConstant.FIELD_TYPE.containsKey(type.getPresentableText())
                    || InheritanceUtil.isInheritor(type, "org.springframework.core.io.InputStreamSource")
                    || InheritanceUtil.isInheritor(type, CommonClassNames.JAVA_UTIL_COLLECTION)
                    || InheritanceUtil.isInheritor(type, CommonClassNames.JAVA_UTIL_MAP)) {
                Param param = buildPramFromParameter(psiMethod, parameter);
                param.setLocation(location);
                list.add(param);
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
                        Param param = buildPramFromField(field);
                        param.setLocation(location);
                        list.add(param);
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
        String alias = bindingAlias(parameter);
        param.setName(parameterName(parameter, alias));
        param.setBindingName(StringUtils.defaultIfBlank(alias, parameter.getName()));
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

    private static String parameterName(PsiParameter parameter, String alias) {
        if (alias != null) return alias;
        String openApiName = parameterMetadata(parameter, "name");
        return openApiName == null ? parameter.getName() : openApiName;
    }

    private static String bindingAlias(PsiParameter parameter) {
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
        return null;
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
