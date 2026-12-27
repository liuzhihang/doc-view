package com.liuzhihang.doc.view.ui.window;

import com.intellij.mock.MockProject;
import com.intellij.openapi.util.Disposer;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips;
import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips.Item;
import com.liuzhihang.doc.view.service.export.ProjectDocumentSkips.Reason;

import java.util.Collections;
import java.util.List;

import static com.liuzhihang.doc.view.DocViewBundle.message;

public final class ProjectDocumentSkipsDialogTest extends LightJavaCodeInsightFixtureTestCase {

    public void testSelectablePlainTextShowsReasonsAndOnlyKnownPositions() {
        var skipped = new ProjectDocumentSkips(3, List.of(
                new Item(Reason.PARAMETERS, "core", "example.Api", "find", "src/Api.java", 7),
                new Item(Reason.SOURCE, "app", "example.External", "load", null, null),
                new Item(Reason.IDENTITY, "app", null, "create", null, null)));
        var area = ProjectDocumentSkipsDialog.details(skipped);
        assertFalse(area.isEditable());
        assertTrue(area.isFocusable());
        assertTrue(area.getLineWrap());
        assertEquals(0, area.getCaretPosition());
        String text = area.getText();
        for (String value : List.of("core", "example.Api#find", "src/Api.java:7", "example.External#load",
                "create", message("project.skips.parameters"), message("project.skips.source"),
                message("project.skips.identity"))) {
            assertTrue(value, text.contains(value));
        }
        assertFalse(text.contains("null"));
    }

    public void testLargeReportStatesBothCounts() {
        var item = new Item(Reason.IDENTITY, "core", "example.Api", "find", null, null);
        var skipped = new ProjectDocumentSkips(119, Collections.nCopies(100, item));
        assertTrue(ProjectDocumentSkipsDialog.details(skipped).getText().contains(
                message("project.skips.limited", 100, 119)));
    }

    public void testDetailActionsDoNothingAfterProjectDisposal() {
        var owner = new MockProject(null, getTestRootDisposable());
        Disposer.dispose(owner);
        assertTrue(owner.isDisposed());
        var item = new Item(Reason.SOURCE, "app", "demo.Outside", "find", null, null);
        ProjectDocumentSkipsDialog.show(owner, new ProjectDocumentSkips(1, List.of(item)));
        ProjectDocumentConflicts.inspect(owner, List.of("docs/doc-view/index.md", "docs/doc-view/index.json"));
    }
}
