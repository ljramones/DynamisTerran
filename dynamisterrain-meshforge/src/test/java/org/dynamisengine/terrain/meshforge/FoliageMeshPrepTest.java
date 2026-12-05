package org.dynamisengine.terrain.meshforge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.dynamisengine.meshforge.api.Packers;
import org.dynamisengine.meshforge.loader.MeshLoaders;
import org.dynamisengine.meshforge.api.Pipelines;
import org.dynamisengine.meshforge.pack.packer.MeshPacker;
import org.dynamisengine.terrain.meshforge.foliage.FoliageMeshPrep;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class FoliageMeshPrepTest {
    @TempDir Path directory;

    @Test
    void loadsCookerProducedLodsWithDirectPackingBytes() throws IOException {
        Path base = copyFixture("tree_lod0.mgi");
        copyFixture("tree_lod2.mgi");
        var expected = MeshPacker.pack(Pipelines.realtime(MeshLoaders.defaults().load(copyFixture("suzanne.obj"))),
                Packers.realtime());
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
        assertEquals(expected.indexBytes(), first.lods().getFirst().indexBytes());
        assertEquals(expected.submeshes(), first.lods().getFirst().submeshes());
        assertEquals(1, FoliageMeshPrep.prepare(base.toString(), 2, 75f).lodCount());
    }

    @Test
    void missingBaseFailsEvenIfACookedLodExists() throws IOException {
        Files.copy(copyFixture("tree_lod2.mgi"), directory.resolve("tree_lod1.mgi"));
        assertThrows(IOException.class, () -> FoliageMeshPrep.prepare(directory.resolve("tree.mgi").toString(), 2, 50f));
    }

    @Test
    void invalidPresentLodNamesTheFile() throws IOException {
        Path base = copyFixture("tree_lod0.mgi");
        Path broken = Files.write(directory.resolve("tree_lod1.mgi"), new byte[16]);
        var error = assertThrows(IOException.class, () -> FoliageMeshPrep.prepare(base.toString(), 2, 50f));
        assertTrue(error.getMessage().contains(broken.toString()));
    }

    private Path copyFixture(String name) throws IOException {
        Path copy = directory.resolve(name);
        try (var input = getClass().getResourceAsStream("/meshes/" + name)) {
            assertNotNull(input, name);
            Files.copy(input, copy);
        }
        return copy;
    }
}
