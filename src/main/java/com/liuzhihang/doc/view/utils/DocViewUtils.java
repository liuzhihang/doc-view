package com.liuzhihang.doc.view.utils;

import com.intellij.codeInsight.AnnotationUtil;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectFileIndex;
import com.intellij.openapi.util.Computable;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.psi.*;
import com.intellij.psi.javadoc.PsiDocComment;
import com.intellij.psi.javadoc.PsiDocTag;
import com.intellij.psi.util.InheritanceUtil;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.util.IncorrectOperationException;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.constant.JsonPropertyConstant;
import com.liuzhihang.doc.view.constant.SpringConstant;
import com.liuzhihang.doc.view.constant.SwaggerConstant;
import com.liuzhihang.doc.view.dto.DocViewParamData;
import com.liuzhihang.doc.view.exception.DocViewException;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * DocView 通用处理类
 * <p>
 * 从 settings 中获取配置,以及用户自定义的配置进行判断 统一返回
 *
 * @author liuzhihang
 * @date 2021/6/10 20:10
 */
public class DocViewUtils {

    private DocViewUtils() {
    }


    /**
     * 判断是否是 DocView  的类
     *
     * @param psiClass
     * @return
     */
    public static boolean isDocViewClass(@Nullable PsiClass psiClass) {

        if (psiClass == null || psiClass.isAnnotationType() || psiClass.isEnum()) {
            return false;
        }

        // Spring Controller 还需要检查方法是否满足条件
        if (SpringPsiUtils.isSpringClass(psiClass)) {
            return true;
        }

        if (psiClass.isInterface()) {
            return Settings.getInstance(psiClass.getProject()).getIncludeNormalInterface() || DubboPsiUtils.isDubboClass(psiClass) || FeignPsiUtil.isFeignClass(psiClass);
        }

        // 其他判断在下面添加

        return false;
    }

    /**
     * 判断当前方法是不是 Doc View 的方法
     *
     * @param psiMethod
     * @return
     */
    public static boolean isDocViewMethod(@Nullable PsiMethod psiMethod) {

        if (psiMethod == null) {
            return false;
        }

        if (SpringPsiUtils.isSpringMethod(psiMethod)) {
            return true;
        }

        if (DubboPsiUtils.isDubboMethod(psiMethod)) {
            return true;
        }

        // 其他判断在下面添加

        return false;
    }

    /**
     * 匿名类和内部类可能返回 null
     * <p>
     * 文档标题(接口分类):
     * 从类/类注释中获取标题
     *
     * @param psiClass
     * @return
     */
    @NotNull
    public static String getTitle(@NotNull PsiClass psiClass) {

        return ApplicationManager.getApplication().runReadAction((Computable<String>) () -> {
            Settings settings = Settings.getInstance(psiClass.getProject());

            if (settings.getTitleUseCommentTag()) {
                // 注释 @DocView.Title
                String docTitleTagValue = CustomPsiCommentUtils.tagDocComment(psiClass.getDocComment(), settings.getTitleTag());

                if (StringUtils.isNotBlank(docTitleTagValue)) {
                    return docTitleTagValue;
                }
            }

            if (settings.getTitleClassComment()) {
                // 获取类注释

                String comment = limitCommentTitle(CustomPsiCommentUtils.documentation(psiClass.getDocComment()).title(), settings);

                if (StringUtils.isNotBlank(comment)) {
                    return comment;
                }
            }

            if (settings.getTitleUseSimpleClassName()) {
                String className = psiClass.getName();
                if (StringUtils.isNotBlank(className)) {
                    return className;
                }
            }

            if (settings.getTitleUseFullClassName()) {
                // 获取全类名
                String fullClassName = psiClass.getQualifiedName();

                if (StringUtils.isNotBlank(fullClassName)) {
                    return fullClassName;
                }
            }

            return "DocView";
        });
    }

