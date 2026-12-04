package org.dynamisengine.terrain.meshforge.foliage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.dynamisengine.meshforge.api.Packers;
import org.dynamisengine.meshforge.loader.MeshLoaders;
import org.dynamisengine.meshforge.runtime.RuntimeGeometryPayload;
import org.dynamisengine.meshforge.runtime.cache.RuntimeGeometryLoader;

public final class FoliageMeshPrep {
    private FoliageMeshPrep() {
    }

    /**
     * Loads the supplied base mesh and available numbered siblings up to the requested count.
     * For example, oak.obj (or oak_lod0.obj) can have oak_lod1.obj and oak_lod2.obj.
     * Missing optional levels are skipped. Every present asset must load successfully.
     */
    public static MeshLodSet prepare(final String meshPath, final int lodCount, final float billboardDistance)
        throws IOException {
        final Path base = Path.of(meshPath);
        final var loader = new RuntimeGeometryLoader(MeshLoaders.defaults(), Packers.realtime());
        final List<RuntimeGeometryPayload> lods = new ArrayList<>();
        lods.add(loader.load(base).payload());

        final String filename = base.getFileName().toString();
        final int dot = filename.lastIndexOf('.');
        final int suffixStart = dot > 0 ? dot : filename.length();
        final String extension = filename.substring(suffixStart);
        final String stem = filename.substring(0, suffixStart);
        final String prefix = stem.endsWith("_lod0") ? stem.substring(0, stem.length() - 5) : stem;
        for (int level = 1; level < lodCount; level++) {
            final Path authored = base.resolveSibling(prefix + "_lod" + level + extension);
            if (!Files.notExists(authored)) {
                lods.add(loader.load(authored).payload());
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
}
