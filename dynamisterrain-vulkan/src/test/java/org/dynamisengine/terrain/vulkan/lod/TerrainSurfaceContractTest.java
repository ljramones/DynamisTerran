package org.dynamisengine.terrain.vulkan.lod;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.dynamisengine.terrain.api.descriptor.BlendMode;
import org.dynamisengine.terrain.api.descriptor.HeightmapDesc;
import org.dynamisengine.terrain.api.descriptor.HeightmapFormat;
import org.dynamisengine.terrain.api.descriptor.ProceduralDesc;
import org.dynamisengine.terrain.api.descriptor.TerrainLodDesc;
import org.dynamisengine.terrain.api.descriptor.TessellationMode;
import org.dynamisengine.terrain.api.state.Vector3f;
import org.dynamisengine.terrain.core.builder.TerrainDescriptorBuilder;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;
import org.dynamisengine.terrain.core.landscape.LandscapeBuilder;
import org.dynamisengine.terrain.core.landscape.LandscapeLake;
import org.dynamisengine.terrain.core.landscape.LandscapeRecipe;
import org.dynamisengine.terrain.core.landscape.LandscapeStamp;
import org.dynamisengine.terrain.core.landscape.LandscapeTile;
import org.dynamisengine.terrain.core.lod.CdlodQuadTree;
import org.dynamisengine.vectrix.geometry.FrustumPlanes;
import org.dynamisengine.terrain.core.procedural.ProceduralHeightmapGenerator;
import org.dynamisengine.terrain.physics.collision.CollisionWorld;
import org.dynamisengine.terrain.physics.collision.TerrainCollisionManager;
import org.dynamisengine.terrain.vulkan.InMemoryGpuMemoryOps;
import org.dynamisengine.terrain.vulkan.TerrainGpuContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TerrainSurfaceContractTest {
    private static final int VERTEX_BYTES = 48;
    private static final float IMPORT_SCALE = 10f;

    @Test
    void importedAndEditedElevationsReachQueriesTexturesVerticesAndActiveShapes(@TempDir final Path dir) throws Exception {
        final ByteBuffer r16 = ByteBuffer.allocate(25 * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        r16.putShort(12 * Short.BYTES, (short) 0xffff);
        r16.putShort(3 * Short.BYTES, (short) 0x7fff);
        final Path input = Files.write(dir.resolve("ground.r16"), r16.array());
        final var imported = HeightmapOps.load(input, HeightmapFormat.R16, 5, 5, IMPORT_SCALE);
        assertEquals(10f * (32767f / 65535f), imported.pixelAt(3, 0));
        checkEdits(imported, 10f);

        final ByteBuffer r32 = ByteBuffer.allocate(25 * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        r32.putFloat(12 * Float.BYTES, -7.25f);
        final Path floats = Files.write(dir.resolve("ground.r32f"), r32.array());
        checkEdits(HeightmapOps.load(floats, HeightmapFormat.R32F, 5, 5, IMPORT_SCALE), -7.25f);
    }

    @Test
    void existingProceduralDescriptorRetainsItsSeededOutputAndMetreScale() {
        final var descriptor = new ProceduralDesc(123456789L, 4, 0.09f, 2, 1, List.of());
        final HeightmapData ground = ProceduralHeightmapGenerator.generate(descriptor, 5, 5, IMPORT_SCALE);
        assertEquals(-191521759, Arrays.hashCode(ground.pixels()));
        checkEdits(ground, 5.565056f);
    }

    private static void checkEdits(final HeightmapData ground, final float initial) {
        final var ctx = context(5, ground.format());
        final var world = new ShapeCapture();
        final var manager = TerrainCollisionManager.create(ground, 1f, IMPORT_SCALE, world);
        try {
            for (float expected : new float[] {initial, initial + 14f, initial - 18f}) {
                if (expected != initial) {
                    final var delta = HeightmapData.ofR32F(new float[] {expected - ground.pixelAt(2, 2)}, 1, 1);
                    HeightmapOps.applyStamp(ground, delta, BlendMode.ADD, 1f, 2, 2);
                }
                manager.update(new Vector3f(2, 0, 2));
                ctx.uploadHeightmap(ground, 0);
                final ByteBuffer texture = bytes(ctx.heightmapTexture().data());
                final ByteBuffer mesh = vertices(ctx, 5);
                final Shape shape = world.atOrigin(0, 0);
                assertEquals(Float.BYTES, ctx.heightmapTexture().bytesPerPixel());
                for (int z = 0; z < 5; z++) {
                    for (int x = 0; x < 5; x++) {
                        final int i = z * 5 + x;
                        final float y = HeightmapOps.heightAt(ground, x, z, 1f);
                        assertEquals(y, texture.getFloat(i * Float.BYTES));
                        assertEquals(y, mesh.getFloat(i * VERTEX_BYTES + 4));
                        assertEquals(y, shape.at(x, z));
                    }
                }
                assertEquals(expected, shape.at(2, 2), 0.000002f);
            }
        } finally {
            manager.destroy();
            ctx.destroy();
        }
        assertTrue(world.bodies.isEmpty());
        assertTrue(world.shapes.isEmpty());
    }

    @Test
    void baseAndEditedSeamReachBothTilesVertexAndCollisionBuffersInEitherLoadOrder() {
        final var recipe = LandscapeBuilder.create(783L).baseElevation(30f)
            .rollingHills("lake hills", new LandscapeRecipe.Region(-64, -64, 580, 320), 80f, 32f, 24f).build();
        final var stamp = new LandscapeStamp(256, 128,
            HeightmapData.ofR32F(new float[] {0, 2, 4, 3, 7, 5, 0, 1, 2}, 3, 3), BlendMode.ADD, 1f);
        for (int first : new int[] {0, 256}) {
            final var world = new ShapeCapture();
            final Map<Integer, TerrainCollisionManager> managers = new HashMap<>();
            final Map<Integer, TerrainGpuContext> contexts = new HashMap<>();
            try {
                for (boolean edited : new boolean[] {false, true}) {
                    final var edits = edited ? List.of(stamp) : List.<LandscapeStamp>of();
                    final var reference = recipe.evaluate(0, 0, 513, 257, edits);
                    assertEquals(edited ? 44.909573f : 37.909573f, reference.heightAt(256, 128));
                    final float[] normals = reference.normals();
                    for (int start : new int[] {first, 256 - first}) {
                        final var tile = recipe.evaluate(start, 0, 257, 257, edits);
                        final var ctx = contexts.computeIfAbsent(start, ignored -> context(257, HeightmapFormat.R32F));
                        ctx.uploadLandscapeTile(tile, 0);
                        if (edited) {
                            managers.get(start).replaceLandscapeTile(tile);
                        } else {
                            managers.put(start, TerrainCollisionManager.create(tile, world));
                        }
                        final var manager = managers.get(start);
                        manager.update(new Vector3f(256, 0, 128));
                        assertEquals(16, manager.activeChunkCount());
                        assertTrue(manager.hasCollisionAt(256, 128));
                        assertFalse(manager.hasCollisionAt(start - 1, 128));
                        checkSeam(start, vertices(ctx, 257), world, reference, normals);
                        final ByteBuffer packedNormals = bytes(ctx.normalMapTexture().data());
                        for (int z = 0; z < 257; z++) {
                            final int texel = (z * 257 + 256 - start) * 4;
                            final int normal = (z * 513 + 256) * 3;
                            assertEquals(normals[normal], packedNormals.getShort(texel) / 32767f, 1f / 32767f);
                            assertEquals(normals[normal + 2], packedNormals.getShort(texel + 2) / 32767f, 1f / 32767f);
                        }
                    }
                    assertEquals(32, world.bodies.size());
                }
            } finally {
                managers.values().forEach(TerrainCollisionManager::destroy);
                contexts.values().forEach(TerrainGpuContext::destroy);
            }
            assertTrue(world.bodies.isEmpty());
            assertTrue(world.shapes.isEmpty());
        }
    }

    @Test
    void openingAPassAcrossTheSharedBankUpdatesWaterVerticesAndCollision() {
        var lake = new LandscapeLake("seam lake", new LandscapeRecipe.Region(160, 64, 352, 192),
            new LandscapeLake.Ellipse(256, 128, 66, 45, 28, 15, 38, 45, 35), 32);
        var recipe = LandscapeBuilder.create(783L).baseElevation(30)
            .rollingHills("lake hills", new LandscapeRecipe.Region(-64, -64, 580, 320), 80, 32, 24)
            .lake(lake).build();
        float[] trench = new float[3 * 57];
        Arrays.fill(trench, 25f);
        var cut = new LandscapeStamp(256, 164, HeightmapData.ofR32F(trench, 3, 57), BlendMode.SET, 1);
        var original = recipe.prepare(List.of());
        var edited = recipe.prepare(List.of(cut));
        assertEquals(32, original.lake().orElseThrow().level());
        assertEquals(25, edited.lake().orElseThrow().level());
        var reference = edited.evaluate(0, 0, 513, 257);
        var normals = reference.normals();
        for (int start : new int[] {256, 0}) {
            var world = new ShapeCapture();
            var ctx = context(257, HeightmapFormat.R32F);
            var manager = TerrainCollisionManager.create(original.evaluate(start, 0, 257, 257), world);
            try {
                var camera = new Vector3f(256, 0, 128);
                manager.update(camera);
                var tile = edited.evaluate(start, 0, 257, 257);
                manager.replaceLandscapeTile(tile);
                manager.update(camera);
                ctx.uploadLandscapeTile(tile, 0);
                checkSeam(start, vertices(ctx, 257), world, reference, normals);
                for (int z = 0; z < 257; z++) {
                    int index = z * 257 + 256 - start;
                    assertEquals(edited.lake().orElseThrow().coverAt(256, z), ctx.lakeSurface().coverage().data()[index]);
                }
            } finally {
                manager.destroy();
                ctx.destroy();
            }
        }
    }

    @Test
    void partialCollisionChunksStopAtTheTileBoundary() {
        final var tile = LandscapeBuilder.create(0).baseElevation(-4f).build().evaluate(-70, 10, 68, 4);
        final var world = new ShapeCapture();
        final var manager = TerrainCollisionManager.create(tile, world);
        try {
            manager.update(new Vector3f(-70, 0, 10));
            assertEquals(2, manager.activeChunkCount());
            final Shape last = world.atOrigin(-6, 10);
            assertEquals(4, last.width());
            assertEquals(16, last.heights().length);
            assertEquals(-4f, last.at(3, 3));
            assertTrue(manager.hasCollisionAt(-3, 13));
            assertFalse(manager.hasCollisionAt(-2, 13));
        } finally {
            manager.destroy();
        }
    }

    private static void checkSeam(
        final int start, final ByteBuffer mesh, final ShapeCapture world, final LandscapeTile reference, final float[] normals
    ) {
        final int seam = 256 - start;
        final int chunkOriginX = start == 0 ? 192 : 256;
        for (int z = 0; z < 257; z++) {
            final int offset = (z * 257 + seam) * VERTEX_BYTES;
            final int chunkOriginZ = Math.min(z / 64, 3) * 64;
            final float expected = reference.heightAt(256, z);
            assertEquals(256f, mesh.getFloat(offset));
            assertEquals(expected, mesh.getFloat(offset + 4));
            assertEquals((float) z, mesh.getFloat(offset + 8));
            for (int c = 0; c < 3; c++) {
                assertEquals(normals[(z * 513 + 256) * 3 + c], mesh.getFloat(offset + 16 + c * 4), 0.000001f);
            }
            assertEquals(expected, world.atOrigin(chunkOriginX, chunkOriginZ).at(256 - chunkOriginX, z - chunkOriginZ));
        }
    }

    private static TerrainGpuContext context(final int side, final HeightmapFormat format) {
        final var descriptor = TerrainDescriptorBuilder.create().id("surface")
            .heightmap(new HeightmapDesc(format, "", side, side)).heightScale(IMPORT_SCALE).build();
        return TerrainGpuContext.allocate(0, new InMemoryGpuMemoryOps(), descriptor);
    }

    /** Read one full-resolution patch through selection and tessellation at zero morph. */
    private static ByteBuffer vertices(final TerrainGpuContext ctx, final int side) {
        final var memory = new InMemoryGpuMemoryOps();
        final var lod = TerrainGpuLodResources.allocate(0, memory, 1, side * side);
        final var settings = new TerrainLodDesc(1, TessellationMode.COMPUTE, 1f, side, 100f, 101f);
        final var tree = CdlodQuadTree.build(side, side, settings, ctx.heightmapData(), 1f, IMPORT_SCALE);
        final var localCamera = new Vector3f(side / 2f, 0, side / 2f);
        final var pipeline = TerrainLodPipeline.create(0, memory);
        try {
            lod.uploadPatchList(tree.select(localCamera, new FrustumPlanes(), 1f), 0);
            final var camera = new Vector3f(ctx.originX() + localCamera.x(), 0, ctx.originZ() + localCamera.z());
            final var selection = new CdlodSelectionUbo(null, camera, 1f, 100f, 101f, 1);
            final var tess = new CdlodTessellationUbo(1f, IMPORT_SCALE, side, side, side, side - 1, side - 1);
            pipeline.compute(0, lod, ctx, selection, tess, null, 0, 0, 1);
            assertEquals(0f, lod.morphFactors()[0]);
            return bytes(lod.terrainVertexBytes());
        } finally {
            pipeline.destroy();
            lod.destroy();
        }
    }

    private static ByteBuffer bytes(final byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    private record Shape(int width, float[] heights) {
        float at(final int x, final int z) {
            return heights[z * width + x];
        }
    }

    private record Body(float x, float z, long shape) {}

    private static final class ShapeCapture implements CollisionWorld {
        private final Map<Long, Shape> shapes = new HashMap<>();
        private final Map<Long, Body> bodies = new HashMap<>();
        private long nextId;

        Shape atOrigin(final int x, final int z) {
            return bodies.values().stream().filter(body -> body.x == x && body.z == z)
                .map(body -> shapes.get(body.shape)).findFirst().orElseThrow();
        }

        public long createHeightfieldShape(int cx, int cz, int width, int height, float[] heights, float scale) {
            assertEquals(1f, scale);
            assertEquals(width * height, heights.length);
            shapes.put(++nextId, new Shape(width, heights));
            return nextId;
        }

        public long createStaticBody(long shape, float x, float z) {
            bodies.put(++nextId, new Body(x, z, shape));
            return nextId;
        }

        public void removeRigidBody(long body) { assertNotNull(bodies.remove(body)); }

        public void destroyShape(long shape) { assertNotNull(shapes.remove(shape)); }
    }
}