    /**
     * 获取方法名字:
     * <p>
     * 方法名字(接口标题):
     * <p>
     * 支持 Swagger/方法名/自定义注释 tag
     * <p>
     * 普通方法注释遵循首行和字符上限设置
     *
     * @param psiMethod 当前方法
     * @return
     */
    @NotNull
    public static String getName(@NotNull PsiMethod psiMethod) {

        return ApplicationManager.getApplication().runReadAction((Computable<String>) () -> {
            Settings settings = Settings.getInstance(psiMethod.getProject());
            // swagger v3 @Operation
            if (settings.getNameUseSwagger3()) {
                PsiAnnotation tagAnnotation = psiMethod.getAnnotation(SwaggerConstant.OPERATION);
                if (tagAnnotation != null) {
                    String summary = AnnotationUtil.getStringAttributeValue(tagAnnotation, "summary");
                    if (StringUtils.isNotBlank(summary)) {
                        return summary;
                    }
                }
            }
            // swagger @ApiOperation
            if (settings.getNameUseSwagger()) {
                PsiAnnotation apiAnnotation = psiMethod.getAnnotation(SwaggerConstant.API_OPERATION);
                if (apiAnnotation != null) {
                    String value = AnnotationUtil.getStringAttributeValue(apiAnnotation, "value");
                    if (StringUtils.isNotBlank(value)) {
                        return value;
                    }
                }
            }

            // 注释上的 tag
            if (settings.getNameUseCommentTag()) {
                String comment = CustomPsiCommentUtils.tagDocComment(psiMethod.getDocComment(), settings.getNameTag());

                if (StringUtils.isNotBlank(comment)) {
                    return comment;
                }
            }

            if (settings.getNameMethodComment()) {

                // 方法注释
                CustomPsiCommentUtils.JavadocText text = CustomPsiCommentUtils.documentation(psiMethod.getDocComment());
                String comment = settings.isNameCommentFirstLine() ? text.title() : text.allText();
                if (StringUtils.isNotBlank(comment)) {
                    return limitCommentTitle(comment, settings);
                }
            }

            return psiMethod.getName();
        });
    }

    /**
     * 获取方法描述, 方法描述直接获取注释
     * <p>
     * 可从 Settings 中按照配置获取
     *
     * @param psiMethod
     * @return
     */
    @NotNull
    public static String getMethodDesc(@NotNull PsiMethod psiMethod) {

        return ApplicationManager.getApplication().runReadAction((Computable<String>) () -> {

            Settings settings = Settings.getInstance(psiMethod.getProject());

            // 从 swagger3 中获取描述
            if (settings.getDescUseSwagger3()) {
                PsiAnnotation operationAnnotation = psiMethod.getAnnotation(SwaggerConstant.OPERATION);
                if (operationAnnotation != null) {
                    String description = AnnotationUtil.getStringAttributeValue(operationAnnotation, "description");
                    if (StringUtils.isNotBlank(description)) {
                        return description;
                    }
                }
            }
            // 先从 swagger 中获取描述
            if (settings.getDescUseSwagger()) {
                PsiAnnotation apiOperationAnnotation = psiMethod.getAnnotation(SwaggerConstant.API_OPERATION);
                if (apiOperationAnnotation != null) {
                    String notes = AnnotationUtil.getStringAttributeValue(apiOperationAnnotation, "notes");
                    if (StringUtils.isNotBlank(notes)) {
                        return notes;
                    }
                }
            }
            // 最后从注释中获取

            return settings.isDescCommentBody() ? CustomPsiCommentUtils.documentation(psiMethod.getDocComment()).description() : "";
        });
    }

    /**
     * 判断是否是需要排除的字段
     *
     * @param psiField
     * @return 需要排除字段, 返回 true
     */
    @NotNull
    public static boolean isExcludeField(@NotNull PsiField psiField) {

        return ApplicationManager.getApplication().runReadAction((Computable<Boolean>) () -> {
            Settings settings = Settings.getInstance(psiField.getProject());

            if (settings.getExcludeFieldNames().contains(psiField.getName())) {
                return true;
            }
            // 排除掉被 static 修饰的字段
            if (CustomPsiUtils.hasModifierProperty(psiField, PsiModifier.STATIC)) {
                return true;
            }

            if (CustomPsiUtils.hasModifierProperty(psiField, PsiModifier.TRANSIENT)) {
                return true;
            }

            // 排除部分注解的字段
            if (AnnotationUtil.isAnnotated(psiField, settings.getExcludeFieldAnnotation(), 0)) {
                return true;
            }

            PsiClass containingClass = psiField.getContainingClass();
            if (containingClass == null) {
                return true;
            }

            return excludeClassPackage(containingClass, settings);
        });
    }

