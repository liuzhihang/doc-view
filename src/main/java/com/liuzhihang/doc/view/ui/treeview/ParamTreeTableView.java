package com.liuzhihang.doc.view.ui.treeview;

import com.intellij.icons.AllIcons;
import com.intellij.ide.util.treeView.NodeRenderer;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.util.NlsContexts;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiField;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.SimpleTextAttributes;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.dualView.TreeTableView;
import com.intellij.ui.treeStructure.treetable.ListTreeTableModelOnColumns;
import com.intellij.ui.treeStructure.treetable.TreeColumnInfo;
import com.intellij.util.ui.ColumnInfo;
import com.intellij.util.ui.JBUI;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.dto.DocViewParamData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellEditor;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EventObject;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * @author liuzhihang
 * @date 2021/10/20 19:51
 */
public class ParamTreeTableView extends TreeTableView {

    // {"参数名", "类型", "必选", "描述"}
    public static final ColumnInfo[] COLUMN_INFOS = new ColumnInfo[]{
            new TreeColumnInfo(DocViewBundle.message("param.column.name")) {

                @NlsContexts.Tooltip
                @Nullable
                @Override
                public String getTooltipText() {
                    return DocViewBundle.message("param.column.readonly");
                }
            },
            new ColumnInfo(DocViewBundle.message("param.column.type")) {
                @Nullable
                @Override
                public Object valueOf(Object o) {
                    if (o instanceof DefaultMutableTreeNode node) {
                        if (node.getUserObject() instanceof DocViewParamData paramData) {
                            return paramData.getType();
                        }

                    }
                    return o;
                }

                @NlsContexts.Tooltip
                @Nullable
                @Override
                public String getTooltipText() {
                    return DocViewBundle.message("param.column.readonly");
                }
            },
            new ColumnInfo(DocViewBundle.message("param.column.required")) {
                @Nullable
                @Override
                public Object valueOf(Object o) {
                    if (o instanceof DefaultMutableTreeNode) {
                        DefaultMutableTreeNode node = (DefaultMutableTreeNode) o;
                        if (node.getUserObject() instanceof DocViewParamData) {
                            DocViewParamData paramData = (DocViewParamData) node.getUserObject();
                            return paramData.getRequired();
                        }

                    }
                    return o;
                }

                @Override
                public int getWidth(JTable table) {
                    return 80;
                }
            },
            new ColumnInfo(DocViewBundle.message("param.column.description")) {
                @Nullable
                @Override
                public Object valueOf(Object o) {
                    if (o instanceof DefaultMutableTreeNode node) {
                        if (node.getUserObject() instanceof DocViewParamData paramData) {
                            return paramData.getDesc();
                        }

                    }
                    return o;
                }
            }
    };

    public static final String DRAFT_CHANGED = "docView.draftChanged";

    // A declaration can occur under multiple paths, each with its own type, prefix and children.
    private record FieldDraft(DefaultMutableTreeNode first, Boolean required, String description,
                              List<DocViewParamData> occurrences) {}

    private final Map<PsiElement, FieldDraft> fields = new IdentityHashMap<>();
    private final Map<PsiElement, DocViewParamData> modified = new LinkedHashMap<>();
    private final DescriptionCellEditor descriptionCellEditor = new DescriptionCellEditor();
    private long revision;

