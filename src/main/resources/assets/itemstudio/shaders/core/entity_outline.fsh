#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

// The empty pixels beside a drawn picture in one color.
void main() {
    ivec2 size = textureSize(Sampler0, 0);
    ivec2 at = clamp(ivec2(texCoord0 * vec2(size)), ivec2(0), size - 1);
    if (texelFetch(Sampler0, at, 0).a > 0.0) {
        discard;
    }
    float found = 0.0;
    for (int x = -2; x <= 2; x++) {
        for (int y = -2; y <= 2; y++) {
            ivec2 near = at + ivec2(x, y);
            if (all(greaterThanEqual(near, ivec2(0))) && all(lessThan(near, size))) {
                found = max(found, step(0.1, texelFetch(Sampler0, near, 0).a));
            }
        }
    }
    if (found == 0.0) {
        discard;
    }
    fragColor = vertexColor * ColorModulator;
}
