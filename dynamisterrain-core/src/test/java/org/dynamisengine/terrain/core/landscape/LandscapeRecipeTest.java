package org.dynamisengine.terrain.core.landscape;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import org.dynamisengine.terrain.api.descriptor.BlendMode;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.junit.jupiter.api.Test;

class LandscapeRecipeTest {
    private static final LandscapeRecipe.Region REGION = new LandscapeRecipe.Region(-50, -20, 550, 280);
    private static final long WORLD_SEED = 0x52fa12ab1286651cL;

    @Test
    void bothLoadOrdersMatchTheWholeWindowBeforeAndAfterASeamStamp() {
        final LandscapeRecipe recipe = hills(WORLD_SEED, REGION).build();
        final float[] ramp = new float[9 * 7];
        for (int i = 0; i < ramp.length; i++) {
            ramp[i] = (i % 9) + (i / 9) * 0.5f;
        }
        final LandscapeStamp stamp = new LandscapeStamp(255, 128, HeightmapData.ofR32F(ramp, 9, 7), BlendMode.ADD, 1f);
        final LandscapeTile base = recipe.evaluate(0, 0, 513, 257);
        final LandscapeTile edited = recipe.evaluate(0, 0, 513, 257, List.of(stamp));
        assertEquals(base.heightAt(256, 128) + 6.5f, edited.heightAt(256, 128));
        assertNotEquals(base.normals()[(128 * 513 + 256) * 3], edited.normals()[(128 * 513 + 256) * 3]);
        for (boolean withEdit : List.of(false, true)) {
            final var edits = withEdit ? List.of(stamp) : List.<LandscapeStamp>of();
            final LandscapeTile reference = withEdit ? edited : base;
            final float[] referenceHeights = reference.copyHeightmap().pixels();
            final float[] referenceNormals = reference.normals();
            for (int first : new int[] {0, 256}) {
                for (int start : new int[] {first, 256 - first}) {
                    final LandscapeTile tile = recipe.evaluate(start, 0, 257, 257, edits);
                    final float[] heights = tile.copyHeightmap().pixels();
                    final float[] normals = tile.normals();
                    for (int z = 0; z < 257; z++) {
                        final int src = z * 513 + start;
                        final int dst = z * 257;
                        assertEquals(-1, Arrays.mismatch(referenceHeights, src, src + 257, heights, dst, dst + 257));
                        assertEquals(-1, Arrays.mismatch(referenceNormals, src * 3, (src + 257) * 3,
                            normals, dst * 3, (dst + 257) * 3));
                    }
                }
            }
        }
    }

    @Test
    void namedSeedsSurviveFeatureInsertionAndUseTheHighWorldSeedBits() {
        final var builder = hills(WORLD_SEED, REGION);
        final LandscapeRecipe first = builder.build();
        final LandscapeRecipe second = builder.rollingHills("far hillside",
            new LandscapeRecipe.Region(10000, 10000, 10100, 10100), 20, 40, 10).build();
        assertEquals(1, first.hills().size());
        assertEquals(first.featureSeed("lake hills"), second.featureSeed("lake hills"));
        assertNotEquals(first.featureSeed("lake hills"), first.featureSeed("bank forest"));
        assertArrayEquals(first.evaluate(0, 0, 9, 9).copyHeightmap().pixels(),
            second.evaluate(0, 0, 9, 9).copyHeightmap().pixels());
        assertNotEquals(first.featureSeed("lake hills"), hills(WORLD_SEED ^ (1L << 40), REGION).build().featureSeed("lake hills"));
        assertThrows(IllegalArgumentException.class, () -> builder.rollingHills("lake hills", REGION, 10, 5, 1));
    }

    @Test
    void distantNegativeWindowsRetainOneMetreDetail() {
        final long x = -(1L << 35);
        final long z = 1L << 34;
        final var recipe = hills(WORLD_SEED, new LandscapeRecipe.Region(x - 40, z - 40, x + 80, z + 80)).build();
        final var whole = recipe.evaluate(x, z, 33, 5);
        final var right = recipe.evaluate(x + 16, z, 17, 5);
        assertNotEquals(whole.heightAt(x + 16, z + 2), whole.heightAt(x + 17, z + 2));
        assertEquals(whole.heightAt(x + 16.5, z + 2.5), right.heightAt(x + 16.5, z + 2.5));
    }

    @Test
    void regionBlendsIntoTheBaseAndAStampOneSampleOutsideAWindowChangesItsNormal() {
        final var recipe = hills(WORLD_SEED, REGION).build();
        assertEquals(20f, recipe.evaluate(-50, 5, 1, 1).heightAt(-50, 5));
        assertEquals(20f, recipe.evaluate(-60, 5, 1, 1).heightAt(-60, 5));
        final LandscapeTile before = recipe.evaluate(0, 0, 3, 3);
        final HeightmapData source = HeightmapData.ofR32F(new float[] {8f}, 1, 1);
        final var edit = new LandscapeStamp(3, 1, source, BlendMode.ADD, 1f);
        source.setPixel(0, 0, 0f);
        final LandscapeTile after = recipe.evaluate(0, 0, 3, 3, List.of(edit));
        assertArrayEquals(before.copyHeightmap().pixels(), after.copyHeightmap().pixels());
        assertNotEquals(before.normals()[(3 + 2) * 3], after.normals()[(3 + 2) * 3]);
    }

    private static LandscapeBuilder hills(final long seed, final LandscapeRecipe.Region region) {
        return LandscapeBuilder.create(seed).baseElevation(20f).rollingHills("lake hills", region, 72f, 24f, 12f);
    }
}
