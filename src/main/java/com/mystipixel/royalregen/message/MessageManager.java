package com.mystipixel.royalregen.message;

import com.mystipixel.royalregen.util.Text;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Player-facing text from {@code messages.yml}. The jar's copy backs every missing key; blank text
 * silences a message.
 */
public final class MessageManager {

    // Shipped wording later replaced. A server file still holding one word for word never chose it, so
    // it gets the current default; a file that reworded the key keeps its own text.
    static final Map<String, String> RETIRED_DEFAULTS = Map.of(
            "not-harvestable", "&cYou can only harvest crops here.");

    private final JavaPlugin plugin;
    private volatile YamlConfiguration messages;

    public MessageManager(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(file);
        retireOldDefaults(loaded);
        try (InputStream in = plugin.getResource("messages.yml")) {
            if (in != null) {
                loaded.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        this.messages = loaded;
    }

    /** The text for a key, with replacements given as token/value pairs ({@code "%zones%", "3"}). */
    public String get(String key, String... replacements) {
        return format(messages.getString(key), replacements);
    }

    /** Drop keys that still hold a retired default, so the jar's current wording backs them. */
    static void retireOldDefaults(YamlConfiguration loaded) {
        RETIRED_DEFAULTS.forEach((key, old) -> {
            if (old.equals(loaded.getString(key))) {
                loaded.set(key, null);
            }
        });
    }

    /** Text that doesn't come from messages.yml (a zone's own setting), after the prefix. */
    public void sendText(CommandSender target, String raw, String... replacements) {
        String text = format(raw, replacements);
        if (!text.isBlank()) {
            target.sendMessage(Text.chat(messages.getString("prefix", "") + text));
        }
    }

    /** A player message, after the configured prefix. */
    public void send(CommandSender target, String key, String... replacements) {
        String raw = get(key, replacements);
        if (!raw.isBlank()) {
            target.sendMessage(Text.chat(messages.getString("prefix", "") + raw));
        }
    }

    /** Admin command output, which carries its own heading instead of the prefix. */
    public void reply(CommandSender target, String key, String... replacements) {
        String raw = get(key, replacements);
        if (!raw.isBlank()) {
            target.sendMessage(Text.chat(raw));
        }
    }

    public static String format(String raw, String... replacements) {
        if (raw == null) {
            return "";
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            raw = raw.replace(replacements[i], replacements[i + 1]);
        }
        return raw;
    }
}
