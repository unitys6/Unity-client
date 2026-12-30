#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Blurs along one axis. ModelOffset.xy: how far, in parts of the picture.
uniform sampler2D InSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int i = -9; i <= 9; i++) {
        float t = float(i) / 9.0, w = exp(-3.5 * t * t);
        sum += texture(InSampler, texCoord + ModelOffset.xy * t) * w;
        weights += w;
    }
    fragColor = sum / weights;
}
