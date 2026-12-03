package org.dynamisengine.terrain.vulkan;

import java.util.Arrays;

public final class GpuImage2D {
    private final long handle;
    private final int width;
    private final int height;
    private final int bytesPerPixel;
    private byte[] data;
    private final org.dynamisengine.gpu.api.compute.GpuImage owner;
    private final DynamisGpuMemoryOps memory;

    GpuImage2D(DynamisGpuMemoryOps memory, org.dynamisengine.gpu.api.compute.GpuImage owner) {
        this.memory = memory;
        this.owner = owner;
        var d = owner.descriptor();
        width = d.width(); height = d.height(); bytesPerPixel = d.format().bytes();
        handle = owner.device().interop().nativeImage(owner).view();
    }
    org.dynamisengine.gpu.api.compute.GpuImage owner() { return owner; }

    public GpuImage2D(final long handle, final int width, final int height, final int bytesPerPixel) {
        this.owner = null;
        this.memory = null;
        this.handle = handle;
        this.width = width;
        this.height = height;
        this.bytesPerPixel = bytesPerPixel;
        this.data = new byte[Math.max(1, width * height * bytesPerPixel)];
    }

    public long handle() {
        return this.handle;
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    public int bytesPerPixel() {
        return this.bytesPerPixel;
    }

    public byte[] data() {
        if (owner != null) return org.dynamisengine.gpu.api.compute.GpuImages.readback(owner, java.time.Duration.ofSeconds(30));
        return this.data;
    }

    public void upload(final byte[] src) {
        if (owner == null) this.data = Arrays.copyOf(src, src.length);
        else memory.record(encoder -> org.dynamisengine.gpu.api.compute.GpuImages.upload(encoder, owner, src));
    }
}
