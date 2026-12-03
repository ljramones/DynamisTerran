package org.dynamisengine.terrain.meshforge.foliage;

import java.util.List;
import org.dynamisengine.meshforge.runtime.RuntimeGeometryPayload;

public record MeshLodSet(
    List<RuntimeGeometryPayload> lods,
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
