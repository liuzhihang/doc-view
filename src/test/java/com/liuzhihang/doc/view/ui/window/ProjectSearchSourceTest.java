package com.liuzhihang.doc.view.ui.window;

import com.intellij.psi.PsiJavaFile;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.service.document.ProjectDocumentData.IdentityData;

import java.nio.file.Files;
import java.util.List;

public final class ProjectSearchSourceTest extends LightJavaCodeInsightFixtureTestCase {

    public void testFindsOnlyTheCurrentDeclaredOverloadAndModule() {
        var owner = myFixture.addClass("""
                package demo;
                public class Users {
                    public static class Internal {
                        // The snapshot line may now be occupied by a different method.
                        public void find(int id) {}
                        public void find(long id) {}
                    }
                }
                """);
        var file = (PsiJavaFile) owner.getContainingFile();
        var nested = owner.getInnerClasses()[0];
        String module = getModule().getName();
        assertSame(nested.getMethods()[1], ProjectSearchSource.match(file, identity(module, "long")));
        assertNull(ProjectSearchSource.match(file, identity("wrong-module", "long")));
        assertNull(ProjectSearchSource.match(file, identity(module, "boolean")));
        var other = myFixture.addClass("package other; public class Users { public void find(long id) {} }");
        assertNull(ProjectSearchSource.match((PsiJavaFile) other.getContainingFile(), identity(module, "long")));
    }

    public void testDuplicateSignatureCannotPickAnArbitraryDeclaration() {
        var owner = myFixture.addClass("""
                package demo;
                public class Users {
                    public static class Internal {
                        public void find(long id) {}
                        public void find(long second) {}
                    }
                }
                """);
        assertNull(ProjectSearchSource.match((PsiJavaFile) owner.getContainingFile(),
                identity(getModule().getName(), "long")));
    }

    public void testSourcePathMustBeCanonicalAndProjectRelative() throws Exception {
        var dir = Files.createTempDirectory("doc-view-source").toRealPath();
        var file = Files.createFile(dir.resolve("Users.java"));
        try {
            assertEquals(file, ProjectSearchSource.sourcePath(dir, "Users.java"));
            assertNull(ProjectSearchSource.sourcePath(dir, file.toString()));
            assertNull(ProjectSearchSource.sourcePath(dir, "../" + dir.getFileName() + "/Users.java"));
            assertNull(ProjectSearchSource.sourcePath(dir, "Missing.java"));
        } finally {
            Files.delete(file);
            Files.delete(dir);
        }
    }

    private static IdentityData identity(String module, String type) {
        return new IdentityData(module, "demo.Users.Internal", "find", List.of(type), "find(" + type + ")", "fixture");
    }
}
