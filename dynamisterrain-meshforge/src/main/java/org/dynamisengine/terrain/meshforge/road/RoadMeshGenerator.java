package org.dynamisengine.terrain.meshforge.road;

import java.util.List;
import org.dynamisengine.meshforge.api.Meshes;
import org.dynamisengine.meshforge.api.Packers;
import org.dynamisengine.meshforge.api.Pipelines;
import org.dynamisengine.meshforge.core.attr.AttributeSemantic;
import org.dynamisengine.meshforge.core.attr.VertexFormat;
import org.dynamisengine.meshforge.core.attr.VertexSchema;
import org.dynamisengine.meshforge.core.topology.Topology;
import org.dynamisengine.meshforge.pack.packer.MeshPacker;
import org.dynamisengine.meshforge.runtime.MeshForgeGpuBridge;
import org.dynamisengine.meshforge.runtime.RuntimeGeometryPayload;
import org.dynamisengine.terrain.api.descriptor.RoadDesc;
import org.dynamisengine.terrain.api.state.Vector3f;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;

public final class RoadMeshGenerator {
    private RoadMeshGenerator() {
    }

    public static GeneratedRoad generate(
        final RoadDesc road,
        final HeightmapData heightmap,
        final float worldScale,
        final float heightScale
    ) {
        final float worldW = (heightmap.width() - 1) * worldScale;
        final float worldH = (heightmap.height() - 1) * worldScale;
        final List<Vector3f> control = List.of(
            new Vector3f(0f, 0f, worldH * 0.5f),
            new Vector3f(worldW * 0.5f, 0f, worldH * 0.5f),
            new Vector3f(worldW, 0f, worldH * 0.5f)
        );
        return generate(road, heightmap, worldScale, heightScale, control);
    }

    public static GeneratedRoad generate(
        final RoadDesc road,
        final HeightmapData heightmap,
        final float worldScale,
        final float heightScale,
        final List<Vector3f> controlPoints
    ) {
        final List<SplinePoint> samples = SplineSampler.sample(controlPoints, 1.0f);
        final float half = Math.max(road.width() * 0.5f, 0.1f);
        final var payload = buildRoad(samples, road, half, heightmap, worldScale, heightScale);

        final int maskW = heightmap.width();
        final int maskH = heightmap.height();
        final float[] splat = new float[maskW * maskH];
        final float blendWidth = Math.max(road.shoulderWidth() + road.blendStrength(), 0.1f);

        for (int z = 0; z < maskH; z++) {
            for (int x = 0; x < maskW; x++) {
                final float wx = x * worldScale;
                final float wz = z * worldScale;
                float minDist = Float.MAX_VALUE;
                for (SplinePoint p : samples) {
                    final float dx = wx - p.position().x();
                    final float dz = wz - p.position().z();
                    minDist = Math.min(minDist, (float) Math.sqrt(dx * dx + dz * dz));
                }
                if (minDist <= half + blendWidth) {
                    final float weight = 1f - clamp((minDist - half) / blendWidth, 0f, 1f);
                    splat[z * maskW + x] = weight;
                }
            }
        }

        return new GeneratedRoad(payload, splat, maskW, maskH);
    }

    private static RuntimeGeometryPayload buildRoad(List<SplinePoint> samples, RoadDesc road, float half,
                                                    HeightmapData heightmap, float worldScale, float heightScale) {
        final var schema = VertexSchema.builder()
            .add(AttributeSemantic.POSITION, 0, VertexFormat.F32x3)
            .add(AttributeSemantic.UV, 0, VertexFormat.F32x2)
            .build();
        final var builder = Meshes.builder(Topology.TRIANGLES).schema(schema);
        for (int i = 0; i < samples.size(); i++) {
            final SplinePoint p = samples.get(i);
            final Vector3f t = p.tangent();
            final Vector3f right = normalize(new Vector3f(t.z(), 0f, -t.x()));
            final float cx = p.position().x();
            final float cz = p.position().z();

            final float lx = cx - right.x() * half;
            final float lz = cz - right.z() * half;
            final float ly = HeightmapOps.heightAt(heightmap, lx, lz, worldScale, heightScale);

            final float rx = cx + right.x() * half;
            final float rz = cz + right.z() * half;
            final float ry = HeightmapOps.heightAt(heightmap, rx, rz, worldScale, heightScale);

            builder.vertex(lx, ly, lz).vertex(rx, ry, rz);
            if (i > 0) {
                final int b = i * 2;
                // Wind the draped surface upwards so generated normals face out of the terrain.
                builder.triangle(b - 2, b, b - 1).triangle(b, b + 1, b - 1);
            }
        }
        final var mesh = builder.build();
        final var uv = mesh.attribute(AttributeSemantic.UV, 0);
        for (int i = 0; i < samples.size(); i++) {
            final float v = samples.get(i).arcLength() / Math.max(1f, road.width());
            uv.set2f(2 * i, 0f, v);
            uv.set2f(2 * i + 1, 1f, v);
        }
        final var processed = Pipelines.realtime(mesh);
        return MeshForgeGpuBridge.payloadFromPackedMesh(MeshPacker.pack(processed, Packers.realtime()));
    }

    private static Vector3f normalize(final Vector3f v) {
        final float len = (float) Math.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z());
        if (len <= 0f) {
            return new Vector3f(1f, 0f, 0f);
        }
        return new Vector3f(v.x() / len, v.y() / len, v.z() / len);
    }

    private static float clamp(final float v, final float min, final float max) {
        return Math.max(min, Math.min(max, v));
    }
}