    /**
     * 是否在需要排除的包内
     *
     * @param psiClass
     * @param settings
     * @return 需要排除 返回 true
     */
    private static boolean excludeClassPackage(@NotNull PsiClass psiClass, @NotNull Settings settings) {

        String qualifiedName = psiClass.getQualifiedName();

        if (qualifiedName == null) {
            return true;
        }

        for (String packagePrefix : settings.getExcludeClassPackage()) {

            if (qualifiedName.startsWith(packagePrefix)) {
                return true;
            }
        }

        return false;
    }

    public static String getClassDesc(@NotNull PsiClass psiClass) {
        return ApplicationManager.getApplication().runReadAction((Computable<String>) () ->
                Settings.getInstance(psiClass.getProject()).isDescCommentBody()
                        ? CustomPsiCommentUtils.documentation(psiClass.getDocComment()).description() : "");
    }

    private static String limitCommentTitle(String text, Settings settings) {
        int count = text.codePointCount(0, text.length());
        int limit = settings.getCommentTitleMaxLength();
        return count <= limit ? text : text.substring(0, text.offsetByCodePoints(0, limit));
    }

    /**
     * 判断是否是需要排除的字段
     *
     * @param psiParameter
     * @return
     */
    @NotNull
    public static boolean isExcludeParameter(@NotNull PsiParameter psiParameter) {

        Settings settings = Settings.getInstance(psiParameter.getProject());

        PsiType parameterType = psiParameter.getType();

        Set<String> excludeParameterTypeSet = settings.getExcludeParameterType();

        for (String excludeParameterType : excludeParameterTypeSet) {

            if (InheritanceUtil.isInheritor(parameterType, excludeParameterType)) {
                return true;
            }
        }

        if (settings.getExcludeFieldNames().contains(psiParameter.getName())) {
            return true;
        }

        return false;
    }

    /**
     * 判断字段是否必填
     *
     * @param field 字段
     * @return 是否必填
     */
    public static boolean isRequired(@NotNull PsiField field) {

        return ApplicationManager.getApplication().runReadAction((Computable<Boolean>) () -> {
            Settings settings = Settings.getInstance(field.getProject());

            // OpenAPI 3 的显式模式优先于 Doc View 的 AUTO 来源。
            PsiAnnotation schemaAnnotation = field.getAnnotation(SwaggerConstant.SCHEMA);
            if (schemaAnnotation != null) {
                PsiAnnotationMemberValue modeValue = schemaAnnotation.findAttributeValue("requiredMode");
                if (modeValue instanceof PsiReferenceExpression referenceExpression) {
                    PsiElement resolved = referenceExpression.resolve();
                    if (resolved instanceof PsiEnumConstant enumConstant) {
                        PsiClass enumClass = enumConstant.getContainingClass();
                        if (enumClass != null
                                && (SwaggerConstant.SCHEMA + ".RequiredMode").equals(enumClass.getQualifiedName())) {
                            if ("REQUIRED".equals(enumConstant.getName())) {
                                return true;
                            }
                            if ("NOT_REQUIRED".equals(enumConstant.getName())) {
                                return false;
                            }
                        }
                    }
                }
            }

            if (AnnotationUtil.isAnnotated(field, settings.getRequiredFieldAnnotation(), 0)) {
                return true;
            }
            // swagger @ApiModelProperty
            PsiAnnotation apiModelPropertyAnnotation = field.getAnnotation(SwaggerConstant.API_MODEL_PROPERTY);
            if (apiModelPropertyAnnotation != null) {
                PsiAnnotationMemberValue value = apiModelPropertyAnnotation.findAttributeValue("required");
                if (value != null && Boolean.TRUE.equals(JavaPsiFacade.getInstance(field.getProject())
                        .getConstantEvaluationHelper().computeConstantExpression(value))) {
                    return true;
                }
            }

            if (settings.getRequiredUseCommentTag()) {
                // 查看注释
                PsiDocComment docComment = field.getDocComment();

                if (docComment == null) {
                    // 没有注释, 非必填
                    return false;
                }

                PsiDocTag requiredTag = docComment.findTagByName(settings.getRequired());

                if (requiredTag != null) {
                    return true;
                }

            }

            return false;
        });

    }

