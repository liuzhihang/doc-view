package com.liuzhihang.doc.view.utils;

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.EditorColorsManager;
import com.intellij.openapi.editor.colors.EditorColorsScheme;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.testFramework.LightVirtualFile;
import com.intellij.ui.ColorUtil;
import org.intellij.plugins.markdown.ui.preview.html.MarkdownUtil;

import java.awt.Color;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Renders Markdown with JSON token colors even when no JSON fence provider is installed. */
public final class MarkdownPreviewHtml {
    // The platform preview sends only the body to JCEF. Keep the stylesheet inside that fragment.
    private static final String PREVIEW_STYLE = """
            <style>
            .doc-view-preview { margin: 0; padding-block: .7em; line-height: 1.45; }
            .doc-view-preview [md-src-pos] { scroll-margin-block-start: 1em; }
            .doc-view-preview > :is(p, ul, ol, dl, table, pre, blockquote) { margin-block: .4em; }
            .doc-view-preview > :is(h1, h2, h3, h4, h5, h6) { margin-block: 1em .4em; }
            .doc-view-preview > p:has(> strong:only-child) { margin-block: .9em .1em; }
            .doc-view-preview > p:has(> strong:only-child) + p:not(:has(> strong:only-child)) { margin-top: .1em; }
            .doc-view-preview > :first-child { margin-top: 0 !important; }
            .doc-view-preview :is(p, li) { overflow-wrap: anywhere; }
            .doc-view-preview :is(th, td) { padding: .25em .6em; }
            .doc-view-preview pre { padding: .8em 1em; }
            </style>
            """;
    private static final Pattern JSON_FENCE = Pattern.compile(
            "(?is)(<code\\b[^>]*class=[\"']language-json[\"'][^>]*>)(.*?)(</code>)");
    private static final Pattern JSON_TOKEN = Pattern.compile(
            "\"(?:\\\\.|[^\"\\\\])*\"|-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?|\\b(?:true|false|null)\\b");

    private MarkdownPreviewHtml() { }

    public static String render(Project project, String markdown) {
        String html = MarkdownUtil.INSTANCE.generateMarkdownHtml(new LightVirtualFile("doc-view-preview.md", markdown), markdown, project);
        EditorColorsScheme scheme = EditorColorsManager.getInstance().getGlobalScheme();
        Matcher fences = JSON_FENCE.matcher(html);
        StringBuilder result = new StringBuilder();
        while (fences.find()) {
            String text = StringUtil.unescapeXmlEntities(fences.group(2).replaceAll("<[^>]*>", ""));
            fences.appendReplacement(result, Matcher.quoteReplacement(fences.group(1) + colorJson(text, scheme) + fences.group(3)));
        }
        fences.appendTail(result);
        if (html.startsWith("<body ") && html.endsWith("</body>")) {
            result.insert(result.length() - "</body>".length(), PREVIEW_STYLE);
            result.insert("<body".length(), " class=\"doc-view-preview\"");
        }
        return result.toString();
    }

    private static String colorJson(String text, EditorColorsScheme scheme) {
        Matcher tokens = JSON_TOKEN.matcher(text);
        StringBuilder html = new StringBuilder();
        int end = 0;
        while (tokens.find()) {
            html.append(StringUtil.escapeXmlEntities(text.substring(end, tokens.start())));
            String token = tokens.group();
            TextAttributesKey key;
            if (token.startsWith("\"")) {
                int next = tokens.end();
                while (next < text.length() && Character.isWhitespace(text.charAt(next))) next++;
                key = next < text.length() && text.charAt(next) == ':'
                        ? DefaultLanguageHighlighterColors.INSTANCE_FIELD : DefaultLanguageHighlighterColors.STRING;
            } else {
                key = Character.isLetter(token.charAt(0)) ? DefaultLanguageHighlighterColors.KEYWORD : DefaultLanguageHighlighterColors.NUMBER;
            }
            var attributes = scheme.getAttributes(key);
            Color color = attributes == null ? null : attributes.getForegroundColor();
            if (color == null) color = scheme.getDefaultForeground();
            html.append("<span style=\"color: #").append(ColorUtil.toHex(color)).append("\">")
                    .append(StringUtil.escapeXmlEntities(token)).append("</span>");
            end = tokens.end();
        }
        return html.append(StringUtil.escapeXmlEntities(text.substring(end))).toString();
    }
}
