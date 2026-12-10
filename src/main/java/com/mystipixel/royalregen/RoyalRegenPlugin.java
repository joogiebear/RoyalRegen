package com.mystipixel.royalregen;

import com.mystipixel.royalregen.command.RoyalRegenCommand;
import com.mystipixel.royalregen.message.MessageManager;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocks in defined zones can be harvested and come back on a timer. Standalone: no dependency on
 * the rest of the suite.
 */
public final class RoyalRegenPlugin extends JavaPlugin {

    // identifies the plugin's bStats project, so it is not configurable
    private static final int BSTATS_PLUGIN_ID = 33889;

    private final List<Zone> zones = new ArrayList<>();
    private ZoneIndex index = ZoneIndex.of(List.of());
    private RegenService regen;
    private MessageManager messages;
    private DiscoveryService discovery;
    private boolean overrideProtection;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.messages = new MessageManager(this);
        this.regen = new RegenService(this);
        this.discovery = new DiscoveryService(this);
        String configError = reloadZones();

        RegenListener listener = new RegenListener(this);
        getServer().getPluginManager().registerEvents(listener, this);
        getServer().getPluginManager().registerEvents(new ZoneGuardListener(this, listener), this);

        RoyalRegenCommand command = new RoyalRegenCommand(this);
        if (getCommand("royalregen") != null) {
            getCommand("royalregen").setExecutor(command);
            getCommand("royalregen").setTabCompleter(command);
        }
        getServer().getPluginManager().registerEvents(command, this);

        // once a second is plenty for regen delays of tens of seconds
        getServer().getScheduler().runTaskTimer(this, regen::tick, 20L, 20L);

        // crash safety: recover what an unclean shutdown left, then write behind on change
        java.io.File pendingFile = new java.io.File(getDataFolder(), "pending.yml");
        regen.loadPending(pendingFile);
        getServer().getScheduler().runTaskTimer(this, regen::savePendingIfDirty, 100L, 100L);
        getServer().getScheduler().runTaskTimer(this, discovery::save, 100L, 100L);

        setupMetrics();

