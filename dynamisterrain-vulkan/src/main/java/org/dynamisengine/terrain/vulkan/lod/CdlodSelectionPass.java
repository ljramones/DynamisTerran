package org.dynamisengine.terrain.vulkan.lod;

import java.util.ArrayList;
import java.util.List;
import org.dynamisengine.vectrix.core.Vector3f;

import static org.dynamisengine.vectrix.core.Math.clamp;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;
import org.dynamisengine.terrain.core.lod.CdlodPatch;
import org.dynamisengine.terrain.vulkan.GpuMemoryOps;
import org.dynamisengine.terrain.vulkan.TerrainGpuContext;

public final class CdlodSelectionPass {
    private final long device;
    private final GpuMemoryOps memoryOps;

    private CdlodSelectionPass(final long device, final GpuMemoryOps memoryOps) {
        this.device = device;
        this.memoryOps = memoryOps;
    }

    public static CdlodSelectionPass create(final long device, final GpuMemoryOps memoryOps) {
        return new CdlodSelectionPass(device, memoryOps);
    }

    public void select(
        final long commandBuffer,
        final TerrainGpuLodResources lodResources,
        final TerrainGpuContext ctx,
        final CdlodSelectionUbo ubo,
        final int totalPatchCount
    ) {
        final List<CdlodPatch> visible = new ArrayList<>();
        final List<Float> morphs = new ArrayList<>();

        final int count = Math.min(totalPatchCount, lodResources.patchList().size());
        for (int i = 0; i < count; i++) {
            final CdlodPatch patch = lodResources.patchList().get(i);
            final float cx = patch.centerX();
            final float cz = patch.centerZ();
            final float cy = HeightmapOps.heightAt(
                ctx.heightmapData(),
                cx,
                cz,
                ctx.worldScale()
            );
            final float radius = (float) Math.sqrt((patch.worldWidth() * 0.5f) * (patch.worldWidth() * 0.5f)
                + (patch.worldDepth() * 0.5f) * (patch.worldDepth() * 0.5f)
                + (Math.max(1.0f, patch.maxHeight() - patch.minHeight()) * Math.max(1.0f, patch.maxHeight() - patch.minHeight())));

            final float worldX = (float) (ctx.originX() + (double) cx);
            final float worldZ = (float) (ctx.originZ() + (double) cz);
            if (frustumCull(ubo.frustumPlanes(), worldX, cy, worldZ, radius)) {
                continue;
            }

            final var camera = ubo.cameraPos();
            final float dist = Vector3f.distance(camera.x(), camera.y(), camera.z(), worldX, cy, worldZ);
            final float lodSwitchDist = Math.max(patch.worldWidth(), patch.worldDepth()) * (1 << patch.lodLevel());
            final float mStart = lodSwitchDist * ubo.morphStart();
            final float mEnd = lodSwitchDist * ubo.morphEnd();
            final float morph = clamp(0.0f, 1.0f, (dist - mStart) / Math.max(0.0001f, mEnd - mStart));

            visible.add(patch);
            morphs.add(morph);
        }

        final float[] outMorphs = new float[morphs.size()];
        for (int i = 0; i < morphs.size(); i++) {
            outMorphs[i] = morphs.get(i);
        }
        lodResources.setSelectionOutput(visible, outMorphs, visible.size());
    }

    public void destroy() {
        // No-op for scaffold pass.
    }

    private static boolean frustumCull(final float[] planes, final float x, final float y, final float z, final float radius) {
        if (planes == null || planes.length < 24) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            final int p = i * 4;
            final float d = planes[p] * x + planes[p + 1] * y + planes[p + 2] * z + planes[p + 3];
            if (d < -radius) {
                return true;
            }
        }
        return false;
    }
}
