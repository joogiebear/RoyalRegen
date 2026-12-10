package com.mystipixel.royalregen.message;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RetiredDefaultsTest {

    private static YamlConfiguration shipped() throws IOException {
        try (InputStream in = RetiredDefaultsTest.class.getResourceAsStream("/messages.yml")) {
            assertNotNull(in);
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static YamlConfiguration serverFile(String yaml) throws IOException {
        YamlConfiguration file = new YamlConfiguration();
        try {
            file.loadFromString(yaml);
        } catch (InvalidConfigurationException e) {
            throw new IOException(e);
        }
        return file;
    }

    @Test
    void theDenialNoLongerTalksAboutCrops() throws IOException {
        String text = shipped().getString("not-harvestable");
        assertNotNull(text);
        assertFalse(text.toLowerCase().contains("crop"), text);
        assertNotEquals(MessageManager.RETIRED_DEFAULTS.get("not-harvestable"), text);
    }

    @Test
    void aServerFileStillHoldingTheOldWordingGetsTheNewDefault() throws IOException {
        YamlConfiguration file = serverFile("not-harvestable: \"&cYou can only harvest crops here.\"\n");
        MessageManager.retireOldDefaults(file);
        file.setDefaults(shipped());
        assertEquals(shipped().getString("not-harvestable"), file.getString("not-harvestable"));
    }

    @Test
    void aServerFileThatRewordedTheKeyKeepsItsText() throws IOException {
        YamlConfiguration file = serverFile("not-harvestable: \"&cHands off the quarry walls.\"\n");
        MessageManager.retireOldDefaults(file);
        file.setDefaults(shipped());
        assertEquals("&cHands off the quarry walls.", file.getString("not-harvestable"));
    }

    @Test
    void aSilencedKeyStaysSilenced() throws IOException {
        YamlConfiguration file = serverFile("not-harvestable: \"\"\n");
        MessageManager.retireOldDefaults(file);
        file.setDefaults(shipped());
        assertEquals("", file.getString("not-harvestable"));
    }

    @Test
    void theZonePlaceholderFillsIn() throws IOException {
        String raw = "&cNothing but ore in %zone%&c.";
        assertEquals("&cNothing but ore in &7Quarry&c.", MessageManager.format(raw, "%zone%", "&7Quarry"));
    }
}
