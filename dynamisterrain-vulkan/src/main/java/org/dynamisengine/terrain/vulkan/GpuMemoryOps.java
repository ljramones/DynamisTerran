package org.dynamisengine.terrain.vulkan;

public interface GpuMemoryOps {
    GpuImage2D createImage2D(int width, int height, int bytesPerPixel);

    default GpuImage2D createImage2D(int width, int height, org.dynamisengine.gpu.api.compute.ImageDescriptor.Format format) {
        return createImage2D(width, height, format.bytes());
    }

    /** Record a tile's related uploads together on the renderer queue. */
    default void uploadBatch(Runnable record) { record.run(); }

    default org.dynamisengine.gpu.api.compute.GpuResourceLease retainForDraw() {
        return new org.dynamisengine.gpu.api.compute.GpuResourceLease();
    }

    GpuBuffer createBuffer(int sizeBytes);

    long createSampler();

    default long createSampler(org.dynamisengine.gpu.api.compute.SamplerDescriptor descriptor) { return createSampler(); }

    void destroyImage(GpuImage2D image);

    void destroyBuffer(GpuBuffer buffer);

    void destroySampler(long sampler);
}
