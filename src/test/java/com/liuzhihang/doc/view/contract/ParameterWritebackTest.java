package com.liuzhihang.doc.view.contract;

import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.command.undo.UndoManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiJavaFile;
import com.intellij.testFramework.DumbModeTestUtils;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.config.Settings;
import com.liuzhihang.doc.view.constant.SwaggerConstant;
import com.liuzhihang.doc.view.dto.DocViewParamData;
import com.liuzhihang.doc.view.exception.DocViewException;
import com.liuzhihang.doc.view.utils.DocViewUtils;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ParameterWritebackTest extends LightJavaCodeInsightFixtureTestCase {

    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_25;
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("""
                package io.swagger.annotations;
                public @interface ApiModelProperty {
                    String value() default "";
                    boolean required() default false;
                    String name() default "";
                    String example() default "";
                }
                """);
    }

    public void testEverySwaggerFieldIsWrittenIncludingExplicitClear() {
        PsiField[] fields = myFixture.addClass("""
                package fixture;
                import io.swagger.annotations.ApiModelProperty;
                public class TwoFields {
                    @ApiModelProperty(value = "old", example = "keep") String a;
                    @ApiModelProperty(value = "clear", required = true) String b;
                }
                """).getFields();
        var edits = new LinkedHashMap<PsiElement, DocViewParamData>();
        edits.put(fields[0], edit(fields[0], true, "new"));
        edits.put(fields[1], edit(fields[1], false, ""));
        DocViewUtils.writeComment(getProject(), edits);
        assertEquals("", DocViewUtils.fieldDesc(fields[1]));
        assertEquals("keep", attribute(fields[0], "example"));
        assertFalse(DocViewUtils.isRequired(fields[1]));
    }

    public void testSwaggerDescriptionOnlyKeepsOtherMembers() {
        PsiField field = myFixture.addClass("""
                package fixture;
                import io.swagger.annotations.ApiModelProperty;
                public class Example {
                    @ApiModelProperty(value = "old", example = "keep", name = "display") String a;
                }
                """).getFields()[0];
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, false, "new")));
        assertEquals("keep", attribute(field, "example"));
        assertEquals("display", attribute(field, "name"));
    }

    public void testMixedWritebackPreservesOtherMembersAndSupportsOneUndoRedo() {
        myFixture.addClass("""
                package io.swagger.v3.oas.annotations.media;
                public @interface Schema {
                    String description() default "";
                    RequiredMode requiredMode() default RequiredMode.AUTO;
                    enum RequiredMode { AUTO, REQUIRED, NOT_REQUIRED }
                }
                """);
        PsiJavaFile file = (PsiJavaFile) myFixture.configureByText("Fields.java", """
                import io.swagger.annotations.ApiModelProperty;
                import io.swagger.v3.oas.annotations.media.Schema;
                class Fields {
                    @ApiModelProperty(value = "first", name = "old-name", example = "keep") String a;
                    /** fallback */
                    @ApiModelProperty(value = "second", required = true) String b;
                    @ApiModelProperty("short") String c;
                    @Schema String d;
                    String e;
                }
                """);
        PsiField[] fields = file.getClasses()[0].getFields();
        String before = file.getText();
        String text = "quote \" path \\ next\nline\n";
        var edits = new LinkedHashMap<PsiElement, DocViewParamData>();
        edits.put(fields[0], edit(fields[0], true, text));
        edits.put(fields[1], edit(fields[1], false, ""));
        edits.put(fields[2], edit(fields[2], true, "third"));
        edits.put(fields[3], edit(fields[3], true, "fourth"));
        edits.put(fields[4], edit(fields[4], true, "fifth"));
        DocViewUtils.writeComment(getProject(), edits);

        assertEquals("old-name", attribute(fields[0], "name"));
        assertEquals("keep", attribute(fields[0], "example"));
        assertEquals(text, DocViewUtils.fieldDesc(fields[0]));
        assertTrue(DocViewUtils.isRequired(fields[0]));
        assertEquals("", DocViewUtils.fieldDesc(fields[1]));
        assertFalse(DocViewUtils.isRequired(fields[1]));
        assertEquals("third", DocViewUtils.fieldDesc(fields[2]));
        assertTrue(DocViewUtils.isRequired(fields[2]));
        assertEquals("fourth", DocViewUtils.fieldDesc(fields[3]));
        assertEquals("fifth", DocViewUtils.fieldDesc(fields[4]));
        String written = file.getText();
        var editor = FileEditorManager.getInstance(getProject()).getSelectedEditor(file.getVirtualFile());
        assertNotNull(editor);
        UndoManager undo = UndoManager.getInstance(getProject());
        undo.undo(editor);
        PsiDocumentManager.getInstance(getProject()).commitAllDocuments();
        assertEquals(before, file.getText());
        undo.redo(editor);
        PsiDocumentManager.getInstance(getProject()).commitAllDocuments();
        assertEquals(written, file.getText());
    }

    public void testRequiredOnlyPreservesSwaggerConstantAndShorthand() {
        myFixture.addClass("package java.lang; public final class String {}");
        PsiClass dto = myFixture.addClass("""
                package fixture;
                import io.swagger.annotations.ApiModelProperty;
                public class Constants {
                    static final String LABEL = "Line\\n\\"quoted\\"\\\\";
                    static final boolean YES = true;
                    @ApiModelProperty(value = LABEL + "!", required = YES) String a;
                    @ApiModelProperty(LABEL) String b;
                }
                """);
        PsiField a = dto.findFieldByName("a", false);
        PsiField b = dto.findFieldByName("b", false);
        String label = "Line\n\"quoted\"\\";
        assertEquals(label + "!", DocViewUtils.fieldDesc(a));
        assertTrue(DocViewUtils.isRequired(a));
        DocViewUtils.writeComment(getProject(), Map.of(a, edit(a, false, label + "!"), b, edit(b, true, label)));
        assertFalse(DocViewUtils.isRequired(a));
        assertTrue(DocViewUtils.isRequired(b));
        assertTrue(a.getText(), a.getText().contains("LABEL + \"!\""));
        assertTrue(b.getText(), b.getText().contains("LABEL"));
        assertEquals(label, DocViewUtils.fieldDesc(b));
    }

    public void testFieldJavadocRetainsWordsOperatorsAndInlineTagsAcrossEdits() {
        var field = myFixture.addClass("""
                package fixture;
                public class FieldWords {
                    /** Line item
                     * Unit price * {@code count}
                     * @since 2
                     */
                    String value;
                }
                """).getFields()[0];
        assertEquals("Line item\nUnit price * {@code count}", DocViewUtils.fieldDesc(field));
        String next = "Order  line\nGross * quantity\n\nAfter tax";
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, false, next)));
        assertEquals(next, DocViewUtils.fieldDesc(field));
        assertTrue(field.getText(), field.getText().contains("@since 2"));
    }

    public void testLeadingAsteriskInDescriptionIsNotADecorativeMargin() {
        var field = myFixture.addClass("""
                package fixture;
                public class Star {
                    /** *emphasis* */
                    String value;
                }
                """).getFields()[0];
        assertEquals("*emphasis*", DocViewUtils.fieldDesc(field));
        String next = "**Total**\n* Second line";
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, false, next)));
        assertEquals(next, DocViewUtils.fieldDesc(field));
    }

    public void testMarkdownFieldCommentRetainsItsLastWordAndItsStyleAfterWriteback() {
        var field = myFixture.addClass("""
                package fixture;
                public class MarkdownField {
                    /// Order **line**
                    /// Total price
                    String value;
                }
                """).getFields()[0];
        assertNotNull(field.getDocComment());
        assertTrue(field.getDocComment().isMarkdownComment());
        assertEquals("Order **line**\nTotal price", DocViewUtils.fieldDesc(field));
        String next = "Order *item*\nUnit cost";
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, true, next)));
        assertTrue(field.getText(), field.getDocComment().isMarkdownComment());
        assertEquals(next, DocViewUtils.fieldDesc(field));
        assertTrue(DocViewUtils.isRequired(field));
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, false, next)));
        assertFalse(DocViewUtils.isRequired(field));
        assertEquals(next, DocViewUtils.fieldDesc(field));
    }

    public void testMarkdownWritebackKeepsUnrelatedTagsAndOnlyChangesTheRequiredTag() {
        var field = myFixture.addClass("""
                package fixture;
                public class MarkdownTags {
                    /// Customer *account*
                    /// @since 2
                    String value;
                }
                """).getFields()[0];
        assertEquals("Customer *account*", DocViewUtils.fieldDesc(field));
        String next = "Account name";
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, false, next)));
        assertTrue(field.getText(), field.getDocComment().isMarkdownComment());
        assertEquals(next, DocViewUtils.fieldDesc(field));
        assertTrue(field.getText(), field.getText().contains("/// @since 2"));
        DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, true, next)));
        assertTrue(field.getText(), DocViewUtils.isRequired(field));
        assertTrue(field.getText(), field.getText().contains("/// @since 2"));
        assertEquals(next, DocViewUtils.fieldDesc(field));
    }

    public void testJavadocPreservesRequiredOtherTagsAndOriginalDescriptionWhenToggling() {
        PsiField[] fields = myFixture.addClass("""
                package fixture;
                public class Tags {
                    /** Original
                     * @DocView.Required keep
                     * @since 1.0
                     * @version v2
                     */
                    String a;
                    /** A {@code useful} value
                     * @since 2.0
                     */
                    String b;
                }
                """).getFields();
        PsiField a = fields[0], b = fields[1];
        assertTrue(DocViewUtils.isRequired(a));
        DocViewUtils.writeComment(getProject(), Map.of(a, edit(a, true, "changed"),
                b, edit(b, true, DocViewUtils.fieldDesc(b))));
        assertTrue(a.getText(), a.getText().contains("@DocView.Required keep"));
        assertTrue(a.getText().contains("@since 1.0"));
        assertTrue(a.getText().contains("@version v2"));
        assertEquals("changed", DocViewUtils.fieldDesc(a));
        assertTrue(b.getText(), b.getText().contains("A {@code useful} value"));
        assertTrue(DocViewUtils.isRequired(b));
        DocViewUtils.writeComment(getProject(), Map.of(b, edit(b, false, DocViewUtils.fieldDesc(b))));
        assertFalse(DocViewUtils.isRequired(b));
        assertTrue(b.getText(), b.getText().contains("@since 2.0"));
        assertTrue(b.getText(), b.getText().contains("A {@code useful} value"));
    }

    public void testValidationAnnotationAndWhitespaceValueRemainIntact() {
        myFixture.addClass("package javax.validation.constraints; public @interface NotNull {}");
        PsiField[] fields = myFixture.addClass("""
                package fixture;
                import javax.validation.constraints.NotNull;
                import io.swagger.annotations.ApiModelProperty;
                public class Values {
                    /** Existing */
                    @NotNull String a;
                    @ApiModelProperty(value = "  \\n ") String b;
                }
                """).getFields();
        assertTrue(DocViewUtils.isRequired(fields[0]));
        DocViewUtils.writeComment(getProject(), Map.of(fields[0], edit(fields[0], true, "changed"),
                fields[1], edit(fields[1], true, "  \n ")));
        assertNotNull(fields[0].getAnnotation("javax.validation.constraints.NotNull"));
        assertFalse(fields[0].getText().contains("DocView.Required"));
        assertEquals("  \n ", DocViewUtils.fieldDesc(fields[1]));
        assertTrue(DocViewUtils.isRequired(fields[1]));
    }

    public void testSharedDeclarationsAreReadOnlyAndRejectTheWholeBatch() {
        PsiField[] fields = myFixture.addClass("""
                package fixture;
                import io.swagger.annotations.ApiModelProperty;
                public class Shared {
                    String editable;
                    @ApiModelProperty("shared") String a = "one", /* keep */ b, c;
                    int x, y;
                    int[] separate = {1, 2};
                }
                """).getFields();
        assertTrue(DocViewUtils.isWritableField(fields[0]));
        assertTrue(DocViewUtils.isWritableField(fields[6]));
        for (int i = 1; i <= 5; i++) {
            assertFalse(fields[i].getName(), DocViewUtils.isWritableField(fields[i]));
            assertRejected(fields[0], fields[i], "draft");
        }
    }

    public void testValidationAndEnabledTagBlockOptionalOnlyWhenTheyOverrideTheEdit() {
        myFixture.addClass("package javax.validation.constraints; public @interface NotNull {}");
        PsiField[] fields = myFixture.addClass("""
                package fixture;
                import javax.validation.constraints.NotNull;
                import io.swagger.annotations.ApiModelProperty;
                public class Constraints {
                    String other;
                    @NotNull String plain;
                    @NotNull @ApiModelProperty(required = true) String constrained;
                    /** @DocView.Required keep */
                    @ApiModelProperty(required = true) String tagged;
                }
                """).getFields();
        for (int i = 1; i < fields.length; i++) {
            var field = fields[i];
            assertTrue(DocViewUtils.isRequired(field));
            assertRequiredConflict(fields[0], field, false);
            DocViewUtils.writeComment(getProject(), Map.of(field, edit(field, true, "description only")));
            assertEquals("description only", DocViewUtils.fieldDesc(field));
            assertTrue(DocViewUtils.isRequired(field));
        }
        assertTrue(fields[3].getText().contains("@DocView.Required keep"));
    }

    public void testDisabledTagBlocksPlainRequiredButDoesNotControlSwagger() {
        var settings = Settings.getInstance(getProject());
        boolean previous = settings.getRequiredUseCommentTag();
        try {
            settings.setRequiredUseCommentTag(false);
            PsiField[] fields = myFixture.addClass("""
                    package fixture;
                    import io.swagger.annotations.ApiModelProperty;
                    public class Disabled {
                        String other;
                        String plain;
                        /** @DocView.Required keep */
                        @ApiModelProperty(required = true) String tagged;
                    }
                    """).getFields();
            assertRequiredConflict(fields[0], fields[1], true);
            DocViewUtils.writeComment(getProject(), Map.of(fields[1], edit(fields[1], false, "new"),
                    fields[2], edit(fields[2], false, "")));
            assertEquals("new", DocViewUtils.fieldDesc(fields[1]));
            assertFalse(DocViewUtils.isRequired(fields[2]));
            assertTrue(fields[2].getText().contains("@DocView.Required keep"));
        } finally {
            settings.setRequiredUseCommentTag(previous);
        }
    }

    private void assertRequiredConflict(PsiField first, PsiField target, boolean required) {
        var edits = new LinkedHashMap<PsiElement, DocViewParamData>();
        String before = first.getContainingFile().getText();
        edits.put(first, edit(first, false, "changed"));
        edits.put(target, edit(target, required, DocViewUtils.fieldDesc(target)));
        try {
            DocViewUtils.writeComment(getProject(), edits);
            fail("Conflicting Required edit should reject the batch");
        } catch (DocViewException expected) {
            assertEquals(DocViewBundle.message("param.write.required.conflict", target.getName()), expected.getMessage());
        }
        assertEquals(before, first.getContainingFile().getText());
    }

    public void testUnsafeDescriptionRejectsEntireBatch() {
        PsiField[] fields = myFixture.addClass("package fixture; public class Notes { String a; String b; }").getFields();
        for (String unsafe : new String[]{"end */ private int extra;", "end *\\u002f", "end \\u002a/",
                "text\n@since unexpected", "text\n * @DocView.Required"}) {
            assertRejected(fields[0], fields[1], unsafe);
        }
    }

    public void testStructureAndInvalidFieldRejectEntireBatch() {
        PsiClass dto = myFixture.addClass("package fixture; public class Targets { String a; String b; }");
        PsiField a = dto.getFields()[0], b = dto.getFields()[1];
        assertRejected(a, dto, "unavailable");
        WriteCommandAction.runWriteCommandAction(getProject(), b::delete);
        assertFalse(b.isValid());
        assertRejected(a, b, "unavailable");
    }

    public void testReadOnlyAndDetachedFieldsRejectEntireBatch() throws Exception {
        PsiField first = myFixture.addClass("package fixture; public class First { String a; }").getFields()[0];
        PsiField other = myFixture.addClass("package fixture; public class Other { String b; }").getFields()[0];
        assertRejected(first, other.copy(), "draft");
        var file = other.getContainingFile().getVirtualFile();
        WriteAction.run(() -> file.setWritable(false));
        try {
            assertRejected(first, other, "draft");
        } finally {
            WriteAction.run(() -> file.setWritable(true));
        }
    }

    public void testIndexingRejectsEntireBatch() {
        PsiField[] fields = myFixture.addClass("package fixture; public class Indexing { String a; String b; }").getFields();
        DumbModeTestUtils.runInDumbModeSynchronously(getProject(), () -> assertRejected(fields[0], fields[1], "draft"));
    }

    private void assertRejected(PsiField first, PsiElement target, String draft) {
        String before = first.getContainingFile().getText();
        var edits = new LinkedHashMap<PsiElement, DocViewParamData>();
        edits.put(first, edit(first, true, "changed"));
        edits.put(target, edit(target, false, draft));
        try {
            DocViewUtils.writeComment(getProject(), edits);
            fail("The entire batch must be rejected");
        } catch (DocViewException expected) {
            assertFalse(expected.getMessage().isBlank());
            assertFalse(expected.getMessage().contains("private int extra"));
        }
        assertEquals(before, first.getContainingFile().getText());
    }

    private static DocViewParamData edit(PsiElement target, boolean required, String description) {
        DocViewParamData data = new DocViewParamData();
        data.setPsiElement(target);
        data.setRequired(required);
        data.setDesc(description);
        return data;
    }

    private Object attribute(PsiField field, String name) {
        var annotation = field.getAnnotation(SwaggerConstant.API_MODEL_PROPERTY);
        assertNotNull(annotation);
        return JavaPsiFacade.getInstance(getProject()).getConstantEvaluationHelper()
                .computeConstantExpression(annotation.findAttributeValue(name));
    }
}
