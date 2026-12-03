#version 450
layout(set=0, binding=0) uniform sampler2D ground;
layout(push_constant) uniform Check { float expected; } checkHeight;
void main() {
    if (texelFetch(ground, ivec2(0), 0).r != checkHeight.expected) discard;
}
