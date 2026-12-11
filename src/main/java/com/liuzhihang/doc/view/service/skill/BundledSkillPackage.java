package com.liuzhihang.doc.view.service.skill;

import com.liuzhihang.doc.view.DocViewBuildInfo;

import java.io.IOException;
import java.util.Map;

/** Bounded Skill input from the resources of the running plugin. */
record BundledSkillPackage(SkillReleaseManifest manifest, Map<String, byte[]> files) {
    private static final String SKILL_FILE = "SKILL.md";

    static BundledSkillPackage load() throws IOException {
        String resource = "/" + SkillReleaseManifest.SOURCE_PATH + SKILL_FILE;
        try (var input = BundledSkillPackage.class.getResourceAsStream(resource)) {
            if (input == null) throw new IOException("The bundled Doc View Skill resource is missing.");
            byte[] contents = input.readNBytes((int) SkillReleaseManifest.MAX_FILE_BYTES + 1);
            if (contents.length == 0 || contents.length > SkillReleaseManifest.MAX_FILE_BYTES) {
                throw new IOException("The bundled Doc View Skill is empty or exceeds its size limit.");
            }
            SkillReleaseManifest manifest = SkillReleaseManifest.bundled(DocViewBuildInfo.version(), SKILL_FILE,
                    contents, SkillReleaseManifest.localContractBytes());
            return new BundledSkillPackage(manifest, Map.of(SKILL_FILE, contents));
        }
    }
}
