package com.liuzhihang.doc.view.ui.window;

import com.intellij.diff.DiffContentFactory;
import com.intellij.diff.DiffManager;
import com.intellij.diff.DiffRequestPanel;
import com.intellij.diff.requests.MessageDiffRequest;
import com.intellij.diff.requests.SimpleDiffRequest;
import com.intellij.diff.util.DiffUserDataKeys;
import com.intellij.icons.AllIcons;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ModalityState;
import com.intellij.openapi.fileTypes.FileTypeManager;
import com.intellij.openapi.progress.EmptyProgressIndicator;
import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.SearchTextField;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBList;
import com.intellij.ui.components.JBRadioButton;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextField;
import com.intellij.ui.components.TextComponentEmptyText;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.intellij.util.ui.update.UiNotifyConnector;
import com.liuzhihang.doc.view.service.document.ProjectDocumentFormat;
import com.liuzhihang.doc.view.service.document.ProjectDocumentQueryException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentConflictException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentGenerationException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentIndexNotReadyException;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Change;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Difference;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.Kind;
import com.liuzhihang.doc.view.service.export.ProjectDocumentReview.View;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Predicate;

import static com.liuzhihang.doc.view.DocViewBundle.message;

/** Read-only review of one scan. Filtering is local and never changes the publication scope. */
public final class ProjectDocumentReviewDialog extends DialogWrapper {
    /** Only carried to the next check, never a reference to a prior snapshot or its approval. */
    public record State(@Nullable Kind filter, String query, @Nullable String apiId, View view) {}

    private final Project project;
    private final ProjectDocumentReview review;
    private final State previous;
    private final JBList<Change> rows = new JBList<>();
    private final SearchTextField searchField = new SearchTextField(false) {
        @Override
        protected boolean toClearTextOnEscape() {
            return false;
        }
    };
    private final JBTextField search = searchField.getTextEditor();
    private final JButton reset = new JButton(message("project.review.reset"));
    private final JLabel selected = plainLabel();
    private final JLabel context = plainLabel();
    private final JPanel comparisonBody = new JPanel(new BorderLayout(0, JBUI.scale(8)));
    private JComponent failureFocus;
    private final JComboBox<String> format = new JComboBox<>(new String[]{"Markdown", message("project.review.detail")}) {
        @Override
        public Dimension getPreferredSize() {
            // Islands reserves space for the arrow inside the displayed value, clipping the restored JSON label.
            var size = super.getPreferredSize();
            return new Dimension(size.width + size.height, size.height);
        }
    };
    private final Timer load = new Timer(100, event -> loadSelection());
    private final Action update;
    private DiffRequestPanel diff;
    private EmptyProgressIndicator pending;
    private Kind filter;
    private boolean adjusting;
    private boolean invalid;
    private State recheck;

