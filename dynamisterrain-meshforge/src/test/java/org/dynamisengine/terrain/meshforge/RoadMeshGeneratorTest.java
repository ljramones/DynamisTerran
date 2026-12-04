package org.dynamisengine.terrain.meshforge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.dynamisengine.meshforge.core.attr.AttributeKey;
import org.dynamisengine.meshforge.core.attr.AttributeSemantic;
import org.dynamisengine.meshforge.pack.buffer.PackedMesh.IndexType;
import org.dynamisengine.meshforge.runtime.RuntimeGeometryPayload;
import org.dynamisengine.terrain.api.descriptor.RoadDesc;
import org.dynamisengine.terrain.api.state.Vector3f;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;
import org.dynamisengine.terrain.meshforge.road.GeneratedRoad;
import org.dynamisengine.terrain.meshforge.road.RoadMeshGenerator;
import org.dynamisengine.terrain.meshforge.road.SplineSampler;
import org.junit.jupiter.api.Test;

class RoadMeshGeneratorTest {
    @Test
    void generateProducesNonZeroVertexCount() {
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), hillHeightmap(128), 1f, 1f, straightControlPoints());
        assertTrue(road.vertexCount() > 0);
        assertTrue(road.indexCount() > 0);
    }

    @Test
    void roadVerticesConformToHeightmap() {
        final HeightmapData hm = hillHeightmap(128);
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), hm, 1f, 1f, straightControlPoints());

        final var payload = road.payload();
        for (int i = 0; i < road.vertexCount(); i++) {
            final float x = component(payload, AttributeSemantic.POSITION, i, 0);
            final float y = component(payload, AttributeSemantic.POSITION, i, 1);
            final float z = component(payload, AttributeSemantic.POSITION, i, 2);
            final float h = HeightmapOps.heightAt(hm, x, z, 1f, 1f);
            assertTrue(Math.abs(y - h) <= 0.5f);
        }
    }

    @Test
    void roadUVsInUnitRange() {
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), HeightmapData.empty(64, 64), 1f, 1f, straightControlPoints());
        final var payload = road.payload();
        for (int i = 0; i < road.vertexCount(); i++) {
            final float u = component(payload, AttributeSemantic.UV, i, 0);
            final float vv = component(payload, AttributeSemantic.UV, i, 1);
            assertTrue(u >= 0f && u <= 1f);
            assertTrue(vv >= 0f);
        }
    }

    @Test
    void splatmaskNonZeroAlongSpline() {
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, straightControlPoints());
        final int z = 64;
        assertTrue(road.splatmaskData()[z * road.splatmaskWidth() + 64] > 0f);
    }

    @Test
    void splatmaskZeroFarFromSpline() {
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, straightControlPoints());
        assertTrue(road.splatmaskData()[0] == 0f);
    }

    @Test
    void splatmaskDimensionsMatchHeightmap() {
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), HeightmapData.empty(96, 80), 1f, 1f, straightControlPointsFor(95f, 40f));
        assertEquals(96, road.splatmaskWidth());
        assertEquals(80, road.splatmaskHeight());
    }

    @Test
    void straightRoadHasSymmetricEdges() {
        final GeneratedRoad road = RoadMeshGenerator.generate(defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, straightControlPoints());
        final var payload = road.payload();
        final float expectedHalfWidth = defaultRoad().width() * 0.5f;
        for (int i = 0; i < payload.vertexCount(); i++) {
            assertEquals(expectedHalfWidth, Math.abs(component(payload, AttributeSemantic.POSITION, i, 2) - 64f), 0.01f);
        }
    }

    @Test
    void generateHandlesSingleSegmentRoad() {
        assertDoesNotThrow(() -> RoadMeshGenerator.generate(
            defaultRoad(),
            HeightmapData.empty(64, 64),
            1f,
            1f,
            List.of(new Vector3f(0f, 0f, 32f), new Vector3f(63f, 0f, 32f))
        ));
    }

    @Test
    void straightRoadProducesParallelEdges() {
        final GeneratedRoad road = RoadMeshGenerator.generate(
            defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, straightControlPoints());
        final var payload = road.payload();
        // Cache optimization can reorder vertices. U identifies the authored bank on the packed mesh.
        for (int i = 0; i < payload.vertexCount(); i++) {
            final float u = component(payload, AttributeSemantic.UV, i, 0);
            assertTrue(u == 0f || u == 1f);
            final float expectedZ = 64f + (0.5f - u) * defaultRoad().width();
            assertEquals(expectedZ, component(payload, AttributeSemantic.POSITION, i, 2), 0.01f);
        }
    }

    @Test
    void roadWithCurveProducesNonZeroVertexCount() {
        final List<Vector3f> curvedPoints = List.of(
            new Vector3f(0f, 0f, 32f),
            new Vector3f(32f, 0f, 64f),
            new Vector3f(64f, 0f, 96f),
            new Vector3f(96f, 0f, 64f)
        );
        final GeneratedRoad road = RoadMeshGenerator.generate(
            defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, curvedPoints);
        assertTrue(road.vertexCount() > 0, "Curved road should produce vertices");
        assertTrue(road.indexCount() > 0, "Curved road should produce indices");
    }

    @Test
    void roadWidthParameterAffectsMeshWidth() {
        final RoadDesc narrow = new RoadDesc(true, 4f, 2f, 1f);
        final RoadDesc wide = new RoadDesc(true, 16f, 2f, 1f);
        final HeightmapData hm = HeightmapData.empty(128, 128);

        final GeneratedRoad narrowRoad = RoadMeshGenerator.generate(narrow, hm, 1f, 1f, straightControlPoints());
        final GeneratedRoad wideRoad = RoadMeshGenerator.generate(wide, hm, 1f, 1f, straightControlPoints());

        assertEquals(narrow.width(), widthAcrossZ(narrowRoad.payload()), 0.01f);
        assertEquals(wide.width(), widthAcrossZ(wideRoad.payload()), 0.01f);
    }

    @Test
    void blendWeightsFallOffWithDistanceFromRoadCenter() {
        final GeneratedRoad road = RoadMeshGenerator.generate(
            defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, straightControlPoints());
        final float[] splat = road.splatmaskData();
        final int z = 64; // road runs along z=64

        // Weight at road center should be 1.0
        final float centerWeight = splat[z * 128 + 64];
        assertEquals(1f, centerWeight, 0.01f, "Center weight should be 1.0");

        // Weight should decrease as we move away from road center (z direction)
        float prevWeight = centerWeight;
        for (int offset = 1; offset <= 20; offset++) {
            final int row = z + offset;
            if (row >= 128) {
                break;
            }
            final float w = splat[row * 128 + 64];
            assertTrue(w <= prevWeight + 0.01f,
                "Weight should not increase with distance, at offset " + offset);
            prevWeight = w;
        }
    }

    @Test
    void zeroLengthRoadSinglePointHandlesGracefully() {
        // SplineSampler requires at least 2 control points; a "zero-length" road
        // uses two identical points.
        final List<Vector3f> singleSpot = List.of(
            new Vector3f(32f, 0f, 32f),
            new Vector3f(32f, 0f, 32f)
        );
        final var road = RoadMeshGenerator.generate(defaultRoad(), HeightmapData.empty(64, 64), 1f, 1f, singleSpot);
        assertEquals(0, road.payload().indexCount());
    }

    @Test
    void sharpTurnProducesValidGeometry() {
        final List<Vector3f> sharpTurn = List.of(
            new Vector3f(10f, 0f, 64f),
            new Vector3f(64f, 0f, 64f),
            new Vector3f(64f, 0f, 10f)
        );
        final GeneratedRoad road = RoadMeshGenerator.generate(
            defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, sharpTurn);

        assertTrue(road.vertexCount() > 0, "Sharp turn should produce vertices");
        assertTrue(road.indexCount() > 0, "Sharp turn should produce indices");

        // Check no degenerate triangles (indices within bounds)
        final var indices = road.payload().indexBytes();
        final int[] idx = new int[road.indexCount()];
        for (int i = 0; i < idx.length; i++) {
            idx[i] = road.payload().indexType() == IndexType.UINT16
                ? Short.toUnsignedInt(indices.getShort(i * Short.BYTES)) : indices.getInt(i * Integer.BYTES);
        }
        for (int i = 0; i < road.indexCount(); i++) {
            assertTrue(idx[i] >= 0 && idx[i] < road.vertexCount(),
                "Index " + idx[i] + " out of bounds [0, " + road.vertexCount() + ")");
        }

        // Check no zero-area triangles by verifying the three vertices aren't colinear
        final var payload = road.payload();
        for (int i = 0; i + 2 < road.indexCount(); i += 3) {
            final int i0 = idx[i], i1 = idx[i + 1], i2 = idx[i + 2];
            final float ax = component(payload, AttributeSemantic.POSITION, i1, 0) - component(payload, AttributeSemantic.POSITION, i0, 0);
            final float az = component(payload, AttributeSemantic.POSITION, i1, 2) - component(payload, AttributeSemantic.POSITION, i0, 2);
            final float bx = component(payload, AttributeSemantic.POSITION, i2, 0) - component(payload, AttributeSemantic.POSITION, i0, 0);
            final float bz = component(payload, AttributeSemantic.POSITION, i2, 2) - component(payload, AttributeSemantic.POSITION, i0, 2);
            final float cross = Math.abs(ax * bz - az * bx);
            assertTrue(cross > 1e-6f,
                "Triangle " + (i / 3) + " is degenerate (cross product ~ 0)");
        }
    }

    @Test
    void generatedRoadHasUnitLengthNormals() {
        final GeneratedRoad road = RoadMeshGenerator.generate(
            defaultRoad(), hillHeightmap(128), 1f, 1f, straightControlPoints());
        final var payload = road.payload();
        for (int i = 0; i < road.vertexCount(); i++) {
            final float nx = component(payload, AttributeSemantic.NORMAL, i, 0);
            final float ny = component(payload, AttributeSemantic.NORMAL, i, 1);
            final float nz = component(payload, AttributeSemantic.NORMAL, i, 2);
            final float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            assertTrue(ny > 0f, "The top of the road must face upwards");
            assertTrue(Math.abs(len - 1f) < 0.01f,
                "Normal at vertex " + i + " should be unit length, got " + len);
        }
    }

    @Test
    void roadVerticesLieOnFlatPlaneForFlatHeightmap() {
        final GeneratedRoad road = RoadMeshGenerator.generate(
            defaultRoad(), HeightmapData.empty(128, 128), 1f, 1f, straightControlPoints());
        final var payload = road.payload();
        for (int i = 0; i < road.vertexCount(); i++) {
            final float y = component(payload, AttributeSemantic.POSITION, i, 1);
            assertEquals(0f, y, 0.01f,
                "Vertex " + i + " y should be 0 on flat heightmap, got " + y);
        }
    }

    @Test
    void payloadContainsOnlyNondegenerateRoadTrianglesAndIsDeterministic() {
        final var start = new Vector3f(1f, 0f, 4f);
        final var end = new Vector3f(7f, 0f, 4f);
        final var points = List.of(start, start, end);
        final int generatedTriangles = 2 * (SplineSampler.sample(points, 1f).size() - 1);
        // The repeated starting cross-section contributes exactly two zero-area triangles.
        final var heightmap = HeightmapData.empty(16, 16);
        final var first = RoadMeshGenerator.generate(defaultRoad(), heightmap, 1f, 1f, points);
        final var second = RoadMeshGenerator.generate(defaultRoad(), heightmap, 1f, 1f, points);
        assertEquals(3 * (generatedTriangles - 2), first.payload().indexCount());
        assertNotNull(first.payload().layout().entry(new AttributeKey(AttributeSemantic.TANGENT, 0)));
        assertEquals(-1, first.payload().vertexBytes().mismatch(second.payload().vertexBytes()));
        assertEquals(-1, first.payload().indexBytes().mismatch(second.payload().indexBytes()));
        assertArrayEquals(first.splatmaskData(), second.splatmaskData());
    }

    private static float widthAcrossZ(RuntimeGeometryPayload payload) {
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < payload.vertexCount(); i++) {
            final float z = component(payload, AttributeSemantic.POSITION, i, 2);
            min = Math.min(min, z);
            max = Math.max(max, z);
        }
        return max - min;
    }

    private static float component(RuntimeGeometryPayload mesh, AttributeSemantic semantic, int vertex, int component) {
        final var entry = mesh.layout().entry(new AttributeKey(semantic, 0));
        final int offset = vertex * mesh.layout().strideBytes() + entry.offsetBytes();
        final var bytes = mesh.vertexBytes();
        return switch (entry.format()) {
            case F32x2, F32x3 -> bytes.getFloat(offset + Float.BYTES * component);
            case SNORM8x4 -> bytes.get(offset + component) / 127f;
            case UNORM16x2 -> Short.toUnsignedInt(bytes.getShort(offset + Short.BYTES * component)) / 65535f;
            case F16x2 -> Float.float16ToFloat(bytes.getShort(offset + Short.BYTES * component));
            default -> throw new AssertionError(entry.format());
        };
    }

    private static RoadDesc defaultRoad() {
        return new RoadDesc(true, 8f, 2f, 1f);
    }

    private static List<Vector3f> straightControlPoints() {
        return straightControlPointsFor(127f, 64f);
    }

    private static List<Vector3f> straightControlPointsFor(final float maxX, final float z) {
        return List.of(
            new Vector3f(0f, 0f, z),
            new Vector3f(maxX * 0.5f, 0f, z),
            new Vector3f(maxX, 0f, z)
        );
    }

    private static HeightmapData hillHeightmap(final int size) {
        final HeightmapData hm = HeightmapData.empty(size, size);
        final float cx = size * 0.5f;
        final float cz = size * 0.5f;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                final float dx = x - cx;
                final float dz = z - cz;
                hm.setPixel(x, z, Math.max(0f, 50f - (float) Math.sqrt(dx * dx + dz * dz)));
            }
        }
        return hm;
    }
}
