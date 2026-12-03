package org.dynamisengine.terrain.vulkan;

import org.dynamisengine.gpu.api.compute.GpuDevice;
import org.dynamisengine.gpu.api.compute.GpuResourceLease;
import org.dynamisengine.gpu.api.compute.ImageDescriptor.Format;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.dynamisengine.terrain.api.descriptor.SplatmapMode;
import org.dynamisengine.terrain.api.descriptor.TerrainDescriptor;
import org.dynamisengine.terrain.api.gpu.TerrainGpuResources;
import org.dynamisengine.terrain.core.flow.FlowMapData;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.landscape.LandscapeTile;
import org.dynamisengine.terrain.core.landscape.LakeWater;
import org.dynamisengine.terrain.vulkan.internal.gpu.TerrainGpuBackendAdapter;

public final class TerrainGpuContext {
    private final GpuMemoryOps memoryOps;
    private final TerrainGpuBackendAdapter gpuBackendAdapter;
    private final float worldScale;

    private GpuImage2D heightmapTexture;
    /** R8_UINT dry/shore/water samples. The ground image supplies sub-sample water depth. */
    public record LakeSurface(GpuImage2D coverage, double elevation, boolean hasWater, long nearestSampler) {
        public LakeSurface(GpuImage2D coverage, double elevation, boolean hasWater) { this(coverage, elevation, hasWater, 0); }
    }
    private LakeSurface lakeSurface;
    private GpuImage2D normalMapTexture;
    private GpuImage2D horizonMapTexture;
    private GpuImage2D flowMapTexture;
    private GpuImage2D splatmap0Texture;
    private GpuImage2D splatmap1Texture;
    private long sampler;

    private HeightmapData heightmapData;
    private FlowMapData flowMapData;
    private float[] normalData;
    private long originX;
    private long originZ;

    private TerrainGpuContext(
        final GpuMemoryOps memoryOps, final TerrainGpuBackendAdapter gpuBackendAdapter, final float worldScale
    ) {
        this.memoryOps = memoryOps;
        this.gpuBackendAdapter = gpuBackendAdapter;
        this.worldScale = worldScale;
    }

    /** Allocates this tile's images on the device and queue used by the renderer. */
    public static TerrainGpuContext allocate(GpuDevice renderer, TerrainDescriptor descriptor) {
        var memory = new DynamisGpuMemoryOps(renderer);
        return allocate(renderer.interop().nativeDevice().device(), memory, descriptor, GpuMemoryOps::createSampler);
    }

    public GpuMemoryOps memoryOps() { return memoryOps; }

    /** Close after the last external draw that uses this tile's published views completes. */
    public GpuResourceLease retainForDraw() { return memoryOps.retainForDraw(); }

    public static TerrainGpuContext allocate(final long device, final GpuMemoryOps memoryOps, final TerrainDescriptor descriptor) {
        return allocate(device, memoryOps, descriptor, GpuMemoryOps::createSampler);
    }

    static TerrainGpuContext allocate(
            final long device,
            final GpuMemoryOps memoryOps,
            final TerrainDescriptor descriptor,
            final TerrainGpuBackendAdapter gpuBackendAdapter) {
        final int width = descriptor.heightmap().width();
        final int height = descriptor.heightmap().height();

        final TerrainGpuBackendAdapter backendAdapter = java.util.Objects.requireNonNull(gpuBackendAdapter);

        final TerrainGpuContext ctx = new TerrainGpuContext(memoryOps, backendAdapter, descriptor.worldScale());
        try {
            ctx.heightmapTexture = memoryOps.createImage2D(width, height, Format.R32_FLOAT);
            ctx.normalMapTexture = memoryOps.createImage2D(width, height, Format.RG16_SNORM);
            ctx.horizonMapTexture = memoryOps.createImage2D(width, height, Format.RGBA8_UNORM);
            ctx.flowMapTexture = memoryOps.createImage2D(width, height, Format.R32_FLOAT);
            ctx.splatmap0Texture = memoryOps.createImage2D(width, height, Format.RGBA8_UNORM);
            if (descriptor.splatmap() != null && descriptor.splatmap().mode() != SplatmapMode.LAYERS_4) {
                ctx.splatmap1Texture = memoryOps.createImage2D(width, height, Format.RGBA8_UNORM);
            }
            ctx.sampler = ctx.gpuBackendAdapter.createSampler(memoryOps);
            return ctx;
        } catch (RuntimeException | Error failure) {
            ctx.destroy();
            throw failure;
        }
    }

