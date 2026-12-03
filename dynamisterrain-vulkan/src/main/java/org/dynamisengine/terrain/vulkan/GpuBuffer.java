package org.dynamisengine.terrain.vulkan;

import java.util.Arrays;

public final class GpuBuffer {
    private final long handle;
    private byte[] data;
    private final org.dynamisengine.gpu.api.compute.GpuBuffer owner;
    private final DynamisGpuMemoryOps memory;
    private final long offset;
    private final int capacity;
    private int length;

    GpuBuffer(DynamisGpuMemoryOps memory, org.dynamisengine.gpu.api.compute.GpuBuffer owner, int size) {
        this.memory = memory; this.owner = owner;
        var range = owner.device().interop().nativeBuffer(owner);
        handle = range.handle(); offset = range.offset(); capacity = size; length = size;
    }
    /** Byte offset of this range in its pooled native buffer. */
    public long offset() { return offset; }
    public int sizeBytes() { return owner == null ? data.length : capacity; }
    org.dynamisengine.gpu.api.compute.GpuBuffer owner() { return owner; }

    public GpuBuffer(final long handle, final int sizeBytes) {
        owner = null; memory = null; offset = 0; capacity = sizeBytes;
        this.handle = handle;
        this.data = new byte[Math.max(1, sizeBytes)];
    }

    public long handle() {
        return this.handle;
    }

    public byte[] data() {
        if (owner == null) return this.data;
        try (var encoder = owner.device().encoder()) {
            var bytes = encoder.download(owner);
            try (var job = owner.device().queue().submit(encoder)) {
                if (!job.await(java.time.Duration.ofSeconds(30))) throw new IllegalStateException("Terrain buffer readback timed out");
                return Arrays.copyOf(bytes.bytes(), length);
            }
        }
    }

    public void upload(final byte[] src) {
        if (owner == null) { this.data = Arrays.copyOf(src, src.length); return; }
        if (src.length > capacity) throw new IllegalArgumentException("Upload exceeds terrain buffer capacity");
        if (src.length > 0) {
            int bytes = Math.toIntExact((src.length + 3L) & ~3L);
            try (var range = owner.slice(0, bytes)) {
                memory.record(encoder -> encoder.upload(range, bytes == src.length ? src : Arrays.copyOf(src, bytes)));
            }
        }
        length = src.length;
    }
}
