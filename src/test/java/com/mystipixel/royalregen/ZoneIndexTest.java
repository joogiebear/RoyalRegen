package com.mystipixel.royalregen;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZoneIndexTest {

    private static Zone cornered(String id, String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        return new Zone(id, world, false, Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2), 45_000L, Map.of(), id, true, id, "");
    }

    private static Zone wholeWorld(String id, String world) {
        return new Zone(id, world, true, 0, 0, 0, 0, 0, 0, 45_000L, Map.of(), id, true, id, "");
    }

    // what RoyalRegenPlugin.zoneAt did before the index
    private static Zone linear(List<Zone> zones, String world, int x, int y, int z) {
        for (Zone zone : zones) {
            if (zone.contains(world, x, y, z)) {
                return zone;
            }
        }
        return null;
    }

    @Test
    void findsTheZoneAndNothingOutsideIt() {
        Zone mine = cornered("mine", "hub", 200, 10, 200, 260, 60, 260);
        ZoneIndex index = ZoneIndex.of(List.of(mine));
        assertSame(mine, index.at("hub", 200, 10, 200));
        assertSame(mine, index.at("hub", 260, 60, 260));
        assertSame(mine, index.at("hub", 230, 30, 230));
        assertNull(index.at("hub", 261, 30, 230));
        assertNull(index.at("hub", 230, 61, 230));
        assertNull(index.at("hub", 230, 9, 230));
        assertNull(index.at("survival", 230, 30, 230));
    }

    @Test
    void worldNamesIgnoreCaseAsZoneContainsDoes() {
        Zone mine = cornered("mine", "Hub", 0, 0, 0, 5, 5, 5);
        assertSame(mine, ZoneIndex.of(List.of(mine)).at("hub", 1, 1, 1));
    }

    @Test
    void negativeCoordinatesAndChunkEdges() {
        Zone zone = cornered("neg", "hub", -17, -64, -1, -16, 0, 0);
        ZoneIndex index = ZoneIndex.of(List.of(zone));
        assertSame(zone, index.at("hub", -17, -10, -1));
        assertSame(zone, index.at("hub", -16, -10, 0));
        assertNull(index.at("hub", -15, -10, 0));
        assertNull(index.at("hub", -18, -10, 0));
        assertNull(index.at("hub", -16, -10, 1));
    }

    @Test
    void overlapsResolveToTheFirstListedLikeTheOldScan() {
        Zone world = wholeWorld("crops", "hub");
        Zone farm = cornered("farm", "hub", 0, 0, 0, 100, 100, 100);
        Zone huge = cornered("huge", "hub", -50_000, 0, -50_000, 50_000, 100, 50_000);
        assertTrue(ZoneIndex.chunkCount(huge) > ZoneIndex.MAX_INDEXED_CHUNKS);

        assertSame(farm, ZoneIndex.of(List.of(farm, world, huge)).at("hub", 5, 5, 5));
        assertSame(world, ZoneIndex.of(List.of(world, farm, huge)).at("hub", 5, 5, 5));
        assertSame(huge, ZoneIndex.of(List.of(huge, farm, world)).at("hub", 5, 5, 5));
        assertSame(world, ZoneIndex.of(List.of(farm, world, huge)).at("hub", 5, 500, 5));
    }

    @Test
    void emptyIndexFindsNothing() {
        assertNull(ZoneIndex.of(List.of()).at("hub", 0, 0, 0));
    }

    @Test
    void agreesWithALinearScanEverywhere() {
        Random random = new Random(42);
        List<Zone> zones = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String world = random.nextBoolean() ? "hub" : "survival";
            int x = random.nextInt(800) - 400;
            int z = random.nextInt(800) - 400;
            int y = random.nextInt(200) - 64;
            zones.add(cornered("z" + i, world, x, y, z,
                    x + random.nextInt(120), y + random.nextInt(60), z + random.nextInt(120)));
        }
        zones.add(17, wholeWorld("everything", "survival"));
        ZoneIndex index = ZoneIndex.of(zones);
        for (int i = 0; i < 200_000; i++) {
            String world = random.nextBoolean() ? "hub" : "survival";
            int x = random.nextInt(1100) - 550;
            int y = random.nextInt(300) - 80;
            int z = random.nextInt(1100) - 550;
            assertEquals(linear(zones, world, x, y, z), index.at(world, x, y, z),
                    () -> "at " + world + " " + x + "," + y + "," + z);
        }
    }
}
