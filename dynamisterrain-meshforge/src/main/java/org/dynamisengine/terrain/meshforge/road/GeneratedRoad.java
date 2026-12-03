package org.dynamisengine.terrain.meshforge.road;

import org.dynamisengine.meshforge.runtime.RuntimeGeometryPayload;

public record GeneratedRoad(
    RuntimeGeometryPayload payload,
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
