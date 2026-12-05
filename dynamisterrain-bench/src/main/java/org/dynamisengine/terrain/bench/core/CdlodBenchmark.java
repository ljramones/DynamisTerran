package org.dynamisengine.terrain.bench.core;

import java.util.concurrent.TimeUnit;
import org.dynamisengine.terrain.api.descriptor.TerrainLodDesc;
import org.dynamisengine.terrain.api.descriptor.TessellationMode;
import org.dynamisengine.terrain.api.state.Vector3f;
import org.dynamisengine.terrain.bench.BenchmarkFixtures;
import org.dynamisengine.terrain.core.lod.CdlodFrameResult;
import org.dynamisengine.terrain.core.lod.CdlodQuadTree;
import org.dynamisengine.vectrix.geometry.FrustumPlanes;
import org.dynamisengine.vectrix.core.Matrix4f;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@State(Scope.Benchmark)
public class CdlodBenchmark {
    private CdlodQuadTree tree;
    private FrustumPlanes frustum;
    private Vector3f camera;

    @Setup
    public void setup() {
        final TerrainLodDesc lod = new TerrainLodDesc(6, TessellationMode.COMPUTE, 2f, 65, 0.6f, 0.9f);
        this.tree = CdlodQuadTree.build(2048, 2048, lod, BenchmarkFixtures.HILL_2048, 1f, 800f);
        this.camera = new Vector3f(1024f, 1_100f, 1024f);
        this.frustum = new FrustumPlanes().set(buildViewProj(this.camera));
        if (this.tree.select(this.camera, this.frustum, 2f).patchCount() == 0) {
            throw new IllegalStateException("The benchmark camera must see the terrain");
        }
    }

    @Benchmark
    public CdlodFrameResult select(final Blackhole bh) {
        final CdlodFrameResult r = this.tree.select(this.camera, this.frustum, 2.0f);
        bh.consume(r);
        return r;
    }

    private static Matrix4f buildViewProj(final Vector3f camera) {
        // The camera looks straight down, so use -Z as screen up.
        return new Matrix4f().setPerspective((float) Math.toRadians(60), 16f / 9f, 0.1f, 10_000f)
            .lookAt(camera.x(), camera.y(), camera.z(), 1024f, 0f, 1024f, 0f, 0f, -1f);
    }
}
