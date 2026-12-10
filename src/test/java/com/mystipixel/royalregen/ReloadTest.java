package com.mystipixel.royalregen;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReloadTest {

    @Test
    void aValidOrMissingFileHasNoError(@TempDir Path dir) throws IOException {
        Path good = dir.resolve("good.yml");
        Files.writeString(good, "zones:\n  mine:\n    world: hub\n");
        assertNull(RoyalRegenPlugin.yamlError(good.toFile()));
        assertNull(RoyalRegenPlugin.yamlError(new File(dir.toFile(), "missing.yml")));
    }

    @Test
    void aTypoIsReportedSoTheZonesAreKept(@TempDir Path dir) throws IOException {
        Path bad = dir.resolve("bad.yml");
        Files.writeString(bad, "zones:\n  mine:\n    world: hub\n   regen-seconds: [30\n");
        assertNotNull(RoyalRegenPlugin.yamlError(bad.toFile()));
    }
}
