package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.util.text.StringUtil;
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
record PreviewCatalogItem(String title, String detail, String searchText, String signature) {

    static String signature(PsiMethod method) {
        return method.getName() + "(" + Arrays.stream(method.getParameterList().getParameters())
                .map(parameter -> parameter.getType().getCanonicalText())
                .collect(Collectors.joining(", ")) + ")";
    }

    static List<PreviewCatalogItem> capture(List<DocView> documents) {
        record Mapping(String title, String route) {}
        var titles = new HashMap<String, Integer>();
        var routes = new HashMap<Mapping, Integer>();
        var mappings = new ArrayList<Mapping>(documents.size());
        for (DocView document : documents) {
            ProgressManager.checkCanceled();
            String title = Objects.toString(document.getName(), "");
            String route = document.getType() == FrameworkEnum.DUBBO ? ""
                    : (Objects.toString(document.getMethod(), "") + " " + Objects.toString(document.getPath(), "")).trim();
            var mapping = new Mapping(title, route);
            mappings.add(mapping);
            titles.merge(title, 1, Integer::sum);
            routes.merge(mapping, 1, Integer::sum);
        }
        var rows = new ArrayList<PreviewCatalogItem>(documents.size());
        for (int i = 0; i < mappings.size(); i++) {
            ProgressManager.checkCanceled();
            Mapping row = mappings.get(i);
            PsiMethod method = documents.get(i).getPsiMethod();
            String signature = method == null ? "#" + (i + 1) : signature(method);
            String detail = "";
            if (titles.get(row.title()) > 1) {
                detail = row.route().isEmpty() || routes.get(row) > 1 ? signature : row.route();
            }
            String searchText = row.title() + "  " + signature + (row.route().isEmpty() ? "" : "  " + row.route());
            rows.add(new PreviewCatalogItem(row.title(), detail, searchText, method == null ? null : signature));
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
            context.setText(fitDetail(row.detail, list.getWidth() - getInsets().left - getInsets().right));
            context.setVisible(!row.detail.isEmpty());
            setToolTipText("<html>" + StringUtil.escapeXmlEntities(row.searchText) + "</html>");
            getAccessibleContext().setAccessibleName(row.searchText);
            return this;
        }

        private String fitDetail(String detail, int width) {
            FontMetrics metrics = context.getFontMetrics(context.getFont());
            if (width <= 0 || metrics.stringWidth(detail) <= width) return detail;
            int path = detail.indexOf(" /") + 1;
            if (path > 0) {
                int suffix = detail.length();
                int available = width - metrics.stringWidth(detail.substring(0, path) + "…");
                int slash = detail.lastIndexOf('/', suffix - 2);
                while (slash > path) {
                    int segment = metrics.stringWidth(detail.substring(slash, suffix));
                    if (segment > available) break;
                    available -= segment;
                    suffix = slash;
                    slash = detail.lastIndexOf('/', suffix - 1);
                }
                if (suffix < detail.length()) {
                    int first = detail.indexOf('/', path + 1);
                    if (first < suffix && metrics.stringWidth(detail.substring(path, first + 1)) <= available) {
                        path = first + 1;
                    }
                    return detail.substring(0, path) + "…" + detail.substring(suffix);
                }
            }

            // Signatures and oversized single segments still need both ends.
            int left = 0;
            int right = detail.length();
            int budget = width - metrics.charWidth('…');
            while (left < right) {
                int code = detail.codePointAt(left);
                int advance = metrics.charWidth(code);
                if (advance > budget - width / 2) break;
                left += Character.charCount(code);
                budget -= advance;
            }
            while (left < right) {
                int code = detail.codePointBefore(right);
                int advance = metrics.charWidth(code);
                if (advance > budget) break;
                right -= Character.charCount(code);
                budget -= advance;
            }
            return detail.substring(0, left) + "…" + detail.substring(right);
        }
    }
}
