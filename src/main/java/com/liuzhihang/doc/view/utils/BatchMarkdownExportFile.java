package com.liuzhihang.doc.view.utils;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** Rendered, PSI-free output for one target in an ordinary Markdown export. */
record BatchMarkdownExportFile(String fileName, String markdown) {
    private static final Pattern INVALID = Pattern.compile("[\\\\/:*?\"<>|\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}\\p{Cs}]");
    private static final Pattern RESERVED = Pattern.compile("(?i)(CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(?:COM|LPT)[1-9¹²³]) *(\\..*)?");

    BatchMarkdownExportFile {
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(markdown, "markdown");
    }

    static String base(String title) {
        String value = INVALID.matcher(Objects.toString(title, "")).replaceAll("_").strip();
        // At most 56 code points leave room for a numeric suffix and extension even in UTF-8.
        if (value.codePointCount(0, value.length()) > 56) value = value.substring(0, value.offsetByCodePoints(0, 56));
        value = value.replaceAll("^[. ]+|[. ]+$", "");
        if (value.isBlank()) return "DocView";
        return RESERVED.matcher(value).matches() ? "_" + value : value;
    }

    static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).toUpperCase(Locale.ROOT);
    }
}