        if (configError != null) {
            getLogger().severe("RoyalRegen enabled with NO zones because config.yml doesn't parse (see above)."
                    + " Fix it and run /royalregen reload.");
        } else if (zones.isEmpty()) {
            // the shipped config's zones are disabled examples
            getLogger().info("RoyalRegen enabled, no zones active yet. Set the corners of a zone in "
                    + "config.yml, flip enabled: true, then /royalregen reload.");
        } else {
            getLogger().info("RoyalRegen enabled: " + zones.size() + " zone(s).");
        }
    }

    @Override
    public void onDisable() {
        if (discovery != null) {
            discovery.close();
        }
        if (regen != null) {
            int restored = regen.restoreAll();
            if (restored > 0) {
                getLogger().info("Restored " + restored + " harvested block(s) before shutdown.");
            }
            // only restores for unloaded worlds are left; this keeps them for the next start
            regen.closePending();
        }
    }

    // owners opt out globally in plugins/bStats/config.yml
    private void setupMetrics() {
        Metrics metrics = new Metrics(this, BSTATS_PLUGIN_ID);
        metrics.addCustomChart(new SimplePie("zone_count", () -> String.valueOf(zones.size())));
        // tells installed-but-unconfigured apart from in use
        metrics.addCustomChart(new SimplePie("configured", () -> String.valueOf(!zones.isEmpty())));
        metrics.addCustomChart(new SimplePie("discovery_used",
                () -> String.valueOf(zones.stream().anyMatch(Zone::announce))));
    }

    /**
     * Re-read messages.yml and the zones, for /royalregen reload. Both files are checked first: if either
     * doesn't parse, neither is reloaded and the names of the broken files are returned; null on success.
     */
    public String reloadAll() {
        java.util.List<String> broken = new java.util.ArrayList<>();
        for (String name : java.util.List.of("config.yml", "messages.yml")) {
            String error = yamlError(new java.io.File(getDataFolder(), name));
            if (error != null) {
                broken.add(name);
                getLogger().severe(name + " has an error, so nothing was reloaded; the " + zones.size()
                        + " zone(s) already loaded stay as they were. Fix it and run /royalregen reload. " + error);
            }
        }
        if (!broken.isEmpty()) {
            return String.join(", ", broken);
        }
        messages.reload();
        return reloadZones();
    }

    /**
     * Re-read the zones. Invalid entries are skipped with a reason rather than being fatal. If config.yml
     * itself doesn't parse, nothing changes: the zones already loaded stay protected and regenerating,
     * and the YAML error is returned (and logged) instead of null.
     */
    public String reloadZones() {
        String error = yamlError(new java.io.File(getDataFolder(), "config.yml"));
        if (error != null) {
            getLogger().severe(zones.isEmpty() ? "config.yml has an error: " + error
                    : "config.yml has an error, so it was not reloaded; the " + zones.size()
                    + " zone(s) already loaded stay as they were. Fix it and run /royalregen reload. " + error);
            return error;
        }
        reloadConfig();
        overrideProtection = getConfig().getBoolean("override-protection", false);
        zones.clear();
        index = ZoneIndex.of(List.of());
        ConfigurationSection section = getConfig().getConfigurationSection("zones");
        if (section == null) {
            getLogger().warning("No 'zones:' section in config.yml, nothing will regenerate.");
            return null;
        }
        String explosionSetting = getConfig().getString("explosions");
        Zone.Explosions explosions = Zone.Explosions.parse(explosionSetting, Zone.Explosions.PROTECT);
        if (explosions == null) {
            getLogger().warning("explosions '" + explosionSetting + "' isn't protect or harvest, using protect.");
            explosions = Zone.Explosions.PROTECT;
        }
        Zone.Defaults defaults = new Zone.Defaults(messages.get("zone-defaults.display-name"),
                messages.get("zone-defaults.discovery-title"), messages.get("zone-defaults.discovery-subtitle"));
        for (String id : section.getKeys(false)) {
            ConfigurationSection entry = section.getConfigurationSection(id);
            if (entry == null || !entry.getBoolean("enabled", true)) {
                continue;
            }
            Zone zone = Zone.load(id, entry, defaults, explosions, getLogger());
            if (zone != null) {
                zones.add(zone);
            }
        }
        index = ZoneIndex.of(zones);
        String warning = overrideIgnoredWarning(overrideProtection, zones);
        if (warning != null) {
            getLogger().warning(warning);
        }
        return null;
    }

    /** The parse error in this YAML file, or null if it reads (or doesn't exist yet). */
    static String yamlError(java.io.File file) {
        if (!file.isFile()) {
            return null;
        }
        try {
            new org.bukkit.configuration.file.YamlConfiguration().load(file);
            return null;
        } catch (org.bukkit.configuration.InvalidConfigurationException | java.io.IOException e) {
            String message = e.getMessage();
            return message == null ? e.getClass().getSimpleName() : message.strip();
        }
    }

    static String overrideIgnoredWarning(boolean overrideProtection, List<Zone> zones) {
        if (!overrideProtection) {
            return null;
        }
        List<String> ids = zones.stream().filter(Zone::wholeWorld).map(Zone::id).toList();
        if (ids.isEmpty()) {
            return null;
        }
        return "override-protection is true, but it is ignored for whole-world zone(s) " + String.join(", ", ids)
                + ". A zone without min and max covers islands, claims and minion fields, so breaks other"
                + " plugins cancel there stay cancelled. Give the zone corners, or open your protection"
                + " for it and set override-protection: false.";
    }

    /** The zone containing this block, or null. Where zones overlap, the first in config.yml. */
    public Zone zoneAt(Block block) {
        return index.at(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    /** The zone containing this location, or null. Doesn't load the chunk to find out. */
    public Zone zoneAt(Location location) {
        if (location.getWorld() == null) {
            return null;
        }
        return index.at(location.getWorld().getName(), location.getBlockX(), location.getBlockY(),
                location.getBlockZ());
    }

    public List<Zone> zones() {
        return java.util.Collections.unmodifiableList(zones);
    }

    /** Whether a harvest the world's protection cancelled is revived. See {@link RegenListener}. */
    public boolean overrideProtection() {
        return overrideProtection;
    }

    public RegenService regen() {
        return regen;
    }

    public DiscoveryService discovery() {
        return discovery;
    }

    public MessageManager messages() {
        return messages;
    }
}
