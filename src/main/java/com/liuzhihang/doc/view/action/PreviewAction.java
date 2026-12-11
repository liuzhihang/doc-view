package com.liuzhihang.doc.view.action;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.liuzhihang.doc.view.ui.PreviewForm;
import org.jetbrains.annotations.NotNull;

/**
 * 单个类或者方法中操作
 *
 * @author liuzhihang
 * @date 2020/2/26 21:57
 */
public class PreviewAction extends AbstractAction {

    /**
     * @see AnAction#actionPerformed(AnActionEvent)
     */
    @Override
    public void actionPerformed(AnActionEvent e) {
        ActionContext context = actionContext(e);
        if (context == null) {
            return;
        }

        // 预览文档
        PreviewForm.getInstance(context.targetClass(), context.targetMethod()).popup();
    }

    /**
     * @see AnAction#update(AnActionEvent)
     */
    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

}
