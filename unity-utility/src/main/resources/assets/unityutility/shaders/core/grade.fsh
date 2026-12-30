#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// ColorModulator: tint. ModelOffset: saturation, contrast, brightness. TextureMat[0]: warmth, vignette.
uniform sampler2D InSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec4 pixel = texture(InSampler, texCoord);
    vec3 c = pixel.rgb * ModelOffset.z;
    float grey = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(grey), c, ModelOffset.x);
    // Around a middle that's darker than half, as the eye sees it; what's black stays black.
    c = pow(max(c, 0.0001) / 0.42, vec3(ModelOffset.y)) * 0.42;
    float warm = TextureMat[0].x;
    c *= vec3(1.0 + 0.22 * warm, 1.0 + 0.03 * warm, 1.0 - 0.24 * warm);
    // The tint keeps the light and dark of the picture.
    float light = dot(c, vec3(0.2126, 0.7152, 0.0722));
    vec3 tinted = ColorModulator.rgb * light / max(0.12, dot(ColorModulator.rgb, vec3(0.2126, 0.7152, 0.0722)));
    c = mix(c, min(tinted, vec3(1.0)) * 0.7 + ColorModulator.rgb * 0.06 + c * 0.3, ColorModulator.a);
    vec2 away = (texCoord - 0.5) * vec2(1.05, 1.0);
    c *= 1.0 - TextureMat[0].y * smoothstep(0.32, 0.86, length(away) * 1.25);
    fragColor = vec4(clamp(c, 0.0, 1.0), pixel.a);
}
