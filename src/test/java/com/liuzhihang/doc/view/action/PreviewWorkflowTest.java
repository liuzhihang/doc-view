package com.liuzhihang.doc.view.action;

import com.intellij.openapi.actionSystem.ActionPlaces;
import com.intellij.openapi.actionSystem.ActionUiKind;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.impl.SimpleDataContext;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;

public final class PreviewWorkflowTest extends LightJavaCodeInsightFixtureTestCase {
    public void testReadingLatestEditorContextDoesNotSaveEitherDocument() {
        var otherFile = myFixture.addFileToProject("Other.java", "class Other {}");
        var file = myFixture.configureByText("Example.java", "class Example { void current() {} }");
        var editor = myFixture.getEditor();
        var active = editor.getDocument();
        var other = PsiDocumentManager.getInstance(getProject()).getDocument(otherFile);
        assertNotNull(other);
        var files = FileDocumentManager.getInstance();
        WriteCommandAction.runWriteCommandAction(getProject(), () -> {
            active.setText("class Example { void updated() {} }");
            other.insertString(0, "// unsaved\n");
        });
        editor.getCaretModel().moveToOffset(active.getText().indexOf("updated"));
        assertTrue(files.isDocumentUnsaved(active));
        assertTrue(files.isDocumentUnsaved(other));
        var context = SimpleDataContext.builder().add(CommonDataKeys.PROJECT, getProject())
                .add(CommonDataKeys.EDITOR, editor).add(CommonDataKeys.PSI_FILE, file).build();
        var action = new PreviewAction();
        var result = action.actionContext(AnActionEvent.createEvent(action, context, null, ActionPlaces.UNKNOWN, ActionUiKind.NONE, null));
        assertNotNull(result);
        assertNotNull(result.targetMethod());
        assertEquals("updated", result.targetMethod().getName());
        assertTrue("The plugin must not save another editor", files.isDocumentUnsaved(other));
        assertTrue("The plugin must not save this source either", files.isDocumentUnsaved(active));
    }
}