    public ParamTreeTableView(ListTreeTableModelOnColumns treeTableModel) {
        super(treeTableModel);
        var nodes = ((DefaultMutableTreeNode) treeTableModel.getRoot()).preorderEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof DocViewParamData data && data.getPsiElement() instanceof PsiField field) {
                fields.computeIfAbsent(field, key -> new FieldDraft(node, data.getRequired(), data.getDesc(),
                        new ArrayList<>())).occurrences().add(data);
            }
        }
        // ColoredTreeCellRenderer retains the last tree it renders; keep one instance per table.
        super.setTreeCellRenderer(createNodeRenderer());
        setFillsViewportHeight(true);
        getTableHeader().setReorderingAllowed(false);
        var descriptionRenderer = new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                String text = Objects.toString(value, "");
                if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                    text = text.replace("\r\n", "\n").replace('\r', '\n').replace("\n", " ↵ ").stripTrailing();
                }
                setText(text);
            }
        };
        descriptionRenderer.putClientProperty("html.disable", true);
        getColumnModel().getColumn(3).setCellRenderer(descriptionRenderer);
        getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                setText(requiredLabel(value));
            }
        });
    }

    private static String requiredLabel(Object value) {
        return value == null ? "" : DocViewBundle.message(Boolean.TRUE.equals(value)
                ? "param.required.yes" : "param.required.no");
    }

    private NodeRenderer createNodeRenderer() {
        return new NodeRenderer() {
            @Override
            public void customizeCellRenderer(@NotNull JTree tree, Object value, boolean selected,
                                              boolean expanded, boolean leaf, int row, boolean hasFocus) {
                if (value instanceof DefaultMutableTreeNode node
                        && node.getUserObject() instanceof DocViewParamData paramData) {
                    boolean editable = fields.containsKey(paramData.getPsiElement());
                    boolean changed = modified.containsKey(paramData.getPsiElement());
                    setIcon(!editable ? AllIcons.Ide.Readonly : changed ? AllIcons.General.Modified : null);
                    String name = Objects.toString(paramData.getName(), "");
                    append(name, changed ? SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES
                            : editable || selected ? SimpleTextAttributes.REGULAR_ATTRIBUTES : SimpleTextAttributes.GRAYED_ATTRIBUTES);
                    String status = !editable ? DocViewBundle.message("param.field.readonly")
                            : changed ? DocViewBundle.message("param.field.modified") : null;
                    setToolTipText(status);
                    getAccessibleContext().setAccessibleName(status == null ? name : name + ", " + status);
                }
            }
        };
    }

    @Override
    public TableCellEditor getCellEditor(int row, int column) {

        if (column == 2) {
            var choices = new JComboBox<>(new Boolean[]{true, false});
            choices.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                               boolean selected, boolean focus) {
                    return super.getListCellRendererComponent(list, requiredLabel(value), index, selected, focus);
                }
            });
            return new DefaultCellEditor(choices);
        }
        if (column == 3) {
            return descriptionCellEditor;
        }
        return super.getCellEditor(row, column);
    }

    public boolean isEditingDescription() {
        return isEditing() && getCellEditor() == descriptionCellEditor;
    }

    @Override
    public boolean editCellAt(int row, int column, EventObject event) {
        boolean started = super.editCellAt(row, column, event);
        if (started) layoutDescriptionEditor();
        return started;
    }

    @Override
    public void doLayout() {
        super.doLayout();
        layoutDescriptionEditor();
    }

    // The tree and table share fixed row geometry. Grow only the editor, upwards near the bottom.
    private void layoutDescriptionEditor() {
        if (!isEditingDescription() || getEditingRow() < 0) return;
        var cell = getCellRect(getEditingRow(), getEditingColumn(), false);
        var visible = getVisibleRect();
        if (!visible.intersects(cell)) {
            getEditorComponent().setBounds(cell);
            return;
        }
        int lines = Math.min(4, descriptionCellEditor.textArea.getLineCount());
        int height = Math.max(cell.height, Math.min(visible.height, cell.height * lines));
        int y = Math.max(visible.y, Math.min(cell.y, visible.y + visible.height - height));
        getEditorComponent().setBounds(cell.x, y, cell.width, height);
    }

    private final class DescriptionCellEditor extends AbstractCellEditor implements TableCellEditor {
        private static final String INSERT_LINE_BREAK = "docView.description.insertLineBreak";
        private static final String COMMIT_EDITING = "docView.description.commitEditing";
        private static final String CANCEL_EDITING = "docView.description.cancelEditing";
        private static final String NO_LOCAL_ACTION = "none";

        private final JBTextArea textArea = new JBTextArea();
        private final JBScrollPane scrollPane = new JBScrollPane(textArea,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);

        private DescriptionCellEditor() {
            textArea.setLineWrap(true);
            textArea.setWrapStyleWord(true);
            textArea.getDocument().addDocumentListener(new DocumentAdapter() {
                @Override
                protected void textChanged(@NotNull DocumentEvent event) {
                    if (event.getChange(event.getDocument().getDefaultRootElement()) != null) {
                        layoutDescriptionEditor();
                    }
                }
            });
            textArea.setBorder(JBUI.Borders.empty(1, 3));
            scrollPane.setBorder(JBUI.Borders.customLine(JBUI.CurrentTheme.Focus.focusColor()));

            InputMap inputMap = textArea.getInputMap(JComponent.WHEN_FOCUSED);
            ActionMap actionMap = textArea.getActionMap();
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), INSERT_LINE_BREAK);
            int primaryModifier = SystemInfo.isMac ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, primaryModifier), COMMIT_EDITING);
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), CANCEL_EDITING);
            // Leave Tab navigation to JTable's ancestor binding; Ctrl+Tab remains the popup's focus-transfer key.
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), NO_LOCAL_ACTION);
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK), NO_LOCAL_ACTION);

            actionMap.put(INSERT_LINE_BREAK, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    textArea.replaceSelection("\n");
                }
            });
            actionMap.put(COMMIT_EDITING, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    stopCellEditing();
                }
            });
            actionMap.put(CANCEL_EDITING, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    cancelCellEditing();
                }
            });
        }

        @Override
        public Component getTableCellEditorComponent(JTable table, Object value, boolean selected, int row, int column) {
            textArea.setFont(table.getFont());
            textArea.setForeground(selected ? table.getSelectionForeground() : table.getForeground());
            textArea.setBackground(selected ? table.getSelectionBackground() : table.getBackground());
            textArea.setText(value == null ? "" : value.toString());
            textArea.setCaretPosition(textArea.getDocument().getLength());
            return scrollPane;
        }

        @Override
        public Object getCellEditorValue() {
            return textArea.getText();
        }
    }

    private DocViewParamData rowData(int row) {
        var model = (ListTreeTableModelOnColumns) getTableModel();
        return (DocViewParamData) ((DefaultMutableTreeNode) model.getRowValue(row)).getUserObject();
    }

    @Override
    public Object getValueAt(int row, int column) {
        var data = rowData(row);
        return switch (column) {
            case 0 -> data.getName();
            case 1 -> data.getType();
            case 2 -> data.getRequired();
            case 3 -> data.getDesc();
            default -> "";
        };
    }

    @Override
    public boolean isCellEditable(int row, int column) {
        return (column == 2 || column == 3) && row >= 0 && row < getRowCount()
                && fields.containsKey(rowData(row).getPsiElement());
    }

    @Override
    public void setValueAt(Object value, int row, int column) {
        if (!isCellEditable(row, column)) return;
        var data = rowData(row);
        change(data, column == 2 ? Boolean.valueOf(String.valueOf(value)) : data.getRequired(),
                column == 3 ? Objects.toString(value, "") : data.getDesc());
        super.setValueAt(value, row, column);
    }

    private void change(DocViewParamData data, Boolean required, String description) {
        if (Objects.equals(data.getRequired(), required) && Objects.equals(data.getDesc(), description)) return;
        PsiElement field = data.getPsiElement();
        FieldDraft draft = fields.get(field);
        for (var item : draft.occurrences()) {
            item.setRequired(required);
            item.setDesc(description);
        }
        if (Objects.equals(required, draft.required()) && Objects.equals(description, draft.description())) {
            modified.remove(field);
        } else {
            modified.put(field, data);
        }
        revision++;
        firePropertyChange(DRAFT_CHANGED, revision - 1, revision);
        repaint();
    }

    public Map<PsiElement, DocViewParamData> getModifiedMap() {
        return Collections.unmodifiableMap(modified);
    }

    public boolean matchesOriginal(PsiField field, boolean required, String description) {
        var original = fields.get(field);
        return original != null && Objects.equals(original.required(), required)
                && Objects.equals(original.description(), description);
    }

    public boolean canRestoreSelected() {
        int row = getSelectedRow();
        return row >= 0 && row < getRowCount() && modified.containsKey(rowData(row).getPsiElement());
    }

    public void restoreSelected() {
        if (!canRestoreSelected()) return;
        var data = rowData(getSelectedRow());
        var original = fields.get(data.getPsiElement());
        change(data, original.required(), original.description());
        requestFocusInWindow();
    }

    public void selectNextChange() {
        if (modified.isEmpty()) return;
        var targets = List.copyOf(modified.keySet());
        int current = canRestoreSelected() ? targets.indexOf(rowData(getSelectedRow()).getPsiElement()) : -1;
        PsiElement next = targets.get((current + 1) % targets.size());
        var path = new TreePath(fields.get(next).first().getPath());
        getTree().makeVisible(path);
        int row = getTree().getRowForPath(path);
        if (row < 0) return;
        setRowSelectionInterval(row, row);
        scrollRectToVisible(getCellRect(row, 0, true));
        requestFocusInWindow();
    }

    @Override
    public int getRowHeight() {
        return JBUI.scale(24);
    }


}
