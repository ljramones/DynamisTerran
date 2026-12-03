package org.dynamisengine.terrain.vulkan.lod;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;
import org.dynamisengine.terrain.core.lod.CdlodPatch;
import org.dynamisengine.terrain.vulkan.GpuMemoryOps;
import org.dynamisengine.terrain.vulkan.TerrainGpuContext;

public final class CdlodTessellationPass {
    private final long device;
    private final GpuMemoryOps memoryOps;

    private CdlodTessellationPass(final long device, final GpuMemoryOps memoryOps) {
        this.device = device;
        this.memoryOps = memoryOps;
    }

    public static CdlodTessellationPass create(final long device, final GpuMemoryOps memoryOps) {
        return new CdlodTessellationPass(device, memoryOps);
    }

    public void tessellate(
        final long commandBuffer,
        final TerrainGpuLodResources lodResources,
        final TerrainGpuContext ctx,
        final CdlodTessellationUbo ubo
    ) {
        final List<CdlodPatch> visible = lodResources.visiblePatches();
        final float[] morphs = lodResources.morphFactors();
        final int patchSize = ubo.patchSize();
        final int vertsPerPatch = patchSize * patchSize;

        final ByteBuffer vertices = ByteBuffer
            .allocate(Math.max(1, visible.size() * vertsPerPatch * 48))
            .order(ByteOrder.LITTLE_ENDIAN);
        final ByteBuffer draws = ByteBuffer
            .allocate(Math.max(1, visible.size() * 16))
            .order(ByteOrder.LITTLE_ENDIAN);

        for (int p = 0; p < visible.size(); p++) {
            final CdlodPatch patch = visible.get(p);
            final float morph = morphs[Math.min(p, morphs.length - 1)];
            final float stepX = patch.worldWidth() / Math.max(1f, patchSize - 1f);
            final float stepZ = patch.worldDepth() / Math.max(1f, patchSize - 1f);

            for (int z = 0; z < patchSize; z++) {
                for (int x = 0; x < patchSize; x++) {
                    final float wx = patch.worldX() + x * stepX;
                    final float wz = patch.worldZ() + z * stepZ;

                    float h = HeightmapOps.heightAt(ctx.heightmapData(), wx, wz, ubo.worldScale());

                    final float coarserStepX = stepX * 2.0f;
                    final float coarserStepZ = stepZ * 2.0f;
                    final float snapX = (float) Math.floor(wx / Math.max(0.0001f, coarserStepX)) * coarserStepX;
                    final float snapZ = (float) Math.floor(wz / Math.max(0.0001f, coarserStepZ)) * coarserStepZ;
                    final float snapH = HeightmapOps.heightAt(ctx.heightmapData(), snapX, snapZ, ubo.worldScale());
                    h = h + (snapH - h) * morph;

                    final float u = wx / Math.max(1f, ubo.terrainWorldSizeX());
                    final float v = wz / Math.max(1f, ubo.terrainWorldSizeZ());

                    vertices.putFloat((float) (ctx.originX() + (double) wx));
                    vertices.putFloat(h);
                    vertices.putFloat((float) (ctx.originZ() + (double) wz));
                    vertices.putFloat(0f);
                    putNormal(vertices, ctx, wx, wz, ubo.worldScale());
                    vertices.putFloat(0f);
                    vertices.putFloat(u);
                    vertices.putFloat(v);
                    vertices.putFloat(morph);
                    vertices.putFloat(0f);
                }
            }

            draws.putInt(vertsPerPatch);
            draws.putInt(1);
            draws.putInt(p * vertsPerPatch);
            draws.putInt(0);
        }

        lodResources.setTessellationOutput(vertices.array(), draws.array());
    }

    public void destroy() {
        // No-op for scaffold pass.
    }

    private static void putNormal(
        final ByteBuffer vertices, final TerrainGpuContext ctx, final float x, final float z, final float spacing
    ) {
        final float[] normals = ctx.normalData();
        final var ground = ctx.heightmapData();
        final float nx;
        final float ny;
        final float nz;
        if (normals == null) {
            nx = HeightmapOps.heightAt(ground, x - spacing, z, spacing) - HeightmapOps.heightAt(ground, x + spacing, z, spacing);
            ny = 2f * spacing;
            nz = HeightmapOps.heightAt(ground, x, z - spacing, spacing) - HeightmapOps.heightAt(ground, x, z + spacing, spacing);
        } else {
            final float tx = Math.clamp(x / spacing, 0f, ground.width() - 1f);
            final float tz = Math.clamp(z / spacing, 0f, ground.height() - 1f);
            final int x0 = (int) tx;
            final int z0 = (int) tz;
            final int x1 = Math.min(x0 + 1, ground.width() - 1);
            final int z1 = Math.min(z0 + 1, ground.height() - 1);
            final int top = (z0 * ground.width() + x0) * 3;
            final int right = (x1 - x0) * 3;
            final int down = (z1 - z0) * ground.width() * 3;
            nx = normalComponent(normals, top, right, down, tx - x0, tz - z0);
            ny = normalComponent(normals, top + 1, right, down, tx - x0, tz - z0);
            nz = normalComponent(normals, top + 2, right, down, tx - x0, tz - z0);
        }
        final float invLen = invSqrt(nx * nx + ny * ny + nz * nz);
        vertices.putFloat(nx * invLen);
        vertices.putFloat(ny * invLen);
        vertices.putFloat(nz * invLen);
    }

    private static float normalComponent(
        final float[] values, final int i, final int right, final int down, final float x, final float z
    ) {
        final float top = values[i] + (values[i + right] - values[i]) * x;
        final float bottom = values[i + down] + (values[i + down + right] - values[i + down]) * x;
        return top + (bottom - top) * z;
    }

    private static float invSqrt(final float v) {
        if (v <= 0f) {
            return 0f;
        }
        return 1.0f / (float) Math.sqrt(v);
    }
}
