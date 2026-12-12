package com.liuzhihang.doc.view.ui;

import com.intellij.openapi.progress.ProcessCanceledException;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.Project;
import com.liuzhihang.doc.view.DocViewBundle;
import com.liuzhihang.doc.view.enums.FrameworkEnum;
import org.apache.velocity.Template;
import org.apache.velocity.exception.ParseErrorException;
import org.apache.velocity.exception.TemplateInitException;
import org.apache.velocity.runtime.RuntimeConstants;
import org.apache.velocity.runtime.RuntimeInstance;
import org.apache.velocity.runtime.parser.ParseException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.helpers.NOPLogger;

import java.io.StringReader;
import java.util.Optional;

/** Parse the draft without evaluating directives, resolving references or rendering sample data. */
record TemplateSyntaxError(FrameworkEnum framework, int line, int column) {

    private static final class Parser {
        static final RuntimeInstance RUNTIME = new RuntimeInstance();
        static {
            // Parser diagnostics can include fragments of the user's template.
            RUNTIME.setProperty(RuntimeConstants.RUNTIME_LOG_INSTANCE, NOPLogger.NOP_LOGGER);
            RUNTIME.setProperty(RuntimeConstants.PARSER_POOL_SIZE, 2);
            RUNTIME.init();
        }
    }

    static @Nullable TemplateSyntaxError check(String draft, FrameworkEnum framework) {
        Template template = new Template();
        template.setName(framework.name());
        try {
            Parser.RUNTIME.parse(new StringReader(draft), template);
            return null;
        } catch (ParseException error) {
            ParseErrorException location = new ParseErrorException(error, template.getName());
            return new TemplateSyntaxError(framework, location.getLineNumber(), location.getColumnNumber());
        } catch (TemplateInitException error) {
            return new TemplateSyntaxError(framework, error.getLineNumber(), error.getColumnNumber());
        }
    }

    static @Nullable TemplateSyntaxError first(Project project, String spring, String dubbo) {
        String title = DocViewBundle.message("template.syntax.checking");
        var task = new Task.WithResult<Optional<TemplateSyntaxError>, RuntimeException>(project, title, true) {
            @Override
            protected Optional<TemplateSyntaxError> compute(@NotNull ProgressIndicator indicator) {
                indicator.checkCanceled();
                TemplateSyntaxError error = check(spring, FrameworkEnum.SPRING);
                indicator.checkCanceled();
                if (error == null) error = check(dubbo, FrameworkEnum.DUBBO);
                indicator.checkCanceled();
                return Optional.ofNullable(error);
            }
        };
        // A modal task cancelled before compute starts has no result, unlike a valid pair of drafts.
        Optional<TemplateSyntaxError> result = ProgressManager.getInstance().run(task);
        if (result == null) throw new ProcessCanceledException();
        return result.orElse(null);
    }

    String message() {
        String name = framework == FrameworkEnum.SPRING ? "Spring" : "Dubbo";
        return line > 0 && column > 0
                ? DocViewBundle.message("ui.preview.template.syntax.location", name, line, column)
                : DocViewBundle.message("ui.preview.template.syntax", name);
    }
}
