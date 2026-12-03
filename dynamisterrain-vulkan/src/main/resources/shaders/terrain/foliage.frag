#version 450
#extension GL_EXT_nonuniform_qualifier : require

layout(location=0) in vec3  inWorldPos;
layout(location=1) in vec3  inNormal;
layout(location=2) in vec2  inUV;
layout(location=3) in float inLodAlpha;
layout(location=4) in flat int inLayerIndex;

layout(location=0) out vec4 outAlbedo;
layout(location=1) out vec4 outNormalRough;
layout(location=2) out vec4 outORM;

// Vulkan accepts a runtime-sized table. When building a Metal pipeline, specialize
// the same shader to the capacity of its bound texture/sampler argument buffer.
#ifndef FOLIAGE_TEXTURE_COUNT
#define FOLIAGE_TEXTURE_COUNT
#endif
layout(set=2, binding=0) uniform sampler2D foliageTextures[FOLIAGE_TEXTURE_COUNT];

void main() {
    vec4 albedo = texture(foliageTextures[nonuniformEXT(inLayerIndex)], inUV);

    float threshold = mix(0.5, 0.1, inLodAlpha);
    if (albedo.a < threshold) discard;
    if (inLodAlpha < 0.1) discard;

    outAlbedo      = vec4(albedo.rgb, 1.0);
    outNormalRough = vec4(inNormal * 0.5 + 0.5, 0.8);
    outORM         = vec4(1.0, 0.8, 0.0, 1.0);
}