    public static boolean isRequired(@NotNull PsiParameter psiParameter) {

        Settings settings = Settings.getInstance(psiParameter.getProject());

        // 必填标识
        if (AnnotationUtil.isAnnotated(psiParameter, settings.getRequiredFieldAnnotation(), 0)) {
            return true;
        }

        if (AnnotationUtil.isAnnotated(psiParameter, SpringConstant.REQUEST_PARAM, 0)) {
            PsiAnnotation annotation = psiParameter.getAnnotation(SpringConstant.REQUEST_PARAM);
            if (annotation != null) {
                // 没有设置注解参数
                PsiNameValuePair[] nameValuePairs = annotation.getParameterList().getAttributes();
                for (PsiNameValuePair nameValuePair : nameValuePairs) {
                    if (nameValuePair.getAttributeName().equalsIgnoreCase("required") && Objects.requireNonNull(nameValuePair.getLiteralValue()).equalsIgnoreCase("false")) {
                        return false;
                    }
                }
                return true;
            }
        }

        return false;
    }

    /**
     * 获取字段名称，需要处理注解，有些字段自己指定了名称
     *
     * @return 字段名称
     */
    public static String fieldName(PsiField field) {
        return ApplicationManager.getApplication().runReadAction((Computable<String>) () -> {
            Settings settings = Settings.getInstance(field.getProject());
            Boolean useJsonProperty = settings.getFieldNameJsonProperty();
            if (!useJsonProperty) {
                return field.getName();
            }
            // 判断是否有注解
            if (!AnnotationUtil.isAnnotated(field, settings.getFieldNameAnnotation(), 0)) {
                return field.getName();
            }
            // 从注解中解析字段名称
            PsiAnnotation jsonPropertyAnnotation = field.getAnnotation(JsonPropertyConstant.JSON_PROPERTY);
            if (jsonPropertyAnnotation != null) {
                PsiAnnotationMemberValue value = jsonPropertyAnnotation.findAttributeValue("value");
                if (value != null && StringUtils.isNotBlank(value.getText())) {
                    return value.getText().replace("\"", "");
                }
            }
            return field.getName();
        });
    }

    /**
     * 获取字段的描述
     * <p>
     * 优先从 swagger 中获取注释
     *
     * @param psiField
     * @return
     */
    @NotNull
    public static String fieldDesc(@NotNull PsiField psiField) {

        return ApplicationManager.getApplication().runReadAction((Computable<String>) () -> {
            // swagger v3 @Schema
            PsiAnnotation schemaAnnotation = psiField.getAnnotation(SwaggerConstant.SCHEMA);
            if (schemaAnnotation != null) {
                PsiAnnotationMemberValue descriptionValue = schemaAnnotation.findDeclaredAttributeValue("description");
                String description = evaluateStringConstant(psiField.getProject(), descriptionValue);
                if (description != null) {
                    return description;
                }
            }
            // swagger @ApiModelProperty
            PsiAnnotation apiModelPropertyAnnotation = psiField.getAnnotation(SwaggerConstant.API_MODEL_PROPERTY);
            if (apiModelPropertyAnnotation != null) {
                String description = evaluateStringConstant(psiField.getProject(),
                        apiModelPropertyAnnotation.findAttributeValue("value"));
                if (description != null) return description;
            }

            PsiField documentationField = DependencySourceComments.documentationField(psiField);
            PsiComment comment = PsiTreeUtil.findChildOfType(documentationField, PsiComment.class);

            if (comment != null) {
                // param.setExample();
                // 参数举例, 使用 tag 判断
                if (comment instanceof PsiDocComment) {
                    return CustomPsiCommentUtils.tagDocComment((PsiDocComment) comment);
                }
                return CustomPsiCommentUtils.fieldComment(comment);
            }
            return "";
        });
    }

    /** Shared by the editor's background row preparation and the final write preflight. */
    public static boolean isWritableField(@Nullable PsiField field) {
        if (field == null || !field.isValid() || !field.isPhysical() || field instanceof PsiCompiledElement || !field.isWritable()
                || field.getProject().isDisposed() || !(field.getContainingFile() instanceof PsiJavaFile file)) {
            return false;
        }
        // In "String a, b;" both fields use the first field's modifier list and annotations.
        PsiModifierList modifiers = field.getModifierList();
        if (modifiers == null || modifiers.getParent() != field) return false;
        PsiField next = PsiTreeUtil.getNextSiblingOfType(field, PsiField.class);
        if (next != null && next.getModifierList() == modifiers) return false;
        var source = file.getVirtualFile();
        return source != null && source.isValid() && source.isWritable()
                && ProjectFileIndex.getInstance(field.getProject()).isInContent(source);
    }

