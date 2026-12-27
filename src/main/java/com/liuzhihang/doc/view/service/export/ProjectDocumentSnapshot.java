package com.liuzhihang.doc.view.service.export;

import java.util.List;
import java.util.Objects;

/** A complete project scan result containing no PSI references. */
public record ProjectDocumentSnapshot(List<ProjectDocumentPage> pages,
                                      ProjectDocumentSkips skipped,
                                      String producerVersion,
                                      String generatorFingerprint,
                                      boolean hasUnsavedDocuments) {

    public ProjectDocumentSnapshot {
        pages = List.copyOf(pages);
        Objects.requireNonNull(skipped, "skipped");
        Objects.requireNonNull(producerVersion, "producerVersion");
        Objects.requireNonNull(generatorFingerprint, "generatorFingerprint");
    }

    public int skippedCount() {
        return skipped.count();
    }
}
