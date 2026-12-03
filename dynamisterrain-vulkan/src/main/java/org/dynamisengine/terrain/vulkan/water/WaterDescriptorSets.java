package org.dynamisengine.terrain.vulkan.water;

import org.dynamisengine.terrain.api.descriptor.WaterDesc;
import org.dynamisengine.terrain.api.descriptor.WaterMode;
import org.dynamisengine.terrain.vulkan.GpuBuffer;
import org.dynamisengine.terrain.vulkan.GpuMemoryOps;
import org.dynamisengine.gpu.vulkan.compute.VulkanProvider;
import org.dynamisengine.terrain.vulkan.DynamisGpuMemoryOps;
import org.dynamisengine.terrain.vulkan.TerrainGpuContext;
import org.dynamisengine.terrain.vulkan.material.WeatherState;
import org.dynamisengine.terrain.vulkan.material.WeatherUbo;

public final class WaterDescriptorSets {
    /** Set 0 bindings 4 (R8_UINT) and 5 (R32F) in the BOUNDED_LAKE shader variant. */
    public record LakeBinding(long coverageImage, long groundImage, boolean hasWater, long coverageSampler) {
        public LakeBinding(long coverageImage, long groundImage, boolean hasWater) { this(coverageImage, groundImage, hasWater, 0); }
    }
    private final LakeBinding[] lakeBindings;
    private final GpuMemoryOps memoryOps;
    private final long[][] descriptorSets;
    private final GpuBuffer[] waterUboBuffers;
    private final GpuBuffer[] weatherUboBuffers;
    private final long[] aerialLuts;

    private WaterDescriptorSets(
        final GpuMemoryOps memoryOps,
        final long[][] descriptorSets,
        final GpuBuffer[] waterUboBuffers,
        final GpuBuffer[] weatherUboBuffers,
        final long[] aerialLuts
    ) {
        this.memoryOps = memoryOps;
        this.descriptorSets = descriptorSets;
        this.waterUboBuffers = waterUboBuffers;
        this.weatherUboBuffers = weatherUboBuffers;
        this.aerialLuts = aerialLuts;
        this.lakeBindings = new LakeBinding[waterUboBuffers.length];
    }

    public static WaterDescriptorSets create(
        final long device,
        final long depthImageView,
        final long colorImageView,
        final long waterNormalImageView,
        final long aerialPerspectiveLut,
        final long sampler,
        final long sampler3D,
        final int frameCount
    ) {
        return create(new DynamisGpuMemoryOps(VulkanProvider.rendererDevice(device)), depthImageView, colorImageView,
                waterNormalImageView, aerialPerspectiveLut, sampler, sampler3D, frameCount);
    }

    public static WaterDescriptorSets create(
        final GpuMemoryOps memoryOps,
        final long depthImageView,
        final long colorImageView,
        final long waterNormalImageView,
        final long aerialPerspectiveLut,
        final long sampler,
        final long sampler3D,
        final int frameCount
    ) {
        final int frames = Math.max(1, frameCount);
        final long[][] sets = new long[frames][2];
        final GpuBuffer[] water = new GpuBuffer[frames];
        final GpuBuffer[] weather = new GpuBuffer[frames];
        final long[] aerial = new long[frames];

        try {
            for (int i = 0; i < frames; i++) {
                sets[i][0] = (long) ((i + 1) * 2000 + 0);
                sets[i][1] = (long) ((i + 1) * 2000 + 1);
                water[i] = memoryOps.createBuffer(WaterUbo.SIZE_BYTES);
                weather[i] = memoryOps.createBuffer(WeatherUbo.SIZE_BYTES);
                water[i].upload(new byte[WaterUbo.SIZE_BYTES]);
                weather[i].upload(WeatherUbo.fromState(WeatherState.CLEAR).toBytes());
                aerial[i] = aerialPerspectiveLut;
            }
            return new WaterDescriptorSets(memoryOps, sets, water, weather, aerial);
        } catch (RuntimeException | Error failure) {
            for (int i = frames - 1; i >= 0; i--) {
                if (weather[i] != null) memoryOps.destroyBuffer(weather[i]);
                if (water[i] != null) memoryOps.destroyBuffer(water[i]);
            }
            throw failure;
        }
    }

    public void writeWaterUbo(
        final WaterDesc waterDesc,
        final float gameTime,
        final float terrainSizeX,
        final float terrainSizeZ,
        final int frameIndex
    ) {
        final int frame = normalizeFrame(frameIndex);
        this.waterUboBuffers[frame].upload(WaterUbo.fromDesc(waterDesc, gameTime, terrainSizeX, terrainSizeZ).toBytes());
        this.lakeBindings[frame] = null;
    }

    public void writeLakeTile(final TerrainGpuContext tile, final float foamDepthThreshold, final float gameTime, final int frameIndex) {
        final var surface = tile.lakeSurface();
        if (surface == null) {
            throw new IllegalArgumentException("Upload a landscape with a bounded lake first");
        }
        final int frame = normalizeFrame(frameIndex);
        final var desc = new WaterDesc(WaterMode.PLANAR, (float) surface.elevation(), foamDepthThreshold);
        final var ubo = WaterUbo.fromDesc(desc, gameTime, tile.heightmapTexture().width() - 1, tile.heightmapTexture().height() - 1);
        this.waterUboBuffers[frame].upload(ubo.toBytes(tile.originX(), tile.originZ()));
        this.lakeBindings[frame] = new LakeBinding(surface.coverage().handle(), tile.heightmapTexture().handle(), surface.hasWater(), surface.nearestSampler());
    }

    public LakeBinding lakeBinding(final int frameIndex) {
        return this.lakeBindings[normalizeFrame(frameIndex)];
    }

    public void writeWeatherUbo(final WeatherState weather, final int frameIndex) {
        final int frame = normalizeFrame(frameIndex);
        this.weatherUboBuffers[frame].upload(WeatherUbo.fromState(weather == null ? WeatherState.CLEAR : weather).toBytes());
    }

    public void writeAerialLut(final long newAerialLut, final int frameIndex) {
        this.aerialLuts[normalizeFrame(frameIndex)] = newAerialLut;
    }

    public long descriptorSet(final int setIndex, final int frameIndex) {
        final int frame = normalizeFrame(frameIndex);
        if (setIndex < 0 || setIndex >= this.descriptorSets[frame].length) {
            return 0L;
        }
        return this.descriptorSets[frame][setIndex];
    }

    public byte[] waterUboBytes(final int frameIndex) {
        return this.waterUboBuffers[normalizeFrame(frameIndex)].data();
    }

    public byte[] weatherUboBytes(final int frameIndex) {
        return this.weatherUboBuffers[normalizeFrame(frameIndex)].data();
    }

    public long aerialLut(final int frameIndex) {
        return this.aerialLuts[normalizeFrame(frameIndex)];
    }

    public void destroy() {
        for (GpuBuffer b : this.waterUboBuffers) {
            this.memoryOps.destroyBuffer(b);
        }
        for (GpuBuffer b : this.weatherUboBuffers) {
            this.memoryOps.destroyBuffer(b);
        }
    }

    private int normalizeFrame(final int frameIndex) {
        final int frames = this.waterUboBuffers.length;
        final int mod = frameIndex % frames;
        return mod < 0 ? mod + frames : mod;
    }
}