    public ProjectDocumentReviewDialog(Project project, ProjectDocumentReview review, @Nullable State previous) {
        super(project);
        this.project = project;
        this.review = review;
        this.previous = previous;
        if (previous != null) {
            filter = previous.filter();
            search.setText(previous.query());
        }
        update = new AbstractAction(message(review.firstGeneration() ? "project.review.create" : "project.review.update")) {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (isEnabled() && !invalid && review.needsUpdate()) close(OK_EXIT_CODE);
            }
        };
        setTitle(message("project.review.title"));
        setCancelButtonText(message("project.review.close"));
        setResizable(true);
        load.setRepeats(false);
        init();
    }

    public @Nullable State recheckState() {
        return recheck;
    }

    @Override
    protected Action @NotNull [] createActions() {
        return review.needsUpdate() ? new Action[]{update, getCancelAction()} : new Action[]{getCancelAction()};
    }

    @Override
    protected Action @NotNull [] createLeftSideActions() {
        return new Action[]{new AbstractAction(message("project.review.again")) {
            @Override
            public void actionPerformed(ActionEvent event) {
                var selected = rows.getSelectedValue();
                recheck = new State(filter, search.getText(), selected == null ? null : selected.identity().sha256(),
                        View.values()[format.getSelectedIndex()]);
                doCancelAction();
            }
        }};
    }

    @Override
    protected void doOKAction() {
        // Neither Enter nor the platform's default OK shortcut can approve a project-wide write.
    }

    @Override
    public JComponent getPreferredFocusedComponent() {
        return review.changes().isEmpty() ? getButton(getCancelAction()) : search;
    }

    @Override
    protected JComponent createCenterPanel() {
        var pane = new JPanel(new BorderLayout(0, JBUI.scale(10)));
        var notes = new JPanel(new GridLayout(0, 1, 0, JBUI.scale(2)));
        if (review.firstGeneration()) notes.add(new JLabel(message("project.review.first")));
        if (review.hasUnsavedDocuments()) notes.add(new JLabel(message("project.review.unsaved")));
        if (review.skippedCount() > 0) {
            var skipped = new ActionLink(message("project.review.skipped", review.skippedCount()));
            skipped.setToolTipText(message("project.skips.view"));
            skipped.addActionListener(event -> ProjectDocumentSkipsDialog.show(project, review.skipped()));
            var line = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            line.add(skipped);
            notes.add(line);
        }
        if (review.changes().isEmpty()) {
            pane.add(new JLabel(summary(review)), BorderLayout.NORTH);
            String state = review.firstGeneration() ? "project.review.none"
                    : review.needsUpdate() ? "project.review.metadata" : "project.review.current";
            pane.add(new JLabel(message(state)), BorderLayout.CENTER);
        } else {
            pane.setPreferredSize(JBUI.size(1080, 575));
            pane.add(filters(), BorderLayout.NORTH);
            pane.add(comparison(), BorderLayout.CENTER);
            notes.add(new JLabel(message("project.review.scope")));
            if (review.count(Kind.REMOVED) > 0) notes.add(new JLabel(message("project.review.retained")));
            rebuild(previous);
            UiNotifyConnector.doWhenFirstShown(rows, () -> {
                if (!rows.isSelectionEmpty()) rows.ensureIndexIsVisible(rows.getSelectedIndex());
                schedule();
            }, getDisposable());
        }
        if (notes.getComponentCount() > 0) pane.add(notes, BorderLayout.SOUTH);
        return pane;
    }

    private JComponent filters() {
        var bar = new JPanel(new BorderLayout(JBUI.scale(8), JBUI.scale(4)));
        var buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, JBUI.scale(7), 0));
        var group = new ButtonGroup();
        JBRadioButton all = category(null, message("project.review.all"), review.changes().size());
        group.add(all);
        buttons.add(all);
        for (Kind kind : Kind.values()) {
            var button = category(kind, label(kind), review.count(kind));
            group.add(button);
            buttons.add(button);
        }
        bar.add(buttons, BorderLayout.WEST);
        search.getEmptyText().setText(message("project.review.query"));
        search.setToolTipText(message("project.review.query"));
        TextComponentEmptyText.setupPlaceholderVisibility(search);
        search.getAccessibleContext().setAccessibleName(message("project.review.query"));
        search.getDocument().addDocumentListener(new DocumentAdapter() {
            @Override
            protected void textChanged(@NotNull DocumentEvent event) {
                if (!adjusting) rebuild(null);
            }
        });
        search.addActionListener(event -> rows.requestFocusInWindow());
        search.registerKeyboardAction(event -> rows.requestFocusInWindow(),
                KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), JComponent.WHEN_FOCUSED);
        bar.add(searchField, BorderLayout.CENTER);
        reset.addActionListener(event -> {
            adjusting = true;
            all.setSelected(true);
            filter = null;
            search.setText("");
            adjusting = false;
            rebuild(null);
            search.requestFocusInWindow();
        });
        bar.add(reset, BorderLayout.EAST);
        bar.addComponentListener(new ComponentAdapter() {
            private boolean stacked;

            @Override
            public void componentResized(ComponentEvent event) {
                int available = bar.getWidth() - buttons.getPreferredSize().width - reset.getPreferredSize().width;
                boolean narrow = available < JBUI.scale(270);
                if (narrow == stacked) return;
                stacked = narrow;
                bar.remove(buttons);
                bar.add(buttons, stacked ? BorderLayout.NORTH : BorderLayout.WEST, 0);
                bar.revalidate();
            }
        });
        return bar;
    }

    private JBRadioButton category(Kind kind, String name, int count) {
        var button = new JBRadioButton(name + " (" + count + ")");
        button.setSelected(filter == kind);
        button.setEnabled(count > 0);
        button.addActionListener(event -> {
            filter = kind;
            rebuild(null);
        });
        return button;
    }

    private JComponent comparison() {
        rows.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        rows.setCellRenderer(new Renderer());
        rows.setFixedCellHeight(JBUI.scale(50));
        rows.setFixedCellWidth(JBUI.scale(175));
        rows.setExpandableItemsEnabled(false);
        rows.setEmptyText(message("project.review.empty"));
        rows.getAccessibleContext().setAccessibleName(message("project.review.title"));
        rows.addListSelectionListener(event -> {
            // The highlight changes before a mouse drag ends. Debounce the read, never the selection.
            if (!adjusting) selectionChanged(null);
        });
        rows.registerKeyboardAction(event -> {
            var target = invalid ? failureFocus : diff.getPreferredFocusedComponent();
            if (target != null) target.requestFocusInWindow();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), JComponent.WHEN_FOCUSED);
        var left = new JBScrollPane(rows);
        left.setMinimumSize(JBUI.size(190, 120));
        var right = new JPanel(new BorderLayout(0, JBUI.scale(6)));
        var title = new JPanel(new BorderLayout(JBUI.scale(6), 0));
        var identity = new JPanel(new GridLayout(2, 1, 0, JBUI.scale(2)));
        selected.setFont(selected.getFont().deriveFont(Font.BOLD));
        context.setForeground(UIUtil.getContextHelpForeground());
        identity.add(selected);
        identity.add(context);
        identity.setMinimumSize(JBUI.size(0, 38));
        title.add(identity, BorderLayout.CENTER);
        format.addActionListener(event -> {
            if (!adjusting) schedule();
        });
        var viewSelector = new JPanel(new GridBagLayout());
        viewSelector.add(format);
        title.add(viewSelector, BorderLayout.EAST);
        right.add(title, BorderLayout.NORTH);
        diff = DiffManager.getInstance().createRequestPanel(project, getDisposable(), getWindow());
        comparisonBody.add(diff.getComponent(), BorderLayout.CENTER);
        right.add(comparisonBody, BorderLayout.CENTER);
        right.setMinimumSize(JBUI.size(300, 120));
        var split = new JBSplitter(false, 0.31f, 0.2f, 0.6f);
        split.setFirstComponent(left);
        split.setSecondComponent(right);
        return split;
    }

    private void rebuild(@Nullable State restore) {
        var old = rows.getSelectedValue();
        var visible = review.changes().stream().filter(matching(filter, search.getText())).toList();
        int current = old == null ? -1 : visible.indexOf(old);
        if (restore != null && restore.apiId() != null) {
            for (int i = 0; i < visible.size(); i++) {
                if (visible.get(i).identity().sha256().equals(restore.apiId())) {
                    current = i;
                    break;
                }
            }
        }
        adjusting = true;
        rows.setListData(visible.toArray(Change[]::new));
        if (!visible.isEmpty()) {
            rows.setSelectedIndex(Math.max(0, current));
            rows.ensureIndexIsVisible(rows.getSelectedIndex());
        }
        adjusting = false;
        reset.setEnabled(filter != null || !search.getText().isEmpty());
        if (old == null || rows.getSelectedValue() != old) {
            selectionChanged(restore != null && current >= 0 ? restore.view() : null);
        }
    }

    static Predicate<Change> matching(Kind filter, String query) {
        String[] terms = query.strip().toLowerCase(Locale.ROOT).split("\\s+");
        return row -> {
            if (filter != null && filter != row.kind()) return false;
            if (query.isBlank()) return true;
            var id = row.identity();
            String text = id.moduleName() + " " + id.qualifiedClassName() + " " + id.displaySignature() + " "
                    + id.sourcePath() + " " + row.name() + " " + row.route();
            if (row.before() != null && row.after() != null) {
                var old = row.before();
                text += " " + old.name() + " " + Objects.toString(old.httpMethod(), "") + " "
                        + Objects.toString(old.httpPath(), "");
            }
            text = text.toLowerCase(Locale.ROOT);
            for (String term : terms) if (!text.contains(term)) return false;
            return true;
        };
    }

    private void selectionChanged(@Nullable View restoredView) {
        var row = rows.getSelectedValue();
        adjusting = true;
        format.setEnabled(row != null && !invalid);
        if (row == null) {
            selected.setText("");
            selected.setToolTipText(null);
            context.setText("");
            context.setToolTipText(null);
        } else {
            var id = row.identity();
            selected.setText(id.displaySignature() + " · " + id.qualifiedClassName());
            selected.setToolTipText(selected.getText());
            String scope = row.kind() == Kind.MODIFIED ? message(row.detailChanged()
                    ? row.markdownChanged() ? "project.review.both" : "project.review.fields" : "project.review.body")
                    : label(row.kind());
            context.setText(scope + " · " + id.moduleName() + " · " + id.sourcePath());
            context.setToolTipText(context.getText());
            format.setSelectedIndex((restoredView == null ? row.initialView() : restoredView).ordinal());
        }
        adjusting = false;
        schedule();
    }

    private void schedule() {
        cancelPending();
        if (invalid) return;
        boolean empty = rows.isSelectionEmpty();
        update.setEnabled(!empty);
        diff.setRequest(new MessageDiffRequest(message(empty ? "project.review.empty" : "project.review.loading")));
        if (!empty && rows.isShowing()) load.restart();
    }

    private void loadSelection() {
        var row = rows.getSelectedValue();
        if (row == null || isDisposed() || project.isDisposed() || invalid) return;
        View view = View.values()[format.getSelectedIndex()];
        var modality = ModalityState.stateForComponent(rows);
        var indicator = new EmptyProgressIndicator(modality);
        pending = indicator;
        var app = ApplicationManager.getApplication();
        app.executeOnPooledThread(() -> {
            try {
                Difference result = review.difference(project, row, view, indicator);
                app.invokeLater(() -> {
                    if (!current(indicator, row, view)) return;
                    diff.setRequest(request(project, row.identity().displaySignature(), view, result));
                }, modality);
            } catch (Exception failure) {
                app.invokeLater(() -> {
                    if (!current(indicator, row, view)) return;
                    showFailure(failure);
                }, modality);
            }
        });
    }

    void showFailure(Throwable failure) {
        invalid = true;
        update.setEnabled(false);
        format.setEnabled(false);
        diff.setRequest(null);
        comparisonBody.removeAll();
        comparisonBody.setBorder(JBUI.Borders.empty(12, 6));
        var header = new JPanel(new BorderLayout(JBUI.scale(6), 0));
        String title = message("project.review.diff.unavailable");
        header.add(new JLabel(title, AllIcons.General.Warning, SwingConstants.LEADING), BorderLayout.CENTER);
        var explanation = new JTextArea(ProjectDocumentConflicts.describe(failureReason(failure), failure, "\n\n"));
        explanation.setEditable(false);
        explanation.setFont(UIUtil.getLabelFont());
        explanation.setLineWrap(true);
        explanation.setWrapStyleWord(true);
        explanation.setOpaque(false);
        explanation.setCaretPosition(0);
        explanation.getAccessibleContext().setAccessibleName(title);
        failureFocus = explanation;
        var files = ProjectDocumentConflicts.files(failure);
        if (!files.isEmpty()) {
            var inspect = new ActionLink(ProjectDocumentConflicts.actionText(files));
            inspect.setToolTipText(files.getFirst());
            inspect.addActionListener(event -> {
                doCancelAction();
                ProjectDocumentConflicts.inspect(project, files);
            });
            header.add(inspect, BorderLayout.EAST);
            failureFocus = inspect;
        }
        var details = new JBScrollPane(explanation);
        details.setBorder(JBUI.Borders.empty());
        details.setOpaque(false);
        details.getViewport().setOpaque(false);
        comparisonBody.add(header, BorderLayout.NORTH);
        comparisonBody.add(details, BorderLayout.CENTER);
        comparisonBody.revalidate();
        comparisonBody.repaint();
    }

    private boolean current(EmptyProgressIndicator indicator, Change row, View view) {
        return pending == indicator && !isDisposed() && !project.isDisposed() && !indicator.isCanceled()
                && rows.getSelectedValue() == row && format.getSelectedIndex() == view.ordinal();
    }

    private void cancelPending() {
        load.stop();
        if (pending != null) pending.cancel();
        pending = null;
    }

    @Override
    protected void dispose() {
        cancelPending();
        super.dispose();
    }

    static SimpleDiffRequest request(Project project, String title, View view, Difference difference) {
        var factory = DiffContentFactory.getInstance();
        var type = FileTypeManager.getInstance().getFileTypeByExtension(view == View.MARKDOWN ? "md" : "json");
        var request = new SimpleDiffRequest(title, factory.create(project, difference.before(), type),
                factory.create(project, difference.after(), type), message("project.review.before"), message("project.review.after"));
        request.putUserData(DiffUserDataKeys.FORCE_READ_ONLY, true);
        return request;
    }

    public static String summary(ProjectDocumentReview review) {
        return message("project.review.summary", review.count(Kind.ADDED), review.count(Kind.MODIFIED), review.count(Kind.REMOVED));
    }

    public static String failureMessage(Throwable problem) {
        return ProjectDocumentConflicts.describe(failureReason(problem), problem, " ");
    }

    private static String failureReason(Throwable problem) {
        if (problem instanceof ProjectDocumentIndexNotReadyException) return message("project.export.index.not.ready");
        if (problem instanceof ProcessCanceledException) return message("project.review.cancelled");
        if (problem instanceof ProjectDocumentConflictException) return message("project.review.conflict");
        if (problem instanceof ProjectDocumentGenerationException generation) {
            return message(generation.code() == ProjectDocumentGenerationException.Code.TIMEOUT
                    ? "project.review.timeout" : "project.review.stale");
        }
        if (problem instanceof ProjectDocumentQueryException query) {
            return message(switch (query.code()) {
                case BUSY -> "project.export.already.running";
                case CANCELLED -> "project.review.cancelled";
                case SNAPSHOT_CHANGED, API_NOT_FOUND -> "project.review.stale";
                case TIMEOUT -> "project.review.timeout";
                case LIMIT_EXCEEDED -> "project.review.limit";
                case UNSUPPORTED_SCHEMA -> "project.library.status.unsupported";
                default -> "project.review.invalid";
            });
        }
        if (problem instanceof ProjectDocumentFormat.ProjectDocumentFormatException format
                && format.reason() == ProjectDocumentFormat.Reason.LIMIT_EXCEEDED) return message("project.review.limit");
        return message("project.review.failed");
    }

    private static String label(Kind kind) {
        return message(switch (kind) {
            case ADDED -> "project.review.added";
            case MODIFIED -> "project.review.modified";
            case REMOVED -> "project.review.removed";
        });
    }

    private static JLabel plainLabel() {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        return label;
    }

    private static final class Renderer extends JPanel implements ListCellRenderer<Change> {
        private final JLabel title = plainLabel();
        private final JLabel caption = plainLabel();
        private final JLabel status = plainLabel();

        private Renderer() {
            super(new GridLayout(2, 1, 0, JBUI.scale(2)));
            setBorder(JBUI.Borders.empty(4, 8));
            var line = new JPanel(new BorderLayout(JBUI.scale(6), 0));
            line.setOpaque(false);
            title.setFont(title.getFont().deriveFont(Font.BOLD));
            line.add(title, BorderLayout.CENTER);
            line.add(status, BorderLayout.EAST);
            add(line);
            add(caption);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Change> list, Change row, int index,
                                                       boolean selected, boolean focused) {
            var id = row.identity();
            title.setText(id.displaySignature());
            status.setText(label(row.kind()));
            caption.setText(row.route().isBlank() ? id.moduleName() + " · " + id.qualifiedClassName() : row.route());
            String full = status.getText() + " · " + title.getText() + " · " + caption.getText()
                    + " · " + id.moduleName() + " · " + id.qualifiedClassName() + " · " + id.sourcePath();
            setToolTipText(full);
            getAccessibleContext().setAccessibleName(full);
            setBackground(UIUtil.getListBackground(selected, list.hasFocus()));
            title.setForeground(UIUtil.getListForeground(selected, list.hasFocus()));
            status.setForeground(title.getForeground());
            caption.setForeground(selected ? title.getForeground() : UIUtil.getContextHelpForeground());
            return this;
        }
    }
}
