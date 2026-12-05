package org.dynamisengine.terrain.vulkan.lod;

import org.dynamisengine.vectrix.geometry.FrustumIntersection;

import org.dynamisengine.terrain.api.state.Vector3f;

public record CdlodSelectionUbo(
    FrustumIntersection frustum,
    Vector3f cameraPos,
    float screenSpaceError,
    float morphStart,
    float morphEnd,
    int totalPatchCount
) {
}
