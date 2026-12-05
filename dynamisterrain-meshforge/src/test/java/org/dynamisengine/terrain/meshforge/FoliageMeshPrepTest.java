package org.dynamisengine.terrain.meshforge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.dynamisengine.meshforge.api.Packers;
import org.dynamisengine.meshforge.loader.MeshLoaders;
import org.dynamisengine.meshforge.runtime.cache.RuntimeGeometryCachePolicy;
import org.dynamisengine.meshforge.runtime.cache.RuntimeGeometryLoader;
import org.dynamisengine.terrain.meshforge.foliage.FoliageMeshPrep;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class FoliageMeshPrepTest {
    @TempDir Path directory;

    @Test
    void loadsAuthoredMeshesAndTheirCaches() throws IOException {
        Path base = directory.resolve("tree_lod0.obj");
        try (var fixture = getClass().getResourceAsStream("/meshes/suzanne.obj")) {
            assertNotNull(fixture);
            Files.copy(fixture, base);
        }
        Path coarse = directory.resolve("tree_lod2.obj");
        Files.writeString(coarse, "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");

        var direct = new RuntimeGeometryLoader(MeshLoaders.defaults(), Packers.realtime());
        var expected = direct.load(base, directory.resolve("reference.mfgc"), true).payload();
        var first = FoliageMeshPrep.prepare(base.toString(), 4, 75f);
        var second = FoliageMeshPrep.prepare(base.toString(), 4, 75f);

        assertEquals(2, first.lodCount());
        assertEquals(75f, first.billboardDistance());
        assertEquals(expected.vertexCount(), first.lods().getFirst().vertexCount());
        assertEquals(expected.indexCount(), first.lods().getFirst().indexCount());
        assertEquals(-1, expected.vertexBuffer().mismatch(first.lods().getFirst().vertexBuffer()));
        assertTrue(expected.indexCount() > 3);
        assertEquals(3, first.lods().get(1).indexCount());
        for (int i = 0; i < first.lodCount(); i++) {
            assertEquals(-1, first.lods().get(i).vertexBuffer().mismatch(second.lods().get(i).vertexBuffer()));
            assertEquals(-1, first.lods().get(i).indexBytes().mismatch(second.lods().get(i).indexBytes()));
        }
        assertTrue(Files.isRegularFile(RuntimeGeometryCachePolicy.sidecarPathFor(coarse)));
        assertEquals(RuntimeGeometryLoader.Source.CACHE, direct.load(base).source());
        assertEquals(1, FoliageMeshPrep.prepare(base.toString(), 2, 75f).lodCount());
    }

    @Test
    void missingBaseFailsEvenIfAnAuthoredLodExists() throws IOException {
        Files.writeString(directory.resolve("tree_lod1.obj"), "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");
        assertThrows(IOException.class, () -> FoliageMeshPrep.prepare(directory.resolve("tree.obj").toString(), 2, 50f));
    }
}
