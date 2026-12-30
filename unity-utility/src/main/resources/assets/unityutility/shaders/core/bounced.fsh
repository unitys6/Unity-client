#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Lays the light from bounce.fsh over the picture. Sixteen dots together are one answer, and only those that are as far
// away as the place itself count, so it ends where things end. ModelViewMat: from the screen back into the world.
uniform sampler2D InSampler;
uniform sampler2D LightSampler;
uniform sampler2D DepthSampler;

in vec2 texCoord;

out vec4 fragColor;

float far(vec2 at) {
    vec4 p = ModelViewMat * vec4(vec3(at, texture(DepthSampler, at).r) * 2.0 - 1.0, 1.0);
    return length(p.xyz / p.w);
}

void main() {
    vec4 own = texture(InSampler, texCoord);
    fragColor = own;
    if (texture(DepthSampler, texCoord).r >= 1.0) return;
    float here = far(texCoord), all = 0.0;
    vec2 dot1 = 1.0 / vec2(textureSize(LightSampler, 0)), base = (floor(texCoord / dot1 - 0.5) + 0.5) * dot1;
    vec4 light = vec4(0.0);
    for (int y = -1; y <= 2; y++) for (int x = -1; x <= 2; x++) {
        vec2 at = base + vec2(x, y) * dot1;
        float w = 1.0 / (0.02 + abs(far(at) - here) / max(0.3, here * 0.03));
        light += texture(LightSampler, at) * w;
        all += w;
    }
    light /= all;
    // Bright things shine by themselves and keep their light.
    float glows = smoothstep(0.72, 0.98, min(own.r, min(own.g, own.b)));
    vec3 color = own.rgb * mix(light.a, 1.0, glows * 0.6);
    fragColor = vec4(color + light.rgb * (0.35 + 0.9 * own.rgb) * (1.0 - color * 0.7), own.a);
}
