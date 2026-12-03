package org.dynamisengine.terrain.vulkan;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.*;
import org.dynamisengine.gpu.api.compute.*;
import org.dynamisengine.gpu.vulkan.compute.VulkanProvider;
import org.dynamisengine.terrain.api.descriptor.HeightmapDesc;
import org.dynamisengine.terrain.api.descriptor.HeightmapFormat;
import org.dynamisengine.terrain.core.builder.TerrainDescriptorBuilder;
import org.dynamisengine.terrain.core.landscape.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

class TerrainGpuImageTest {
    @Test void failedTileInitializationReleasesEveryPreviouslyAllocatedImage() {
        var descriptor = TerrainDescriptorBuilder.create().id("rollback")
                .heightmap(new HeightmapDesc(HeightmapFormat.R32F, "", 4, 4)).build();
        var allocated = new HashSet<GpuImage2D>();
        var delegate = new InMemoryGpuMemoryOps();
        var failing = new GpuMemoryOps() {
            public GpuImage2D createImage2D(int w, int h, int bytes) {
                var image = delegate.createImage2D(w, h, bytes);
                allocated.add(image);
                return image;
            }
            public GpuBuffer createBuffer(int size) { return delegate.createBuffer(size); }
            public long createSampler() { throw new IllegalStateException("Injected sampler allocation failure"); }
            public void destroyImage(GpuImage2D image) { assertTrue(allocated.remove(image)); }
            public void destroyBuffer(GpuBuffer buffer) { delegate.destroyBuffer(buffer); }
            public void destroySampler(long sampler) { fail("Failed sampler must not be destroyed"); }
        };
        assertThrows(IllegalStateException.class, () -> TerrainGpuContext.allocate(0, failing, descriptor));
        assertTrue(allocated.isEmpty());
    }

    @Test @EnabledIfSystemProperty(named = "compute.vulkan.required", matches = "true")
    void uploadsIndependentTilesAndRetiresAfterTheRendererSubmission() {
        var descriptor = TerrainDescriptorBuilder.create().id("hardware")
                .heightmap(new HeightmapDesc(HeightmapFormat.R32F, "", 9, 9)).build();
        var lake = new LandscapeLake("test lake", new LandscapeRecipe.Region(90, -30, 110, -10),
                new LandscapeLake.Ellipse(100, -20, 8, 8, 4, 100, 125, 7, 2), 120);
        var landscape = LandscapeBuilder.create(1).baseElevation(117).lake(lake).build().prepare(List.of());
        var first = landscape.evaluate(100, -24, 9, 9);
        var second = landscape.evaluate(140, -24, 9, 9);
        try (var renderer = new VulkanProvider().adapters().getFirst().open()) {
            var a = TerrainGpuContext.allocate(renderer, descriptor);
            var b = TerrainGpuContext.allocate(renderer, descriptor);
            try {
                a.uploadLandscapeTile(first, 0);
                b.uploadLandscapeTile(second, 0);
                assertNotEquals(a.heightmapTexture().handle(), b.heightmapTexture().handle());
                assertSame(renderer, a.heightmapTexture().owner().device());
                assertArrayEquals(first.copyHeightmap().pixels(), a.heightmapData().pixels());
                assertArrayEquals(second.copyHeightmap().pixels(), b.heightmapData().pixels());
                assertTrue(a.lakeSurface().hasWater());
                assertFalse(b.lakeSurface().hasWater());
                assertNotEquals(0, a.lakeSurface().coverage().handle());
                assertNotEquals(0, a.lakeSurface().nearestSampler());
                assertEquals(81, a.lakeSurface().coverage().data().length);
                var ground = ByteBuffer.wrap(b.heightmapTexture().data()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
                float[] values = new float[81];
                ground.get(values);
                assertArrayEquals(second.copyHeightmap().pixels(), values);
                var memory = a.memoryOps();
                var firstBuffer = memory.createBuffer(7);
                var secondBuffer = memory.createBuffer(7);
                assertTrue(firstBuffer.handle() != secondBuffer.handle() || firstBuffer.offset() != secondBuffer.offset());
                byte[] seven = {1, 2, 3, 4, 5, 6, 7};
                firstBuffer.upload(seven);
                assertArrayEquals(seven, firstBuffer.data());
                memory.destroyBuffer(firstBuffer);
                memory.destroyBuffer(secondBuffer);
                try (var draw = a.retainForDraw(); var encoder = renderer.encoder();
                     var staging = renderer.allocate(new BufferDescriptor(81 * 4,
                             Set.of(BufferUsage.TRANSFER_DESTINATION, BufferUsage.TRANSFER_SOURCE), Placement.SHARED))) {
                    var image = a.heightmapTexture().owner();
                    encoder.copyFromImage(image, staging, ImageRegion.full(image.descriptor()));
                    var readback = encoder.download(staging);
                    try (var submitted = renderer.queue().submit(encoder)) {
                        a.destroy();
                        assertTrue(submitted.await(Duration.ofSeconds(20)));
                        ByteBuffer.wrap(readback.bytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(values);
                        assertArrayEquals(first.copyHeightmap().pixels(), values);
                    }
                }
                try (var lastDraw = b.retainForDraw()) {
                    TerrainHeightDraw.verify(renderer.interop().nativeDevice(), b.toGpuResources(),
                            second.copyHeightmap().pixels()[0], b::destroy);
                }
            } finally { a.destroy(); b.destroy(); }
        }
    }
}
