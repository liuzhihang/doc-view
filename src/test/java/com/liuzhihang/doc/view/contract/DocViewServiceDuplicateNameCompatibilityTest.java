package com.liuzhihang.doc.view.contract;

import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.service.DocViewService;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public final class DocViewServiceDuplicateNameCompatibilityTest extends LightJavaCodeInsightFixtureTestCase {

    public void testWholeClassBuildPreservesAllBusinessNames() {
        List<DocView> result = buildWholeClassDocs(fixtureClass());
        assertEquals(List.of("查询用户", "健康检查", "查询用户", "更新用户", "查询用户"),
                result.stream().map(DocView::getName).toList());
    }

    public void testSingleMethodBuildLeavesNameUnchanged() {
        PsiClass fixtureClass = fixtureClass();
        PsiMethod targetMethod = fixtureClass.findMethodsByName("queryUser", false)[0];
        DocView methodDoc = new DocView("查询用户");
        DocViewService service = minimalService(List.of(new DocView("错误路径")), methodDoc);

        List<DocView> result = service.buildDoc(fixtureClass, targetMethod);

        assertEquals(1, result.size());
        assertEquals("查询用户", result.get(0).getName());
    }

    private List<DocView> buildWholeClassDocs(PsiClass fixtureClass) {
        List<DocView> classDocs = List.of(
                new DocView("查询用户"),
                new DocView("健康检查"),
                new DocView("查询用户"),
                new DocView("更新用户"),
                new DocView("查询用户")
        );
        DocViewService service = minimalService(classDocs, new DocView("未使用"));

        return service.buildDoc(fixtureClass, null);
    }

    private DocViewService minimalService(List<DocView> classDocs, DocView methodDoc) {
        return new DocViewService() {
            @Override
            public boolean checkMethod(@NotNull PsiMethod targetMethod) {
                return targetMethod.isValid();
            }

            @Override
            public List<DocView> buildClassDoc(@NotNull PsiClass psiClass) {
                return classDocs;
            }

            @Override
            public @NotNull DocView buildClassMethodDoc(PsiClass psiClass, @NotNull PsiMethod psiMethod) {
                return methodDoc;
            }
        };
    }

    private PsiClass fixtureClass() {
        return myFixture.addClass("""
                package contract.fixture;

                public class DuplicateNameFixture {
                    public void queryUser() {
                    }
                }
                """);
    }
}
