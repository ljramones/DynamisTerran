package org.dynamisengine.terrain.meshforge.foliage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.dynamisengine.meshforge.mgi.MgiPackedMeshCodec;
import org.dynamisengine.meshforge.mgi.MgiValidationException;
import org.dynamisengine.meshforge.pack.buffer.PackedMesh;

public final class FoliageMeshPrep {
    private FoliageMeshPrep() {
    }

    /**
     * Loads the supplied base mesh and available numbered siblings up to the requested count.
     * For example, oak.mgi (or oak_lod0.mgi) can have oak_lod1.mgi and oak_lod2.mgi.
     * Missing optional levels are skipped. Every present asset must load successfully.
     */
    public static MeshLodSet prepare(final String meshPath, final int lodCount, final float billboardDistance)
        throws IOException {
        final Path base = Path.of(meshPath);
        final List<PackedMesh> lods = new ArrayList<>();
        lods.add(loadCooked(base));

        final String filename = base.getFileName().toString();
        final int dot = filename.lastIndexOf('.');
        final int suffixStart = dot > 0 ? dot : filename.length();
        final String extension = filename.substring(suffixStart);
        final String stem = filename.substring(0, suffixStart);
        final String prefix = stem.endsWith("_lod0") ? stem.substring(0, stem.length() - 5) : stem;
        for (int level = 1; level < lodCount; level++) {
            final Path cooked = base.resolveSibling(prefix + "_lod" + level + extension);
            if (!Files.notExists(cooked)) {
                lods.add(loadCooked(cooked));
            }
        }

        final float[] billboardVertices = new float[] {
            -0.5f, 0f, 0f, 0f, 0f,
             0.5f, 0f, 0f, 1f, 0f,
            -0.5f, 1f, 0f, 0f, 1f,
             0.5f, 1f, 0f, 1f, 1f
        };
        final int[] billboardIndices = new int[] {0, 1, 2, 2, 1, 3};

        return new MeshLodSet(lods, billboardDistance, billboardVertices, billboardIndices);
    }

    private static PackedMesh loadCooked(Path file) throws IOException {
        try {
            return MgiPackedMeshCodec.read(Files.readAllBytes(file)).mesh();
        } catch (MgiValidationException | IOException e) {
            throw new IOException("Failed to load cooked foliage mesh " + file, e);
        }
    }
}
