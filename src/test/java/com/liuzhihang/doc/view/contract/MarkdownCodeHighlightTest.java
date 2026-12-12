package com.liuzhihang.doc.view.contract;

import com.intellij.testFramework.LightVirtualFile;
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase;
import com.liuzhihang.doc.view.utils.MarkdownPreviewHtml;
import org.intellij.plugins.markdown.ui.preview.html.MarkdownUtil;

public final class MarkdownCodeHighlightTest extends LightJavaCodeInsightFixtureTestCase {
    public void testCompactPreviewKeepsMarkdownStructureAndText() {
        String markdown = """
                **请求路径:**

                /very/long/segment-without-an-easy-break

                ## Parameters

                - Header

                | Key | Value |
                | --- | --- |
                | id | 123 |

                [More](https://example.com/docs)

                ```
                  keep  spaces
                ```
                """;
        String html = MarkdownPreviewHtml.render(getProject(), markdown);
        assertTrue(html, html.contains("doc-view-preview"));
        assertTrue(html.contains("overflow-wrap") && html.contains("margin"));
        assertTrue("Source-offset scrolling should retain the initial spacing",
                html.contains("padding-block:") && html.contains("scroll-margin-block-start:"));
        String original = MarkdownUtil.INSTANCE.generateMarkdownHtml(
                new LightVirtualFile("doc-view-preview.md", markdown), markdown, getProject());
        assertEquals("The platform's body, content and source offsets stay intact", original,
                html.replace(" class=\"doc-view-preview\"", "").replaceFirst("(?s)<style>.*?</style>\\s*", ""));
        assertTrue(html.contains("请求路径:") && html.contains("/very/long/segment-without-an-easy-break"));
        assertTrue(html.contains("<h2") && html.contains("<li") && html.contains("<table"));
        assertTrue(html.contains("https://example.com/docs") && html.contains("  keep  spaces"));
        assertTrue("Source mapping is still available", html.contains("md-src-pos="));
    }

    public void testJsonFenceHasColoredTokens() {
        for (String language : new String[]{"json", "JSON"}) {
            String markdown = "```" + language + "\n{\"name\": \"demo\", \"count\": 42, \"active\": true}\n```\n";
            String html = MarkdownPreviewHtml.render(getProject(), markdown);
            assertTrue("JSON must contain syntax colors: " + html,
                    html.contains("<span style=\"color: #"));
        }
    }
}
