#version 450

layout(location=0) in vec2 inUV;
layout(location=1) in vec2 inScreenUV;
layout(location=2) in vec3 inWorldPos;
layout(location=0) out vec4 outColor;

layout(set=0, binding=0) uniform sampler2D depthBuffer;
layout(set=0, binding=1) uniform sampler2D colorBuffer;
layout(set=0, binding=2) uniform sampler2D waterNormal;
layout(set=0, binding=3) uniform sampler3D aerialLut;
#ifdef BOUNDED_LAKE
layout(location=3) in vec2 inTileUV;
layout(set=0, binding=4) uniform usampler2D lakeCover;
layout(set=0, binding=5) uniform sampler2D groundMetres;
#endif

layout(set=1, binding=0) uniform WaterUBO {
    float waterElevation;
    float foamDepthThreshold;
    float normalScrollSpeed;
    float normalTiling;
    vec3  shallowColor;  float tileX;
    vec3  deepColor;     float tileZ;
    float gameTime;
    float terrainSizeX;
    float terrainSizeZ;
    float pad2;
};

layout(set=1, binding=1) uniform WeatherUBO {
    float snowIntensity;
    float wetness;
    float rainIntensity;
    float windSpeed;
    vec3  windDirection; float pad;
};

void main() {
#ifdef BOUNDED_LAKE
    // Match the CPU bilinear query and descend to a connected corner in saddle cells.
    ivec2 last = textureSize(groundMetres, 0) - 1;
    vec2 pos = clamp(inTileUV, 0.0, 1.0) * vec2(last);
    ivec2 lo = min(ivec2(pos), max(last - 1, ivec2(0)));
    ivec2 hi = min(lo + 1, last);
    vec2 f = pos - vec2(lo);
    float a = texelFetch(groundMetres, lo, 0).r;
    float b = texelFetch(groundMetres, ivec2(hi.x, lo.y), 0).r;
    float c = texelFetch(groundMetres, ivec2(lo.x, hi.y), 0).r;
    float d = texelFetch(groundMetres, hi, 0).r;
    float west = mix(a, c, f.y), east = mix(b, d, f.y);
    ivec2 corner = west <= east ? ivec2(lo.x, a <= c ? lo.y : hi.y)
                                : ivec2(hi.x, b <= d ? lo.y : hi.y);
    float lakeDepth = waterElevation - mix(west, east, f.x);
    if (lakeDepth <= 0.0 || texelFetch(lakeCover, corner, 0).r != 2u) discard;
#endif
    float scroll = gameTime * normalScrollSpeed;
    vec2 uv1 = inUV + vec2( scroll,  scroll * 0.7);
    vec2 uv2 = inUV + vec2(-scroll * 0.8, scroll * 1.1);
    vec3 n1  = texture(waterNormal, uv1).rgb * 2.0 - 1.0;
    vec3 n2  = texture(waterNormal, uv2).rgb * 2.0 - 1.0;
    vec3 n   = normalize(n1 + n2);

#ifdef BOUNDED_LAKE
    float depthDiff = lakeDepth;
#else
    float sceneDepth = texture(depthBuffer, inScreenUV).r;
    float waterDepth = gl_FragCoord.z;
    float depthDiff  = max(sceneDepth - waterDepth, 0.0);
#endif
    float depthFactor= clamp(depthDiff / 10.0, 0.0, 1.0);
    vec3  waterColor = mix(shallowColor, deepColor, depthFactor);

    vec2 refrUV = inScreenUV + n.xz * 0.02 * (1.0 - depthFactor);
    vec3 refraction = texture(colorBuffer, refrUV).rgb;
    waterColor = mix(waterColor, refraction, 0.4 * (1.0 - depthFactor));

    float foamFactor = 1.0 - clamp(depthDiff / foamDepthThreshold, 0.0, 1.0);
    foamFactor = pow(foamFactor, 2.0);

    float rippleStrength = 1.0 + rainIntensity * 2.0;
    n = normalize(mix(vec3(0,1,0), n, rippleStrength));

    vec3 viewDir = normalize(vec3(0,1,0));
    float fresnel = pow(1.0 - max(dot(n, viewDir), 0.0), 4.0);

    vec3 finalColor = mix(waterColor, vec3(1.0), foamFactor);

    vec4 aerial = texture(aerialLut,
        vec3(inScreenUV, clamp(gl_FragCoord.z, 0.0, 1.0)));
    finalColor = finalColor * aerial.a + aerial.rgb;

    outColor = vec4(finalColor, mix(0.7, 0.95, depthFactor));
}
