package com.liuzhihang.doc.view.contract;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.intellij.openapi.application.ReadAction;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiClass;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.testFramework.LightProjectDescriptor;
import com.intellij.psi.PsiMethod;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.dto.Body;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.service.DtoSchemaCacheService;
import com.liuzhihang.doc.view.service.impl.SpringDocViewServiceImpl;
import com.liuzhihang.doc.view.service.impl.YApiServiceImpl;
import com.liuzhihang.doc.view.testsupport.AnnotationStubs;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class YApiSchemaCacheContractTest extends LightJavaCodeInsightFixtureTestCase {

    @Override
    protected LightProjectDescriptor getProjectDescriptor() {
        return JAVA_21;
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        AnnotationStubs.installSpringWeb(myFixture);
        myFixture.addClass("""
                package org.springframework.web.bind.annotation;

                public @interface PostMapping {
                    String[] value() default {};
                }
                """);
        myFixture.addClass("""
                package org.springframework.web.bind.annotation;

                public @interface RequestBody {
                }
                """);
    }

    public void testYApiSerializerDoesNotLinkPsi() throws Exception {
        try (InputStream stream = YApiServiceImpl.class.getResourceAsStream("YApiServiceImpl.class")) {
            assertNotNull(stream);
            String bytecode = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
            assertFalse("YApi upload must consume PSI-free DTO values", bytecode.contains("com/intellij/psi/"));
        }
    }

    public void testNestedRequestSchemaIsEquivalentOnCacheHitWithoutPsi() throws Exception {
        assertNotNull("The fixture JDK must resolve List", ReadAction.compute(() ->
                JavaPsiFacade.getInstance(getProject()).findClass("java.util.List", GlobalSearchScope.allScope(getProject()))));
        assertNotNull("The fixture JDK must resolve Collection", ReadAction.compute(() ->
                JavaPsiFacade.getInstance(getProject()).findClass("java.util.Collection", GlobalSearchScope.allScope(getProject()))));
        myFixture.addClass("""
                package contract.yapi;

                public class YApiNestedPayload {
                    private String label;
                }
                """);
        myFixture.addClass("""
                package contract.yapi;

                public class YApiPayload {
                    private String name;
                    private YApiNestedPayload nested;
                    private java.util.List<YApiNestedPayload> entries;
                }
                """);
        PsiClass controller = myFixture.addClass("""
                package contract.yapi;

                @org.springframework.web.bind.annotation.RestController
                public class YApiController {
                    @org.springframework.web.bind.annotation.PostMapping("/payload")
                    public YApiPayload save(
                            @org.springframework.web.bind.annotation.RequestBody YApiPayload request) {
                        return request;
                    }
                }
                """);
        PsiMethod method = controller.findMethodsByName("save", false)[0];
        DtoSchemaCacheService cache = DtoSchemaCacheService.getInstance(getProject());
        cache.clear();
        SpringDocViewServiceImpl service = new SpringDocViewServiceImpl();

        DocView cold = ReadAction.compute(() -> service.buildClassMethodDoc(controller, method));
        assertTrue("Cold generation must retain PSI for the source fields",
                containsPsiElement(cold.getReqBody()));
        String coldSchema = buildJsonSchema(cold.getReqBody().getChildList());

        DocView warm = ReadAction.compute(() -> service.buildClassMethodDoc(controller, method));
        assertNotNull("The request DTO must be served from the schema cache", warm.getReqBody());
        assertFalse("Cached request metadata must not retain PSI", containsPsiElement(warm.getReqBody()));
        String warmSchema = buildJsonSchema(warm.getReqBody().getChildList());

        assertEquals("Cold and warm YApi payloads must remain equivalent", coldSchema, warmSchema);
        JsonObject properties = JsonParser.parseString(warmSchema).getAsJsonObject()
                .getAsJsonObject("properties");
        assertEquals("object", properties.getAsJsonObject("nested").get("type").getAsString());
        assertEquals("array", properties.getAsJsonObject("entries").get("type").getAsString());
        assertTrue("Nested object properties must survive the cache", containsProperty(properties, "label"));
        assertTrue("Scalar fields must remain in the schema", properties.has("name"));
    }

    private static String buildJsonSchema(List<Body> bodyList) throws Exception {
        YApiServiceImpl service = new YApiServiceImpl();
        Method method = YApiServiceImpl.class.getDeclaredMethod("buildJsonSchema", List.class);
        method.setAccessible(true);
        return (String) method.invoke(service, bodyList);
    }

    private static boolean containsPsiElement(Body body) {
        if (body.getPsiElement() != null) {
            return true;
        }
        for (Body child : body.getChildList()) {
            if (containsPsiElement(child)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProperty(JsonObject properties, String name) {
        if (properties.has(name)) {
            return true;
        }
        for (String key : properties.keySet()) {
            JsonObject property = properties.getAsJsonObject(key);
            if (property.has("properties") && containsProperty(property.getAsJsonObject("properties"), name)) {
                return true;
            }
            if (property.has("items")) {
                JsonObject items = property.getAsJsonObject("items");
                if (items.has("properties") && containsProperty(items.getAsJsonObject("properties"), name)) {
                    return true;
                }
            }
        }
        return false;
    }
}
