package com.liuzhihang.doc.view.provider;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.extensions.ExtensionPointName;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.impl.EditorTabTitleProvider;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.service.export.ProjectDocumentExporter;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIdentity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class ProjectDocumentTabTitleProviderTest extends LightJavaCodeInsightFixtureTestCase {
    private static final String API_ROOT = "docs/doc-view/apis/";
    private final List<Path> files = new ArrayList<>();
    private final List<Document> documents = new ArrayList<>();

    @Override
    protected void tearDown() throws Exception {
        try {
            documents.clear();
            for (Path file : files) Files.deleteIfExists(file);
        } finally {
            super.tearDown();
        }
    }

    public void testRegisteredProviderDistinguishesOverloadsAndSameNamesInOtherPackages() throws Exception {
        var byId = identity("billing.UsersController", "find", "long");
        var byName = identity("billing.UsersController", "find", "java.lang.String");
        var customer = identity("customer.UsersController", "find", "long");
        assertEquals("UsersController.find(long) · " + byId.sha256().substring(0, 6), title(page(byId)));
        assertEquals("UsersController.find(String) · " + byName.sha256().substring(0, 6), title(page(byName)));
        assertEquals("UsersController.find(long) · " + customer.sha256().substring(0, 6), title(page(customer)));
        assertEquals("The provider must leave the original file intact", marker(byId.canonicalForm()),
                Files.readString(files.getFirst()));
    }

    public void testShortFieldsLeaveSpaceForOtherNamesAndVarargs() throws Exception {
        var report = identity("api.ReportsController", "latest");
        var batch = identity("api.Users", "batch", "com.example.AccountId...");
        var generic = identity("api.Store", "add", "java.util.List<java.lang.String>");
        assertEquals("ReportsController.latest() · " + report.sha256().substring(0, 6), title(page(report)));
        assertEquals("Users.batch(AccountId...) · " + batch.sha256().substring(0, 6), title(page(batch)));
        assertEquals("Store.add(List<String>) · " + generic.sha256().substring(0, 6), title(page(generic)));
    }

    public void testUnsuitableIdentitiesDoNotContributeEditorLabels() throws Exception {
        assertNull(title(page(identity("api.Controller", "bad\nmethod"))));
        assertNull(title(page(identity("api.<html>Hidden", "find"))));
        var oversized = identity("api.Controller", "find", "example." + "A".repeat(7000));
        assertNull(ProjectDocumentExporter.pageIdentityForDisplay(marker(oversized.canonicalForm())));
        assertNull(title(page(oversized)));
        var malformed = identity("api.Controller", ".".repeat(5900));
        assertNull(title(cached(API_ROOT + "Controller-api-" + malformed.sha256() + ".md",
                marker(malformed.canonicalForm()))));
    }

    public void testLongAndNonAsciiNamesKeepTheirEndsAndShortIdentity() throws Exception {
        var id = identity("reports.周报Controller", "createDailyReportForSelectedAccountsAndCurrentPeriod");
        String title = title(page(id));
        assertTrue(title, title.startsWith("周报Controller.create") && title.contains("…"));
        assertTrue(title, title.endsWith("Period() · " + id.sha256().substring(0, 6)));
        assertTrue(title, title.codePointCount(0, title.length()) <= 48);
        var supplementary = identity("api." + "𠮷".repeat(45), "𠮷".repeat(42), "long", "java.lang.String");
        String clipped = title(page(supplementary));
        assertTrue(clipped, clipped.codePointCount(0, clipped.length()) <= 48);
        assertFalse(clipped.codePoints().anyMatch(c -> Character.getType(c) == Character.SURROGATE));
    }

    public void testOrdinaryIndexLookalikeAndMismatchedPagesRetainPlatformTitle() throws Exception {
        var id = identity("example.Orders", "list");
        String marker = marker(id.canonicalForm());
        assertNull(title(cached("docs/doc-view/index.md", marker)));
        assertNull(title(cached("docs/unrelated/" + id.pageFileName(), marker)));
        assertNull(title(cached(API_ROOT + "nested/" + id.pageFileName(), marker)));
        assertNull(title(cached(API_ROOT + "notes.md", marker)));
        assertNull(title(cached(API_ROOT + id.pageFileName(), "# Ordinary notes")));
        assertNull(title(cached(API_ROOT + identity("example.Orders", "find").pageFileName(), marker)));
    }

    public void testTitleLookupNeverLoadsAnUncachedDocumentAndUsesCurrentText() throws Exception {
        var id = identity("customer.Users", "list");
        VirtualFile file = file(API_ROOT + id.pageFileName(), marker(id.canonicalForm()));
        FileDocumentManager manager = FileDocumentManager.getInstance();
        assertNull(manager.getCachedDocument(file));
        assertNull(title(file));
        assertNull(manager.getCachedDocument(file));
        Document document = manager.getDocument(file);
        assertNotNull(document);
        assertNotNull(title(file));
        WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText("unmarked"));
        assertNull(title(file));
        WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText(marker(id.canonicalForm())));
        assertNotNull(title(file));
    }

    public void testMalformedAndOversizedHeadersFallBackWithoutThrowing() throws Exception {
        var id = identity("api.Report", "list");
        VirtualFile file = page(id);
        Document document = documents.getLast();
        for (String value : List.of("A", "not_an_identity", "A".repeat(9000),
                Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[]{0, 0, 0, 1, 127, -1, -1, -1}),
                id.canonicalForm().substring(0, 12), id.canonicalForm() + "AAAA")) {
            assertNull(ProjectDocumentExporter.pageIdentityForDisplay(marker(value)));
            WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText(marker(value)));
            assertNull(title(file));
        }
        WriteCommandAction.runWriteCommandAction(getProject(), () -> document.setText(marker(id.canonicalForm())));
    }

    private String title(VirtualFile file) {
        var extensions = ExtensionPointName.<EditorTabTitleProvider>create("com.intellij.editorTabTitleProvider");
        return extensions.findExtensionOrFail(ProjectDocumentTabTitleProvider.class).getEditorTabTitle(getProject(), file);
    }

    private static ProjectDocumentIdentity identity(String type, String method, String... parameters) {
        return ProjectDocumentIdentity.of("sample", "src/" + type.replace('.', '/') + ".java",
                type, method, List.of(parameters));
    }

    private static String marker(String encoded) {
        return "<!-- doc-view-page:v1 identity=" + encoded + " sha256=" + "0".repeat(64) + " -->\n# Example\n";
    }

    private VirtualFile page(ProjectDocumentIdentity id) throws Exception {
        return cached(API_ROOT + id.pageFileName(), marker(id.canonicalForm()));
    }

    private VirtualFile cached(String path, String text) throws Exception {
        VirtualFile file = file(path, text);
        Document document = FileDocumentManager.getInstance().getDocument(file);
        assertNotNull(document);
        documents.add(document);
        return file;
    }

    private VirtualFile file(String path, String text) throws Exception {
        Path file = Path.of(getProject().getBasePath()).resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardOpenOption.CREATE_NEW);
        files.add(file);
        VirtualFile result = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file);
        assertNotNull(result);
        return result;
    }
}
