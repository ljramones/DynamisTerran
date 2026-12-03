package org.dynamisengine.terrain.vulkan;

import java.util.*;
import java.util.function.Consumer;
import org.dynamisengine.gpu.api.compute.*;

/** Resource owners for one terrain tile or render pass on the renderer's Vulkan device. */
public final class DynamisGpuMemoryOps implements GpuMemoryOps {
    private final GpuDevice device;
    private final Set<GpuImage2D> images = new HashSet<>();
    private final Set<GpuBuffer> buffers = new HashSet<>();
    private final Map<Long, Deque<GpuSampler>> samplers = new HashMap<>();
    private GpuCommandEncoder batch;

    public DynamisGpuMemoryOps(GpuDevice device) {
        if (device.interop().nativeDevice().backend() != Backend.VULKAN)
            throw new IllegalArgumentException("Terrain Vulkan requires the renderer's Vulkan device");
        this.device = device;
    }
    @Override public GpuImage2D createImage2D(int w, int h, int bytes) {
        throw new IllegalArgumentException("Native terrain images require an explicit texel format");
    }
    @Override public GpuImage2D createImage2D(int w, int h, ImageDescriptor.Format format) {
        var descriptor = new ImageDescriptor(ImageDescriptor.Shape.D2, w, h, 1, format,
                Set.of(ImageDescriptor.Usage.TRANSFER_SOURCE, ImageDescriptor.Usage.TRANSFER_DESTINATION, ImageDescriptor.Usage.SAMPLED));
        var sampler = format == ImageDescriptor.Format.R8_UINT ? SamplerDescriptor.nearestClamp() : SamplerDescriptor.linearClamp();
        if (!device.supportsSampling(descriptor, sampler)) throw new ComputeException(ComputeException.Code.UNSUPPORTED,
                "Renderer cannot sample terrain format " + format + " with " + sampler.min() + " filtering");
        GpuImage owner = device.createImage(descriptor);
        try {
            var image = new GpuImage2D(this, owner);
            images.add(image);
            return image;
        } catch (RuntimeException | Error failure) { owner.close(); throw failure; }
    }
    @Override public GpuBuffer createBuffer(int size) {
        if (size < 1) throw new IllegalArgumentException("A positive buffer size is required");
        var owner = device.allocate(new BufferDescriptor((size + 3L) & ~3L, Set.of(BufferUsage.STORAGE, BufferUsage.UNIFORM,
                BufferUsage.INDIRECT, BufferUsage.TRANSFER_DESTINATION, BufferUsage.TRANSFER_SOURCE), Placement.PRIVATE, "terrain"));
        try {
            var buffer = new GpuBuffer(this, owner, size);
            buffers.add(buffer);
            return buffer;
        } catch (RuntimeException | Error failure) { owner.close(); throw failure; }
    }
    @Override public long createSampler() {
        return createSampler(SamplerDescriptor.linearClamp());
    }
    @Override public long createSampler(SamplerDescriptor descriptor) {
        var owner = device.createSampler(descriptor);
        try {
            long handle = device.interop().nativeSampler(owner);
            samplers.computeIfAbsent(handle, key -> new ArrayDeque<>()).addLast(owner);
            return handle;
        } catch (RuntimeException | Error failure) { owner.close(); throw failure; }
    }
    @Override public void destroyImage(GpuImage2D image) { if (images.remove(image)) image.owner().close(); }
    @Override public void destroyBuffer(GpuBuffer buffer) { if (buffers.remove(buffer)) buffer.owner().close(); }
    @Override public void destroySampler(long handle) {
        var owners = samplers.get(handle);
        if (owners == null) return;
        owners.removeLast().close();
        if (owners.isEmpty()) samplers.remove(handle);
    }
    void record(Consumer<GpuCommandEncoder> record) {
        if (batch != null) record.accept(batch);
        else uploadBatch(() -> record.accept(batch));
    }
    @Override public void uploadBatch(Runnable record) {
        if (batch != null) { record.run(); return; }
        try (var encoder = device.encoder()) {
            batch = encoder;
            record.run();
            device.queue().submit(encoder);
        } finally { batch = null; }
    }
    @Override public GpuResourceLease retainForDraw() {
        var lease = new GpuResourceLease();
        try {
            images.forEach(image -> lease.retain(image.owner()));
            buffers.forEach(buffer -> lease.retain(buffer.owner()));
            samplers.values().forEach(owners -> owners.forEach(lease::retain));
            return lease;
        } catch (RuntimeException | Error failure) { lease.close(); throw failure; }
    }
}
