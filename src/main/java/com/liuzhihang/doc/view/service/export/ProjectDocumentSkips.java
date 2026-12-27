package com.liuzhihang.doc.view.service.export;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** A bounded, PSI-free sample from one project scan. Never part of the document store. */
public record ProjectDocumentSkips(int count, List<Item> items) {
    private static final int LIMIT = 100;
    public static final ProjectDocumentSkips EMPTY = new ProjectDocumentSkips(0, List.of());

    public ProjectDocumentSkips {
        items = List.copyOf(items);
        if (items.size() != Math.min(count, LIMIT)) {
            throw new IllegalArgumentException("Invalid skip sample size");
        }
    }

    public enum Reason { SOURCE, CLASS_NAME, PARAMETERS, IDENTITY }

    public record Item(Reason reason, @Nullable String module, @Nullable String className,
                       @Nullable String method, @Nullable String path, @Nullable Integer line) {
        private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}:\\\\]");

        public Item {
            Objects.requireNonNull(reason);
            module = label(module);
            className = label(className);
            method = label(method);
            if (path == null || path.length() > 512 || UNSAFE.matcher(path).find()
                    || path.startsWith("/") || path.isBlank() || ("/" + path + "/").contains("/../")) {
                path = null;
            }
            if (path == null || line != null && line < 1) line = null;
        }

        private static @Nullable String label(@Nullable String value) {
            return value == null || value.length() > 256 || value.isBlank() || value.contains("/")
                    || UNSAFE.matcher(value).find() ? null : value;
        }
    }

    static final class Collector {
        private int count;
        private final List<Item> items = new ArrayList<>();

        void add(Reason reason, String module, String className, String method, String path, Integer line) {
            if (++count <= LIMIT) {
                items.add(new Item(reason, module, className, method, path, line));
            }
        }

        ProjectDocumentSkips result() {
            return count == 0 ? EMPTY : new ProjectDocumentSkips(count, items);
        }
    }
}
