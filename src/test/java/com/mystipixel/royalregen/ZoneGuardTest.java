package com.mystipixel.royalregen;

import org.bukkit.ExplosionResult;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZoneGuardTest {

    private static Zone zone(String id, Zone.Explosions explosions) {
        return new Zone(id, "hub", false, 0, 0, 0, 9, 9, 9, 45_000L, Map.of(), id, true, id, "",
                explosions, null);
    }

    // just enough of a Block for the shield: a position, and identity for list removal
    private static Block block(int x, int y, int z) {
        return (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[]{Block.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getX" -> x;
                    case "getY" -> y;
                    case "getZ" -> z;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "block(" + x + "," + y + "," + z + ")";
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Function<Block, Zone> lookup(Zone... zones) {
        ZoneIndex index = ZoneIndex.of(List.of(zones));
        return b -> index.at("hub", b.getX(), b.getY(), b.getZ());
    }

    @Test
    void protectTakesEveryZoneBlockOutOfTheBlastAndHarvestsNothing() {
        Zone mine = zone("mine", Zone.Explosions.PROTECT);
        Block inside = block(1, 1, 1);
        Block edge = block(9, 9, 9);
        Block outside = block(10, 1, 1);
        List<Block> blast = new ArrayList<>(List.of(inside, outside, edge));

        List<ZoneGuardListener.Taken> taken = ZoneGuardListener.shield(blast, lookup(mine), (z, b) -> true, true);

        assertEquals(List.of(outside), blast);
        assertTrue(taken.isEmpty());
    }

    @Test
    void harvestTakesOnlyWhatTheRulesAllowAndStillShieldsTheRest() {
        Zone mine = zone("mine", Zone.Explosions.HARVEST);
        Block ore = block(1, 1, 1);
        Block unlisted = block(2, 1, 1);
        Block outside = block(-1, 1, 1);
        List<Block> blast = new ArrayList<>(List.of(ore, unlisted, outside));

        List<ZoneGuardListener.Taken> taken = ZoneGuardListener.shield(blast, lookup(mine),
                (z, b) -> b == ore, true);

        // neither zone block is left for the explosion to break, so neither can drop
        assertEquals(List.of(outside), blast);
        assertEquals(1, taken.size());
        assertSame(ore, taken.get(0).block());
        assertSame(mine, taken.get(0).zone());
    }

    @Test
    void eachZoneUsesItsOwnSetting() {
        Zone protectedMine = zone("a", Zone.Explosions.PROTECT);
        Zone farmedMine = new Zone("b", "hub", false, 20, 0, 0, 29, 9, 9, 45_000L, Map.of(), "b", true, "b", "",
                Zone.Explosions.HARVEST, null);
        Block a = block(1, 1, 1);
        Block b = block(21, 1, 1);
        List<Block> blast = new ArrayList<>(List.of(a, b));

        List<ZoneGuardListener.Taken> taken = ZoneGuardListener.shield(blast, lookup(protectedMine, farmedMine),
                (z, blk) -> true, true);

        assertTrue(blast.isEmpty());
        assertEquals(1, taken.size());
        assertSame(b, taken.get(0).block());
    }

    @Test
    void aBlastThatBreaksNothingOnlyShields() {
        Zone farm = zone("farm", Zone.Explosions.HARVEST);
        Block crop = block(1, 1, 1);
        Block outside = block(-1, 1, 1);
        List<Block> blast = new ArrayList<>(List.of(crop, outside));

        // a wind charge lists the blocks it reaches, but only triggers them
        List<ZoneGuardListener.Taken> taken = ZoneGuardListener.shield(blast, lookup(farm), (z, b) -> true,
                ZoneGuardListener.harvests(ExplosionResult.TRIGGER_BLOCK));

        assertEquals(List.of(outside), blast);
        assertTrue(taken.isEmpty());
    }

    @Test
    void blocksHoldingUpAZoneStayOutOfTheBlast() {
        Zone farm = zone("farm", Zone.Explosions.HARVEST);
        ZoneIndex index = ZoneIndex.of(List.of(farm));
        Block soil = block(1, -1, 1);
        Block wall = block(-1, 4, 4);
        Block away = block(-1, -1, 1);
        List<Block> blast = new ArrayList<>(List.of(soil, wall, away));

        ZoneGuardListener.keepSupports(blast, b -> {
            int[][] sides = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : sides) {
                if (index.at("hub", b.getX() + d[0], b.getY() + d[1], b.getZ() + d[2]) != null) {
                    return true;
                }
            }
            return false;
        });

        assertEquals(List.of(away), blast);
    }

    @Test
    void onlyDestroyingBlastsHarvest() {
        assertTrue(ZoneGuardListener.harvests(ExplosionResult.DESTROY));
        assertTrue(ZoneGuardListener.harvests(ExplosionResult.DESTROY_WITH_DECAY));
        assertFalse(ZoneGuardListener.harvests(ExplosionResult.TRIGGER_BLOCK));
        assertFalse(ZoneGuardListener.harvests(ExplosionResult.KEEP));
        assertFalse(ZoneGuardListener.harvests(null));
    }

    @Test
    void blastsNeverTakeHalfOfABlock() {
        for (Material type : Set.of(Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH, Material.PEONY,
                Material.TALL_GRASS, Material.LARGE_FERN, Material.TALL_SEAGRASS, Material.PITCHER_PLANT,
                Material.PITCHER_CROP, Material.SMALL_DRIPLEAF, Material.OAK_DOOR, Material.IRON_DOOR,
                Material.RED_BED, Material.WHITE_BED, Material.CAVE_VINES_PLANT, Material.CHORUS_PLANT)) {
            assertTrue(RegenListener.multiBlock(type), type.name());
        }
        for (Material type : Set.of(Material.WHEAT, Material.CARROTS, Material.POPPY, Material.SHORT_GRASS,
                Material.IRON_ORE, Material.OAK_TRAPDOOR, Material.OAK_STAIRS, Material.OAK_LOG,
                Material.FARMLAND)) {
            assertFalse(RegenListener.multiBlock(type), type.name());
        }
    }

    @Test
    void explosionSettingParses() {
        assertEquals(Zone.Explosions.PROTECT, Zone.Explosions.parse(null, Zone.Explosions.PROTECT));
        assertEquals(Zone.Explosions.HARVEST, Zone.Explosions.parse("", Zone.Explosions.HARVEST));
        assertEquals(Zone.Explosions.HARVEST, Zone.Explosions.parse(" Harvest ", Zone.Explosions.PROTECT));
        assertEquals(Zone.Explosions.PROTECT, Zone.Explosions.parse("protect", Zone.Explosions.HARVEST));
        assertNull(Zone.Explosions.parse("drop", Zone.Explosions.PROTECT));
    }

    @Test
    void zonesBuiltTheOldWayProtect() {
        Zone old = new Zone("x", "hub", false, 0, 0, 0, 1, 1, 1, 45_000L, Map.of(), "x", true, "x", "");
        assertEquals(Zone.Explosions.PROTECT, old.explosions());
        assertNull(old.denyMessage());
    }

    @Test
    void theShippedConfigProtectsFromExplosions() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("config.yml")) {
            assertNotNull(in);
            YamlConfiguration config = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
            assertEquals("protect", config.getString("explosions"));
            for (String id : config.getConfigurationSection("zones").getKeys(false)) {
                assertFalse("harvest".equalsIgnoreCase(config.getString("zones." + id + ".explosions")), id);
            }
        }
    }

    @Test
    void liquidNeverEntersAZoneFromOutsideOrIntoItsBlocks() {
        Zone farm = zone("farm", Zone.Explosions.PROTECT);
        Zone other = zone("other", Zone.Explosions.PROTECT);
        assertTrue(ZoneGuardListener.flowAllowed(null, null, false, true));
        assertTrue(ZoneGuardListener.flowAllowed(farm, null, false, false));
        assertFalse(ZoneGuardListener.flowAllowed(null, farm, false, true));
        assertFalse(ZoneGuardListener.flowAllowed(other, farm, false, true));
        // inside the zone: open air only, and never a harvested spot waiting for its block
        assertTrue(ZoneGuardListener.flowAllowed(farm, farm, false, true));
        assertFalse(ZoneGuardListener.flowAllowed(farm, farm, true, true));
        assertFalse(ZoneGuardListener.flowAllowed(farm, farm, false, false));
    }

    @Test
    void dispensersArePausedOnlyForItemsThatChangeBlocks() {
        for (Material item : Set.of(Material.WATER_BUCKET, Material.LAVA_BUCKET, Material.POWDER_SNOW_BUCKET,
                Material.BUCKET, Material.AXOLOTL_BUCKET, Material.FLINT_AND_STEEL, Material.FIRE_CHARGE,
                Material.SHULKER_BOX, Material.RED_SHULKER_BOX, Material.CARVED_PUMPKIN,
                Material.WITHER_SKELETON_SKULL, Material.ARMOR_STAND)) {
            assertTrue(ZoneGuardListener.changesWorld(item), item.name());
        }
        for (Material item : Set.of(Material.MILK_BUCKET, Material.ARROW, Material.BONE_MEAL,
                Material.COBBLESTONE, Material.OAK_BOAT)) {
            assertFalse(ZoneGuardListener.changesWorld(item), item.name());
        }
    }
}
