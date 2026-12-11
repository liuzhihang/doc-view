package com.liuzhihang.doc.view.service.skill;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class BundledSkillPackageTest {
    @Test
    public void pluginPackagesTheMaintainedSkillAtItsInstallationResourcePath() throws Exception {
        try (var input = BundledSkillPackageTest.class.getResourceAsStream("/skills/doc-view/SKILL.md")) {
            assertNotNull("The plugin must include its maintained Skill", input);
            byte[] bundledBytes = input.readAllBytes();
            assertArrayEquals(Files.readAllBytes(Path.of("skills/doc-view/SKILL.md")), bundledBytes);
            BundledSkillPackage bundled = BundledSkillPackage.load();
            assertArrayEquals(bundledBytes, bundled.files().get("SKILL.md"));
            assertEquals(SkillReleaseManifest.sha256(bundledBytes), bundled.manifest().files().getFirst().sha256());
            assertEquals("sha256:" + SkillReleaseManifest.sha256(SkillReleaseManifest.localContractBytes()),
                    bundled.manifest().toolContractFingerprint());
        }
    }
}