    public static void writeComment(Project project, @NotNull Map<PsiElement, DocViewParamData> modifyBodyMap) {
        if (modifyBodyMap.isEmpty()) return;
        if (project.isDisposed()) throw new DocViewException(DocViewBundle.message("param.write.invalid.target"));
        if (DumbService.isDumb(project)) throw new DocViewException(DocViewBundle.message("param.write.indexing"));

        // Prepare all replacements before modifying any file, including mixed batches.
        List<Runnable> writes = new ArrayList<>();
        for (var entry : modifyBodyMap.entrySet()) {
            if (!(entry.getKey() instanceof PsiField field) || !isWritableField(field)
                    || field.getProject() != project) {
                throw new DocViewException(DocViewBundle.message("param.write.invalid.target"));
            }
            DocViewParamData data = entry.getValue();
            PsiAnnotation schema = field.getAnnotation(SwaggerConstant.SCHEMA);
            PsiAnnotation swagger = field.getAnnotation(SwaggerConstant.API_MODEL_PROPERTY);
            if (schema != null) {
                writes.add(prepareSchemaWrite(project, field, schema, data));
            } else if (swagger != null) {
                writes.add(prepareSwaggerWrite(project, field, swagger, data));
            } else {
                writes.add(prepareCommentWrite(project, field, data));
            }
        }
        WriteCommandAction.writeCommandAction(project)
                .withName(DocViewBundle.message("action.apply.source"))
                .run(() -> writes.forEach(Runnable::run));
    }

    private static boolean requiredChange(PsiField field, boolean required, boolean swagger) {
        if (required == isRequired(field)) return false;
        Settings settings = Settings.getInstance(field.getProject());
        // Plain fields can change their tag. Swagger edits only change the annotation.
        PsiDocComment comment = field.getDocComment();
        boolean conflict = required
                ? !swagger && !settings.getRequiredUseCommentTag()
                : AnnotationUtil.isAnnotated(field, settings.getRequiredFieldAnnotation(), 0)
                || (swagger && settings.getRequiredUseCommentTag() && comment != null
                    && comment.findTagByName(settings.getRequired()) != null);
        if (conflict) {
            throw new DocViewException(DocViewBundle.message("param.write.required.conflict", field.getName()));
        }
        return true;
    }

    private static Runnable prepareSwaggerWrite(Project project, PsiField field, PsiAnnotation annotation,
                                                DocViewParamData data) {
        PsiClass type = annotation.resolveAnnotationType();
        if (type == null || type.findMethodsByName("value", false).length == 0
                || type.findMethodsByName("required", false).length == 0
                || PsiTreeUtil.hasErrorElements(annotation)) {
            throw new DocViewException(DocViewBundle.message("param.write.invalid.annotation"));
        }
        String description = StringUtils.defaultString(data.getDesc());
        boolean required = Boolean.TRUE.equals(data.getRequired());
        PsiElementFactory factory = PsiElementFactory.getInstance(project);
        PsiExpression value = description.equals(fieldDesc(field)) ? null
                : factory.createExpressionFromText("\"" + StringUtil.escapeStringCharacters(description) + "\"", field);
        PsiExpression flag = requiredChange(field, required, true)
                ? factory.createExpressionFromText(Boolean.toString(required), field) : null;
        return () -> {
            if (value != null) annotation.setDeclaredAttributeValue("value", value);
            if (flag != null) annotation.setDeclaredAttributeValue("required", flag);
        };
    }

