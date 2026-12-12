package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.psi.PsiMethod;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.liuzhihang.doc.view.dto.DocView;
import com.liuzhihang.doc.view.enums.FrameworkEnum;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/** A plain-text snapshot. Rendering a row never touches the originating PSI. */
record PreviewCatalogItem(String title, String detail) {

    static List<PreviewCatalogItem> capture(List<DocView> documents) {
        var titles = new HashMap<String, Integer>();
        var routes = new HashMap<PreviewCatalogItem, Integer>();
        var rows = new ArrayList<PreviewCatalogItem>(documents.size());
        for (DocView document : documents) {
            ProgressManager.checkCanceled();
            String title = Objects.toString(document.getDisplayName(), "");
            String route = document.getType() == FrameworkEnum.DUBBO ? ""
                    : (Objects.toString(document.getMethod(), "") + " " + Objects.toString(document.getPath(), "")).trim();
            var row = new PreviewCatalogItem(title, route);
            rows.add(row);
            titles.merge(title, 1, Integer::sum);
            routes.merge(row, 1, Integer::sum);
        }
        for (int i = 0; i < rows.size(); i++) {
            ProgressManager.checkCanceled();
            PreviewCatalogItem row = rows.get(i);
            if (titles.get(row.title) == 1) {
                rows.set(i, new PreviewCatalogItem(row.title, ""));
            } else if (row.detail.isEmpty() || routes.get(row) > 1) {
                PsiMethod method = documents.get(i).getPsiMethod();
                String signature = method == null ? "#" + (i + 1) : method.getName() + "("
                        + Arrays.stream(method.getParameterList().getParameters())
                                .map(parameter -> parameter.getType().getCanonicalText())
                                .collect(Collectors.joining(", ")) + ")";
                rows.set(i, new PreviewCatalogItem(row.title, signature));
            }
        }
        return List.copyOf(rows);
    }

    @Override public String toString() {
        return detail.isEmpty() ? title : title + "  " + detail;
    }

    static final class Renderer extends JPanel implements ListCellRenderer<PreviewCatalogItem> {
        private final JLabel name = new JLabel();
        private final JLabel context = new JLabel();

        Renderer() {
            super(new BorderLayout());
            setBorder(JBUI.Borders.empty(3, 6));
            name.putClientProperty("html.disable", true);
            context.putClientProperty("html.disable", true);
            context.setFont(JBUI.Fonts.smallFont());
            add(name, BorderLayout.CENTER);
            add(context, BorderLayout.SOUTH);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends PreviewCatalogItem> list, PreviewCatalogItem row,
                                                      int index, boolean selected, boolean focused) {
            setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            name.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            name.setFont(list.getFont());
            name.setText(row.title);
            context.setForeground(selected ? list.getSelectionForeground() : UIUtil.getContextHelpForeground());
            context.setText(row.detail);
            context.setVisible(!row.detail.isEmpty());
            setToolTipText(row.detail.isEmpty() ? null : row.detail);
            getAccessibleContext().setAccessibleName(row.toString());
            return this;
        }
    }
}
