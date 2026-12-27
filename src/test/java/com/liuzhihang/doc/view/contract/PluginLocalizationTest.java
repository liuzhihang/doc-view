package com.liuzhihang.doc.view.contract;

import junit.framework.TestCase;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PluginLocalizationTest extends TestCase {

    private static final String BASE_BUNDLE = "messages/DocViewBundle.properties";
    private static final String SIMPLIFIED_CHINESE_BUNDLE = "messages/DocViewBundle_zh_CN.properties";
    private static final Set<String> GENERATED_TEMPLATE_KEYS = Set.of(
            "template.spring.init", "template.dubbo.init");
    private static final Pattern ARGUMENT_INDEX = Pattern.compile("\\{(\\d+)(?:,[^{}]*)?}");
    private static final Set<String> MULTILINE_RULE_HELP_KEYS = Set.of(
            "settings.rules.title.order",
            "settings.rules.name.order",
            "settings.rules.desc.order",
            "settings.rules.required.fields",
            "settings.rules.required.parameters",
            "settings.rules.field.name.order");

    public void testDocEditorCanBeFoundByItsNameAndChineseFieldEditingTerm() throws Exception {
        String prefix = "action.liuzhihang.doc.editor.";
        Properties english = load(BASE_BUNDLE);
        Properties chinese = load(SIMPLIFIED_CHINESE_BUNDLE);
        assertEquals("Doc Editor", english.getProperty(prefix + "text"));
        String title = chinese.getProperty(prefix + "text");
        // IDEA's multi-word action search misses "Doc Editor" inside full-width parentheses.
        assertEquals("Doc Editor · 参数编辑器", title);
        for (Properties bundle : List.of(english, chinese)) {
            String description = bundle.getProperty(prefix + "description", "");
            assertTrue(description, description.contains("JSON") && description.contains("Markdown"));
            assertEquals(bundle.getProperty(prefix + "text"), bundle.getProperty("action.doc.editor"));
        }
        assertTrue(english.getProperty(prefix + "description").contains("required"));
        assertTrue(chinese.getProperty(prefix + "description").contains("必填"));
    }

    public void testReviewActionAndConfirmationDistinguishInspectionFromUpdatingAll() throws Exception {
        String key = "action.liuzhihang.doc.tool.window.toolbar.action.project.review.text";
        Properties english = load(BASE_BUNDLE);
        Properties chinese = load(SIMPLIFIED_CHINESE_BUNDLE);
        assertEquals("Review Project Changes…", english.getProperty(key));
        assertEquals("查看接口变更…", chinese.getProperty(key));
        assertTrue(english.getProperty("project.review.update").contains("All"));
        assertTrue(chinese.getProperty("project.review.update").contains("全部"));
    }

    public void testWholeCatalogActionsAndBatchPromptStateTheirScopeInBothLanguages() throws Exception {
        String prefix = "action.liuzhihang.doc.tool.window.toolbar.action.";
        Properties english = load(BASE_BUNDLE);
        Properties chinese = load(SIMPLIFIED_CHINESE_BUNDLE);
        for (String action : List.of("export", "upload")) {
            assertTrue(english.getProperty(prefix + action + ".text").contains("All APIs"));
            assertTrue(chinese.getProperty(prefix + action + ".text").contains("全部接口"));
        }
        assertTrue(english.getProperty("action.upload.all.platform").contains("All APIs"));
        assertTrue(chinese.getProperty("action.upload.all.platform").contains("全部接口"));
        for (Properties bundle : List.of(english, chinese)) {
            String prompt = bundle.getProperty("upload.confirm.message");
            assertTrue(prompt.contains("{0}") && prompt.contains("{1}") && prompt.contains("{2}"));
        }
    }

    public void testDocumentIntegrityMessagesProtectLocalEditsBeforeRetrying() throws Exception {
        Properties english = load(BASE_BUNDLE);
        Properties chinese = load(SIMPLIFIED_CHINESE_BUNDLE);
        for (String key : List.of("project.library.status.invalid", "project.library.status.inconsistent",
                "project.export.conflict")) {
            assertTrue(key, english.getProperty(key).toLowerCase(Locale.ROOT).contains("back up"));
            assertTrue(key, chinese.getProperty(key).contains("备份"));
        }
        for (Properties bundle : List.of(english, chinese)) {
            String conflict = bundle.getProperty("project.export.conflict");
            assertTrue(conflict.contains("{0}"));
            assertFalse(conflict.toLowerCase(Locale.ROOT).contains("cancel"));
            assertFalse(conflict.contains("取消"));
        }
    }

    public void testEnglishBaseContainsOnlyEnglishUiMessages() throws Exception {
        Properties base = load(BASE_BUNDLE);
        Set<String> untranslated = new TreeSet<>();
        for (String key : base.stringPropertyNames()) {
            if (!GENERATED_TEMPLATE_KEYS.contains(key) && containsCjk(base.getProperty(key))) {
                untranslated.add(key);
            }
        }

        assertTrue("English base bundle still contains Chinese UI messages: " + untranslated,
                untranslated.isEmpty());
    }

    public void testSimplifiedChineseBundleCoversTheSameMessagesAndArguments() throws Exception {
        Properties base = load(BASE_BUNDLE);
        Properties simplifiedChinese = load(SIMPLIFIED_CHINESE_BUNDLE);
        assertEquals("The English and zh_CN bundles must define the same keys",
                new TreeSet<>(base.stringPropertyNames()), new TreeSet<>(simplifiedChinese.stringPropertyNames()));

        for (String key : base.stringPropertyNames()) {
            String baseMessage = base.getProperty(key);
            String chineseMessage = simplifiedChinese.getProperty(key);
            assertEquals("MessageFormat argument indexes differ for " + key,
                    argumentIndexes(baseMessage), argumentIndexes(chineseMessage));
            validateMessageFormat(key, baseMessage);
            validateMessageFormat(key, chineseMessage);
        }
    }

    public void testDefaultGeneratedTemplatesRemainByteStableInBothLocales() throws Exception {
        Properties base = load(BASE_BUNDLE);
        Properties simplifiedChinese = load(SIMPLIFIED_CHINESE_BUNDLE);

        // 1.6.1 adds an independent, conditional class description.
        // Templates remain locale-independent; the no-tag output has a separate Markdown golden.
        assertEquals("Spring default template changed", "c7e10408db8da344a25105e9a2b462cf65ff7d2b45906b66e5b6b4c596efded4",
                sha256(base.getProperty("template.spring.init")));
        assertEquals("Dubbo default template changed", "42b689e1f2298536e4a564a762b9e71b07892edf6504c2a5b513ed09af6d0e2b",
                sha256(base.getProperty("template.dubbo.init")));
        for (String key : GENERATED_TEMPLATE_KEYS) {
            assertEquals("Generated template must not vary by IDE locale: " + key,
                    base.getProperty(key), simplifiedChinese.getProperty(key));
        }
    }

    public void testGenerationRuleHelpUsesReadableSectionsInBothLocales() throws Exception {
        Properties base = load(BASE_BUNDLE);
        Properties simplifiedChinese = load(SIMPLIFIED_CHINESE_BUNDLE);
        for (String key : MULTILINE_RULE_HELP_KEYS) {
            assertReadableRuleHelp(key, base.getProperty(key));
            assertReadableRuleHelp(key, simplifiedChinese.getProperty(key));
        }
        for (String key : Set.of("settings.rules.required.fixed")) {
            assertTrue("Required rules should remain a separate paragraph in English",
                    !base.getProperty(key).contains("\n") && !base.getProperty(key).isBlank());
            assertTrue("Required rules should remain a separate paragraph in zh_CN",
                    !simplifiedChinese.getProperty(key).contains("\n") && !simplifiedChinese.getProperty(key).isBlank());
        }
    }

    private static void assertReadableRuleHelp(String key, String message) {
        assertNotNull("Missing multiline rule help " + key, message);
        assertTrue("Rule help should use explicit numbered lines: " + key,
                message.contains("\n1."));
        assertTrue("Rule help should contain more than one line: " + key,
                message.contains("\n"));
        if (key.endsWith(".order")) {
            assertTrue("Rule help should separate sections with a blank line: " + key,
                    message.contains("\n\n"));
        }
    }

    private static Properties load(String resourceName) throws IOException {
        ClassLoader classLoader = PluginLocalizationTest.class.getClassLoader();
        try (InputStream stream = classLoader.getResourceAsStream(resourceName)) {
            if (stream == null) {
                throw new AssertionError("Missing localization resource " + resourceName);
            }
            Properties properties = new Properties();
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return properties;
        }
    }

    private static Set<Integer> argumentIndexes(String message) {
        Set<Integer> indexes = new TreeSet<>();
        Matcher matcher = ARGUMENT_INDEX.matcher(message);
        while (matcher.find()) {
            indexes.add(Integer.parseInt(matcher.group(1)));
        }
        return indexes;
    }

    private static void validateMessageFormat(String key, String message) {
        Set<Integer> expectedArguments = argumentIndexes(message);
        if (expectedArguments.isEmpty()) {
            return;
        }
        try {
            MessageFormat format = new MessageFormat(message, Locale.ROOT);
            int maxIndex = expectedArguments.stream().mapToInt(Integer::intValue).max().orElse(0);
            Object[] sentinels = new Object[maxIndex + 1];
            for (int index = 0; index < sentinels.length; index++) {
                sentinels[index] = "DOCVIEW_ARG_" + index + "_SENTINEL";
            }
            String formatted = format.format(sentinels);
            for (int index : expectedArguments) {
                assertTrue("MessageFormat did not substitute argument {" + index + "} for " + key
                                + "; output was: " + formatted,
                        formatted.contains((String) sentinels[index]));
            }
        } catch (IllegalArgumentException error) {
            throw new AssertionError("Invalid MessageFormat pattern for " + key, error);
        }
    }

    private static boolean containsCjk(String text) {
        return text.codePoints().anyMatch(codePoint -> {
            Character.UnicodeScript script = Character.UnicodeScript.of(codePoint);
            return script == Character.UnicodeScript.HAN
                    || script == Character.UnicodeScript.HIRAGANA
                    || script == Character.UnicodeScript.KATAKANA
                    || script == Character.UnicodeScript.HANGUL;
        });
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte part : digest) {
                hex.append(String.format("%02x", part));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