    private static Runnable prepareCommentWrite(Project project, PsiField field, DocViewParamData data) {
        PsiDocComment original = field.getDocComment();
        String description = StringUtils.defaultString(data.getDesc());
        boolean required = Boolean.TRUE.equals(data.getRequired());
        String tagName = Settings.getInstance(project).getRequired();
        boolean changeRequired = requiredChange(field, required, false);
        boolean changeDescription = !description.equals(fieldDesc(field));
        PsiElementFactory factory = PsiElementFactory.getInstance(project);
        boolean addTag = changeRequired && required && (original == null || original.findTagByName(tagName) == null);
        if (addTag && !tagName.matches("[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}.-]*")) {
            throw new DocViewException(DocViewBundle.message("param.write.unsafe.comment"));
        }
        if (original != null && !changeDescription) {
            // Keep inline links, spacing and the source description untouched when toggling the tag.
            PsiDocTag newTag = addTag ? factory.createDocTagFromText("@" + tagName) : null;
            return () -> {
                if (newTag != null) original.add(newTag);
                if (changeRequired && !required) {
                    for (PsiDocTag tag : original.findTagsByName(tagName)) tag.delete();
                }
            };
        }

        if (description.contains("*/") || description.matches("(?s).*\\\\u+[0-9a-fA-F]{4}.*")
                || description.lines().anyMatch(line -> line.matches("\\s*\\**\\s*@.*"))) {
            throw new DocViewException(DocViewBundle.message("param.write.unsafe.comment"));
        }
        boolean markdown = original != null && original.isMarkdownComment();
        String continuation = markdown ? "\n/// " : "\n * ";
        StringBuilder text = new StringBuilder(markdown ? "/// " : "/** ")
                .append(StringUtil.convertLineSeparators(description).replace("\n", continuation));
        if (original != null) {
            for (PsiDocTag tag : original.getTags()) {
                if (changeRequired && !required && tagName.equals(tag.getName())) continue;
                text.append(continuation).append(tag.getText().stripTrailing());
            }
        }
        if (addTag) text.append(continuation).append('@').append(tagName);
        if (!markdown) text.append(text.indexOf("\n") < 0 ? " */" : "\n */");
        PsiDocComment replacement;
        try {
            replacement = factory.createDocCommentFromText(text.toString(), field);
        } catch (IncorrectOperationException invalid) {
            throw new DocViewException(DocViewBundle.message("param.write.unsafe.comment"));
        }
        return () -> {
            if (original == null) field.addBefore(replacement, field.getFirstChild());
            else original.replace(replacement);
        };
    }

    private static Runnable prepareSchemaWrite(Project project, PsiField field,
                                               PsiAnnotation schemaAnnotation, DocViewParamData data) {
        validateSchemaRequiredMode(schemaAnnotation);
        List<String> members = new ArrayList<>();
        boolean hasDescription = false;
        boolean hasRequiredMode = false;
        String description = data.getDesc();
        String descriptionMember = "description = \""
                + StringUtil.escapeStringCharacters(description == null ? "" : description) + "\"";
        String modeMember = "requiredMode = " + SwaggerConstant.SCHEMA + ".RequiredMode."
                + (Boolean.TRUE.equals(data.getRequired()) ? "REQUIRED" : "NOT_REQUIRED");

        for (PsiNameValuePair pair : schemaAnnotation.getParameterList().getAttributes()) {
            String name = pair.getName();
            if ("required".equals(name)) {
                continue;
            }
            if ("requiredMode".equals(name)) {
                members.add(modeMember);
                hasRequiredMode = true;
                continue;
            }
            if ("description".equals(name)) {
                if (description != null) {
                    members.add(descriptionMember);
                    hasDescription = true;
                }
                continue;
            }
            members.add(pair.getText());
        }

        if (!hasDescription && description != null) {
            members.add(descriptionMember);
        }
        if (!hasRequiredMode) {
            members.add(modeMember);
        }

        String annotationText = "@" + SwaggerConstant.SCHEMA
                + (members.isEmpty() ? "" : "(" + String.join(", ", members) + ")");
        PsiAnnotation replacement = JavaPsiFacade.getElementFactory(project)
                .createAnnotationFromText(annotationText, field);
        return () -> schemaAnnotation.replace(replacement);
    }

    private static void validateSchemaRequiredMode(PsiAnnotation schemaAnnotation) {
        if (PsiTreeUtil.hasErrorElements(schemaAnnotation)) {
            throw new DocViewException(DocViewBundle.message("param.write.invalid.annotation"));
        }
        PsiClass schemaClass = schemaAnnotation.resolveAnnotationType();
        if (schemaClass == null || schemaClass.findMethodsByName("requiredMode", false).length == 0) {
            throw new DocViewException(DocViewBundle.message("schema.required.mode.unsupported"));
        }
    }

    @Nullable
    private static String evaluateStringConstant(Project project, @Nullable PsiAnnotationMemberValue value) {
        if (value == null) {
            return null;
        }
        Object evaluatedValue = JavaPsiFacade.getInstance(project)
                .getConstantEvaluationHelper().computeConstantExpression(value);
        return evaluatedValue instanceof String stringValue ? stringValue : null;
    }

}
