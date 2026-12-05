package org.dynamisengine.terrain.meshforge.road;

import org.dynamisengine.meshforge.pack.buffer.PackedMesh;

public record GeneratedRoad(
    PackedMesh payload,
    float[] splatmaskData,
    int splatmaskWidth,
    int splatmaskHeight
) {
    public int vertexCount() {
        return payload.vertexCount();
    }

    public int indexCount() {
        return payload.indexCount();
    }
}
