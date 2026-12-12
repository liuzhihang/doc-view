package com.liuzhihang.doc.view.contract;

import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiJavaFile;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.intellij.testFramework.LightProjectDescriptor;
import com.liuzhihang.doc.view.service.impl.SpringDocViewServiceImpl;
import com.liuzhihang.doc.view.utils.SpringPsiUtils;

public final class SpringRouteSelectionTest extends LightJavaCodeInsightFixtureTestCase {
    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_21;
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        myFixture.addClass("""
                package org.springframework.web.bind.annotation;
                public @interface GetMapping {
                    String[] value() default {};
                    String[] path() default {};
                }
                """);
        myFixture.addClass("""
                package org.springframework.web.bind.annotation;
                public @interface RequestMapping {
                    String[] value() default {};
                    String[] path() default {};
                    RequestMethod[] method() default {};
                }
                """);
        myFixture.addClass("package org.springframework.web.bind.annotation; public enum RequestMethod { GET, POST, PUT, DELETE, PATCH }");
        myFixture.addClass("""
                package org.springframework.cloud.openfeign;
                public @interface FeignClient {
                    String value() default "";
                    String name() default "";
                    String path() default "";
                }
                """);
    }

    public void testSelectsFirstClassAndMethodArrayValues() {
        PsiClass controller = controller("@RequestMapping({\"/aa/aa\", \"/bb/bb\"})",
                "@GetMapping({\"/first\", \"/second\"})");
        assertEquals("/aa/aa/first", new SpringDocViewServiceImpl()
                .buildClassMethodDoc(controller, controller.findMethodsByName("find", false)[0]).getPath());
    }

    public void testPathAliasAndConstantExpressions() {
        PsiClass controller = controller("@RequestMapping(path={\"api/\", \"backup\"})",
                "@GetMapping(path={Routes.PREFIX + \"users/\", \"ignored\"})");
        assertEquals("/api/v1/users/", SpringPsiUtils.path(controller, controller.getMethods()[0]));
    }

    public void testScalarValueAndEmptyPath() {
        PsiClass controller = controller("@RequestMapping(\"/api/\")", "@GetMapping(value={})");
        assertEquals("/api/", SpringPsiUtils.path(controller, controller.getMethods()[0]));
    }

    public void testRootRouteIsNotAnEmptyPath() {
        PsiClass controller = controller("", "@GetMapping(\"/\")");
        assertEquals("/", SpringPsiUtils.path(controller, controller.getMethods()[0]));
    }

    public void testEmptyValueArrayFallsBackToPathAlias() {
        PsiClass controller = controller("@RequestMapping(value={}, path=\"/api\")", "@GetMapping(path=\"/users\")");
        assertEquals("/api/users", SpringPsiUtils.path(controller, controller.getMethods()[0]));
    }

    public void testUnresolvedPathDoesNotBecomeSourceExpression() {
        PsiClass controller = controller("@RequestMapping(Unknown.PATH)", "@GetMapping(\"/users\")");
        assertEquals("/users", SpringPsiUtils.path(controller, controller.getMethods()[0]));
    }

    public void testRequestMappingReadsEnumMethod() {
        PsiClass controller = ((PsiJavaFile) myFixture.configureByText("PostController.java", """
                import org.springframework.web.bind.annotation.RequestMapping;
                import org.springframework.web.bind.annotation.RequestMethod;

                @RequestMapping(value = "/api", method = RequestMethod.POST)
                class PostController {
                    @RequestMapping(value = "/save", method = RequestMethod.POST)
                    public void save() {}
                }
                """)).getClasses()[0];

        var doc = new SpringDocViewServiceImpl().buildClassMethodDoc(controller, controller.getMethods()[0]);
        assertEquals("POST", doc.getMethod());
        assertEquals("/api/save", doc.getPath());
    }

    public void testFeignPathIsPrependedToRequestMappingClassPath() {
        PsiClass client = ((PsiJavaFile) myFixture.configureByText("CatalogClient.java", """
                import org.springframework.cloud.openfeign.FeignClient;
                import org.springframework.web.bind.annotation.GetMapping;
                import org.springframework.web.bind.annotation.RequestMapping;

                @FeignClient(name = "catalog", path = "/gateway/")
                @RequestMapping("/v1/")
                interface CatalogClient {
                    @GetMapping("/users")
                    String list();
                }
                """)).getClasses()[0];

        var doc = new SpringDocViewServiceImpl().buildClassMethodDoc(client, client.getMethods()[0]);
        assertEquals("/gateway/v1/users", doc.getPath());
    }

    private PsiClass controller(String classMapping, String methodMapping) {
        return ((PsiJavaFile) myFixture.configureByText("RouteController.java", """
                import org.springframework.web.bind.annotation.*;
                %s
                class RouteController {
                    %s public void find() {}
                }
                class Routes { static final String PREFIX = "v1/"; }
                """.formatted(classMapping, methodMapping))).getClasses()[0];
    }
}
