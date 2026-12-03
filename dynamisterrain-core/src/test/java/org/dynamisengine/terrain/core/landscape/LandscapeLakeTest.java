package org.dynamisengine.terrain.core.landscape;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.dynamisengine.terrain.api.descriptor.BlendMode;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.junit.jupiter.api.Test;

class LandscapeLakeTest {
    private static final LandscapeRecipe.Region STUDY = new LandscapeRecipe.Region(-8, -8, 8, 8);

    private static LandscapeRecipe recipe(LandscapeRecipe.Region region, LandscapeLake.Placement placement, float level) {
        return LandscapeBuilder.create(783L).baseElevation(117)
            .lake(new LandscapeLake("high lake", region, placement, level)).build();
    }

    private static LandscapeStamp stamp(long x, long z, float[] heights, int width, int height) {
        return new LandscapeStamp(x, z, HeightmapData.ofR32F(heights, width, height), BlendMode.SET, 1);
    }

    private static LandscapeStamp bowl() {
        float[] ground = new float[17 * 17];
        for (int z = -8; z <= 8; z++) {
            for (int x = -8; x <= 8; x++) {
                int distance = Math.max(Math.abs(x), Math.abs(z));
                float h = distance < 4 ? 110 : distance == 4 ? 125 : 105;
                ground[(z + 8) * 17 + x + 8] = (x == 4 && z == 0) ? 117 : h;
            }
        }
        return stamp(0, 0, ground, 17, 17);
    }

    @Test
    void findsTheLowestPassAndKeepsDisconnectedLowGroundDry() {
        var edits = List.of(bowl());
        var landscape = recipe(STUDY, new LandscapeLake.Site(0, 0), 120).prepare(edits);
        var lake = landscape.lake().orElseThrow();
        assertEquals(117, lake.spillElevation());
        assertEquals(new LakeWater.Point(4, 0), lake.outlet());
        assertEquals(117, lake.level());
        assertEquals(3, lake.shortfall());
        assertFalse(lake.holdsRequestedLevel());
        assertEquals(7, lake.depthAt(0, 0));
        assertEquals(0, lake.depthAt(6, 0));
        assertTrue(lake.isShoreSample(4, 0));
        assertFalse(lake.isShoreSample(6, 0));
        assertEquals(0, lake.depthAt(200, 0));

        var search = recipe(STUDY, new LandscapeLake.Search(), 116).prepare(edits).lake().orElseThrow();
        assertTrue(search.holdsRequestedLevel());
        assertEquals(49, search.wetSamples());
        assertEquals(0, search.depthAt(6, 0));
    }

    @Test
    void postLandformEditsReopenAnOutletAndLowerTheStandingLake() {
        var recipe = recipe(STUDY, new LandscapeLake.Site(0, 0), 120);
        var original = recipe.prepare(List.of(bowl()));
        var edited = recipe.prepare(List.of(bowl(), stamp(-4, 1, new float[] {114}, 1, 1)));
        assertEquals(114, edited.lake().orElseThrow().level());
        assertEquals(new LakeWater.Point(-4, 1), edited.lake().orElseThrow().outlet());
        assertEquals(117, original.lake().orElseThrow().level());
        assertEquals(0, edited.lake().orElseThrow().depthAt(-5, 1));
    }

    @Test
    void aDrainingMountainsideCannotHoldAStandingLake() {
        float[] hillside = new float[17 * 17];
        for (int i = 0; i < hillside.length; i++) hillside[i] = 900 + (i % 17) * 5;
        for (var placement : List.of(new LandscapeLake.Site(0, 0), new LandscapeLake.Search())) {
            var lake = recipe(STUDY, placement, 1000).prepare(List.of(stamp(0, 0, hillside, 17, 17))).lake().orElseThrow();
            assertFalse(lake.holdsRequestedLevel());
            assertEquals(0, lake.wetSamples());
        }
    }

    @Test
    void diagonalEscapeUsesTheSaddleOfTheBilinearGround() {
        var region = new LandscapeRecipe.Region(0, 0, 2, 2);
        float[] grid = {100, 124, 124, 124, 100, 124, 124, 124, 124};
        var landscape = recipe(region, new LandscapeLake.Site(1, 1), 120)
            .prepare(List.of(stamp(1, 1, grid, 3, 3)));
        var water = landscape.lake().orElseThrow();
        assertEquals(112, water.spillElevation());
        assertEquals(new LakeWater.Point(0.5, 0.5), water.outlet());
        assertEquals(0, water.depthAt(0.25, 0.25));
        assertEquals(3, water.depthAt(0.75, 0.75));
        assertEquals(0, water.depthAt(0.5, 0.5));
    }

    @Test
    void searchPrefersABasinThatCanHoldTheLevelOverADeeperLeakingBasin() {
        var region = new LandscapeRecipe.Region(0, 0, 6, 4);
        float[] ground = {
            0, 0, 0, 0, 0, 0, 0,
            0, 8, 8, 12, 12, 12, 0,
            0, 8, -9, 12, 7, 12, 0,
            0, 8, 8, 12, 12, 12, 0,
            0, 0, 0, 0, 0, 0, 0
        };
        var edit = List.of(stamp(3, 2, ground, 7, 5));
        var searched = recipe(region, new LandscapeLake.Search(), 10).prepare(edit).lake().orElseThrow();
        assertEquals(new LakeWater.Point(4, 2), searched.site());
        assertTrue(searched.holdsRequestedLevel());
        assertEquals(0, searched.depthAt(2, 2));
        var leaking = recipe(region, new LandscapeLake.Site(2, 2), 10).prepare(edit).lake().orElseThrow();
        assertTrue(leaking.depthAt(2, 2) > searched.depthAt(4, 2));
        assertFalse(leaking.holdsRequestedLevel());
    }

