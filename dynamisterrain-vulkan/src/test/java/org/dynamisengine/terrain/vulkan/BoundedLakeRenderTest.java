package org.dynamisengine.terrain.vulkan;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.dynamisengine.terrain.api.descriptor.HeightmapDesc;
import org.dynamisengine.terrain.api.descriptor.HeightmapFormat;
import org.dynamisengine.terrain.core.builder.TerrainDescriptorBuilder;
import org.dynamisengine.terrain.core.landscape.LakeWater;
import org.dynamisengine.terrain.core.landscape.LandscapeBuilder;
import org.dynamisengine.terrain.core.landscape.LandscapeLake;
import org.dynamisengine.terrain.core.landscape.LandscapeRecipe;
import org.dynamisengine.vectrix.core.Matrix4f;
import org.dynamisengine.terrain.vulkan.material.TerrainMaterialDescriptorSets;
import org.dynamisengine.terrain.vulkan.water.WaterDescriptorSets;
import org.dynamisengine.terrain.vulkan.water.WaterRenderPass;
import org.junit.jupiter.api.Test;

class BoundedLakeRenderTest {
    @Test
    void waterAndShoreUseConnectedCoverageAtTheRetainedLevelForEachTile() {
        var lake = new LandscapeLake("upland lake", new LandscapeRecipe.Region(90, -30, 110, -10),
            new LandscapeLake.Ellipse(100, -20, 8, 8, 4, 100, 125, 7, 2), 120);
        var landscape = LandscapeBuilder.create(1).baseElevation(117).lake(lake).build().prepare(List.of());
        var water = landscape.lake().orElseThrow();
        var wetTile = landscape.evaluate(100, -24, 9, 9);
        var dryTile = landscape.evaluate(140, -24, 9, 9);
        var desc = TerrainDescriptorBuilder.create().id("lake")
            .heightmap(new HeightmapDesc(HeightmapFormat.R32F, "", 9, 9)).build();
        var memory = new InMemoryGpuMemoryOps();
        var wet = TerrainGpuContext.allocate(0, memory, desc);
        var dry = TerrainGpuContext.allocate(0, memory, desc);
        var materials = TerrainMaterialDescriptorSets.create(0, wet, null, 0, 0, 2);
        var sets = WaterDescriptorSets.create(new InMemoryGpuMemoryOps(), 0, 0, 0, 0, 0, 0, 2);
        var pass = WaterRenderPass.create(0, 0, memory);

        try {
            wet.uploadLandscapeTile(wetTile, 0);
            dry.uploadLandscapeTile(dryTile, 0);
            sets.writeLakeTile(wet, 1.5f, 7, 0);
            sets.writeLakeTile(dry, 1.5f, 8, 1);
            var coverage = wet.lakeSurface().coverage();
            assertEquals(1, coverage.bytesPerPixel());
            assertEquals(coverage.handle(), materials.lakeCoverageImage());
            assertEquals(coverage.handle(), sets.lakeBinding(0).coverageImage());
            assertEquals(wet.heightmapTexture().handle(), sets.lakeBinding(0).groundImage());
            assertTrue(sets.lakeBinding(0).hasWater());
            assertFalse(sets.lakeBinding(1).hasWater());
            assertArrayEquals(new byte[81], dry.lakeSurface().coverage().data());
            boolean hasShore = false;
            for (int z = 0; z < 9; z++) {
                for (int x = 0; x < 9; x++) {
                    byte sample = coverage.data()[z * 9 + x];
                    assertEquals(water.coverAt(100 + x, -24 + z), sample);
                    hasShore |= sample == LakeWater.SHORE;
                }
            }
            assertTrue(hasShore);
            var ubo = ByteBuffer.wrap(sets.waterUboBytes(0)).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(119f, ubo.getFloat(0));
            assertEquals(100f, ubo.getFloat(28));
            assertEquals(-24f, ubo.getFloat(44));
            assertEquals(8f, ubo.getFloat(52));
            assertEquals(8f, ubo.getFloat(56));
            var matrix = new Matrix4f();
            pass.record(0, sets, matrix, matrix, 0);
            pass.record(0, sets, matrix, matrix, 1);
            assertEquals(1, pass.recordedCalls());

            byte[] originalBed = wet.heightmapTexture().data().clone();
            wet.uploadLandscapeTile(landscape.withWaterLevel(109).evaluate(100, -24, 9, 9), 0);
            sets.writeLakeTile(wet, 1.5f, 9, 0);
            assertEquals(coverage.handle(), sets.lakeBinding(0).coverageImage());
            assertFalse(sets.lakeBinding(0).hasWater());
            assertArrayEquals(new byte[81], coverage.data());
            assertArrayEquals(originalBed, wet.heightmapTexture().data());

            wet.uploadHeightmap(wetTile.copyHeightmap(), 0);
            assertEquals(0, materials.lakeCoverageImage());
            assertThrows(IllegalArgumentException.class, () -> sets.writeLakeTile(wet, 1, 1, 0));
            sets.writeWaterUbo(null, 0, 8, 8, 0);
            assertNull(sets.lakeBinding(0));
            assertFalse(sets.lakeBinding(1).hasWater());
            pass.record(0, sets, matrix, matrix, 0);
            assertEquals(2, pass.recordedCalls());
        } finally {
            pass.destroy();
            sets.destroy();
            materials.destroy();
            wet.destroy();
            dry.destroy();
        }
    }
}