    public void uploadHeightmap(final HeightmapData heightmap, final long commandBuffer) {
        uploadGround(heightmap);
        releaseLakeSurface();
    }

    private void uploadGround(final HeightmapData heightmap) {
        // The runtime texture is R32F in metres for every source encoding, including edited R16.
        this.heightmapTexture.upload(floatsToBytes(heightmap.pixels()));
        this.heightmapData = heightmap;
        this.normalData = null;
        this.originX = 0;
        this.originZ = 0;
    }

    /** Uploads a one-metre tile, including normals derived from the edited neighbouring ground. */
    public void uploadLandscapeTile(final LandscapeTile tile, final long commandBuffer) {
        if (this.worldScale != 1f) {
            throw new IllegalArgumentException("Recipe version 1 requires one-metre sample spacing");
        }
        if (tile.width() != this.heightmapTexture.width() || tile.height() != this.heightmapTexture.height()) {
            throw new IllegalArgumentException("Landscape window must match the allocated tile dimensions");
        }
        HeightmapData ground = tile.copyHeightmap();
        float[] normals = tile.normals();
        byte[] heightBytes = floatsToBytes(ground.pixels());
        byte[] normalBytes = packNormals(normals);
        var water = tile.lake().orElse(null);
        byte[] cover = water == null ? null : new byte[Math.multiplyExact(tile.width(), tile.height())];
        boolean hasWater = false;
        if (water != null) {
            for (int z = 0; z < tile.height(); z++) {
                for (int x = 0; x < tile.width(); x++) {
                    byte sample = water.coverAt(tile.firstX() + x, tile.firstZ() + z);
                    cover[z * tile.width() + x] = sample;
                    hasWater |= sample == LakeWater.WATER;
                }
            }
        }
        LakeSurface candidate = null;
        if (water != null) {
            var image = lakeSurface == null ? memoryOps.createImage2D(tile.width(), tile.height(), Format.R8_UINT) : lakeSurface.coverage();
            try {
                long nearest = lakeSurface == null ? memoryOps.createSampler(org.dynamisengine.gpu.api.compute.SamplerDescriptor.nearestClamp())
                        : lakeSurface.nearestSampler();
                candidate = new LakeSurface(image, water.level(), hasWater, nearest);
            } catch (RuntimeException | Error failure) {
                if (lakeSurface == null) memoryOps.destroyImage(image);
                throw failure;
            }
        }
        final LakeSurface next = candidate;
        try {
            memoryOps.uploadBatch(() -> {
                heightmapTexture.upload(heightBytes);
                normalMapTexture.upload(normalBytes);
                if (next != null) next.coverage().upload(cover);
            });
        } catch (RuntimeException | Error failure) {
            if (next != null && lakeSurface == null) {
                memoryOps.destroyImage(next.coverage());
                memoryOps.destroySampler(next.nearestSampler());
            }
            throw failure;
        }
        if (next == null) releaseLakeSurface();
        lakeSurface = next;
        heightmapData = ground;
        normalData = normals;
        originX = tile.firstX();
        originZ = tile.firstZ();
    }

    /** Null for existing descriptor and hills-only tiles. */
    public LakeSurface lakeSurface() {
        return this.lakeSurface;
    }

    private void releaseLakeSurface() {
        if (this.lakeSurface != null) {
            this.memoryOps.destroyImage(this.lakeSurface.coverage());
            this.memoryOps.destroySampler(this.lakeSurface.nearestSampler());
            this.lakeSurface = null;
        }
    }