    @Test
    void fractionalOutletAndWaterDepthSurviveDistantWorldOrigins() {
        long x = 100_000_000, z = -200_000_000;
        var region = new LandscapeRecipe.Region(x, z, x + 2, z + 2);
        float[] ground = {100, 124, 124, 124, 100, 124, 124, 124, 124};
        var lake = recipe(region, new LandscapeLake.Site(x + 1, z + 1), 120)
            .prepare(List.of(stamp(x + 1, z + 1, ground, 3, 3))).lake().orElseThrow();
        assertEquals(new LakeWater.Point(x + 0.5, z + 0.5), lake.outlet());
        assertEquals(3, lake.depthAt(x + 0.75, z + 0.75));
        assertEquals(0, lake.depthAt(x + 0.25, z + 0.25));
    }

    @Test
    void earthworksRespectTheBoundaryCutAndFillAndLeaveAThreeMetreShortfallWithCutAlone() {
        var domain = new LandscapeRecipe.Region(-12, -12, 12, 12);
        for (float fill : new float[] {0, 2, 8}) {
            var ellipse = new LandscapeLake.Ellipse(0, 0, 8, 8, 4, 100, 125, 7, fill);
            var landscape = recipe(domain, ellipse, 120).prepare(List.of());
            var surface = landscape.evaluate(-12, -12, 25, 25);
            var water = surface.lake().orElseThrow();
            assertEquals(110, surface.heightAt(0, 0));
            for (int z = -12; z <= 12; z++) {
                for (int x = -12; x <= 12; x++) {
                    float h = surface.heightAt(x, z);
                    assertTrue(h >= 110 && h <= 117 + fill);
                    if (Math.hypot(x, z) >= 8) assertEquals(117, h);
                }
            }
            assertEquals(Math.max(0, 3 - fill), water.shortfall());
            assertEquals(fill >= 3, water.holdsRequestedLevel());
        }
    }

    @Test
    void raisingWaterMovesTheSharedShorelineWithIdenticalGroundInEitherTileOrder() {
        var lake = new LandscapeLake("seam lake", new LandscapeRecipe.Region(160, 64, 352, 192),
            new LandscapeLake.Ellipse(256, 128, 66, 45, 28, 15, 38, 45, 35), 22);
        var recipe = LandscapeBuilder.create(783L).baseElevation(30)
            .rollingHills("lake hills", new LandscapeRecipe.Region(-64, -64, 580, 320), 80, 32, 24)
            .lake(lake).build();
        var low = recipe.prepare(List.of());
        var high = low.withWaterLevel(32);
        var reference = high.evaluate(0, 0, 513, 257);
        var highWater = high.lake().orElseThrow();
        var lowWater = low.lake().orElseThrow();
        assertTrue(highWater.holdsRequestedLevel());
        assertTrue(highWater.wetSamples() > lowWater.wetSamples());
        assertEquals(0, low.withWaterLevel(12).lake().orElseThrow().wetSamples());
        assertArrayEquals(reference.copyHeightmap().pixels(), low.evaluate(0, 0, 513, 257).copyHeightmap().pixels());
        assertArrayEquals(reference.normals(), low.evaluate(0, 0, 513, 257).normals());

        boolean seamFlooded = false;
        for (int first : new int[] {0, 256}) {
            for (int start : new int[] {first, 256 - first}) {
                var tile = high.evaluate(start, 0, 257, 257);
                var independentlyLoaded = recipe.evaluate(start, 0, 257, 257).lake().orElseThrow();
                for (int z = 0; z < 257; z++) {
                    assertEquals(reference.heightAt(256, z), tile.heightAt(256, z));
                    for (int x = start; x <= start + 256; x++) {
                        assertEquals(lowWater.depthAt(x, z), independentlyLoaded.depthAt(x, z));
                        assertEquals(lowWater.coverAt(x, z), independentlyLoaded.coverAt(x, z));
                    }
                    seamFlooded |= highWater.isWetSample(256, z) && !lowWater.isWetSample(256, z);
                }
            }
        }
        assertTrue(seamFlooded);
        // A stamp on the shaped bed is applied last.
        var edited = recipe.prepare(List.of(stamp(256, 128, new float[] {19}, 1, 1)));
        assertEquals(19, edited.evaluate(256, 128, 1, 1).heightAt(256, 128));
    }

    @Test
    void validatesAuthorInputsAndKeepsLegacyRecipesDry() {
        assertThrows(IllegalArgumentException.class, () -> new LandscapeLake("lake", STUDY, new LandscapeLake.Site(8, 2), 10));
        var wide = new LandscapeLake.Ellipse(0, 0, 8, 2, 1, 1, 4, 3, 2);
        assertThrows(IllegalArgumentException.class, () -> new LandscapeLake("lake", STUDY, wide, 3));
        assertThrows(IllegalArgumentException.class, () -> recipe(STUDY, new LandscapeLake.Search(), Float.NaN));
        var legacy = LandscapeBuilder.create(73).build().evaluate(1, 2, 9, 11);
        assertTrue(legacy.lake().isEmpty());
    }
}
