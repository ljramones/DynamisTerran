package org.dynamisengine.terrain.meshforge.foliage;

import java.util.List;
import org.dynamisengine.meshforge.pack.buffer.PackedMesh;

public record MeshLodSet(
    List<PackedMesh> lods,
    float billboardDistance,
    float[] billboardVertices,
    int[] billboardIndices
) {
    public MeshLodSet {
        lods = List.copyOf(lods);
    }

    public int lodCount() {
        return lods.size();
    }
}