    public long originX() {
        return this.originX;
    }

    public long originZ() {
        return this.originZ;
    }

    public float worldScale() {
        return this.worldScale;
    }

    public void uploadFlowMap(final FlowMapData flowMap, final long commandBuffer) {
        this.flowMapTexture.upload(floatsToBytes(flowMap.rawData()));
        this.flowMapData = flowMap;
    }

    public void uploadNormalMap(final float[] normals, final long commandBuffer) {
        this.normalMapTexture.upload(packNormals(normals));
        this.normalData = normals.clone();
    }

    private byte[] packNormals(float[] normals) {
        if (normals.length != (long) this.normalMapTexture.width() * this.normalMapTexture.height() * 3) {
            throw new IllegalArgumentException("Expected one XYZ normal per terrain sample");
        }
        final ByteBuffer bb = ByteBuffer.allocate((normals.length / 3) * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < normals.length; i += 3) {
            short nx = (short) Math.round(clamp(normals[i], -1f, 1f) * 32767f);
            // Ground normals point upwards. Store both signed horizontal components in RG16_SNORM.
            short nz = (short) Math.round(clamp(normals[i + 2], -1f, 1f) * 32767f);
            bb.putShort(nx);
            bb.putShort(nz);
        }
        return bb.array();
    }

    public void uploadSplatmap(final byte[] splatmap0Data, final byte[] splatmap1Data, final long commandBuffer) {
        if (this.splatmap0Texture != null && splatmap0Data != null) {
            this.splatmap0Texture.upload(splatmap0Data);
        }
        if (this.splatmap1Texture != null && splatmap1Data != null) {
            this.splatmap1Texture.upload(splatmap1Data);
        }
    }

    public TerrainGpuResources toGpuResources() {
        return new TerrainGpuResources(
            handle(this.heightmapTexture),
            handle(this.normalMapTexture),
            handle(this.horizonMapTexture),
            handle(this.flowMapTexture),
            handle(this.splatmap0Texture),
            handle(this.splatmap1Texture),
            0L,
            this.sampler
        );
    }

    public GpuImage2D heightmapTexture() {
        return this.heightmapTexture;
    }

    public GpuImage2D normalMapTexture() {
        return this.normalMapTexture;
    }

    public GpuImage2D horizonMapTexture() {
        return this.horizonMapTexture;
    }

    public HeightmapData heightmapData() {
        return this.heightmapData;
    }

    public FlowMapData flowMapData() {
        return this.flowMapData;
    }

    public float[] normalData() {
        return this.normalData;
    }

    public void destroy() {
        releaseLakeSurface();
        if (this.heightmapTexture != null) {
            this.memoryOps.destroyImage(this.heightmapTexture);
        }
        if (this.normalMapTexture != null) {
            this.memoryOps.destroyImage(this.normalMapTexture);
        }
        if (this.horizonMapTexture != null) {
            this.memoryOps.destroyImage(this.horizonMapTexture);
        }
        if (this.flowMapTexture != null) {
            this.memoryOps.destroyImage(this.flowMapTexture);
        }
        if (this.splatmap0Texture != null) {
            this.memoryOps.destroyImage(this.splatmap0Texture);
        }
        if (this.splatmap1Texture != null) {
            this.memoryOps.destroyImage(this.splatmap1Texture);
        }
        if (this.sampler != 0L) {
            this.memoryOps.destroySampler(this.sampler);
        }
        this.heightmapTexture = null;
        this.normalMapTexture = null;
        this.horizonMapTexture = null;
        this.flowMapTexture = null;
        this.splatmap0Texture = null;
        this.splatmap1Texture = null;
        this.sampler = 0L;
    }

    private static byte[] floatsToBytes(final float[] values) {
        final ByteBuffer bb = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : values) {
            bb.putFloat(v);
        }
        return bb.array();
    }

    private static float clamp(final float v, final float min, final float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static long handle(final GpuImage2D image) {
        return image == null ? 0L : image.handle();
    }
}
