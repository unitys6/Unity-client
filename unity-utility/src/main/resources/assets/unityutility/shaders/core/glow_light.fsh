#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Lays the light over the picture. ModelOffset: width of the line in pixels, strength of the glow, tint of the shape.
// TextureMat[0]: the second colour. TextureMat[1]: seconds, whether the colours flow, width by height.
uniform sampler2D ShapeSampler;
uniform sampler2D GlowSampler;

in vec2 texCoord;

out vec4 fragColor;

vec4 shape(vec2 at) {
    vec4 c = texture(ShapeSampler, at);
#ifdef DEPTH
    return vec4(c.r < 1.0 ? 1.0 : 0.0);
#else
    return c.a > 0.01 ? vec4(c.rgb, 1.0) : vec4(0.0);
#endif
}

void main() {
    vec2 texel = 1.0 / vec2(textureSize(ShapeSampler, 0));
    vec4 here = shape(texCoord), soft = texture(GlowSampler, texCoord);
    float line = ModelOffset.x, strength = ModelOffset.y, fill = ModelOffset.z;
    // Far from any shape there's nothing to do.
    if (here.a == 0.0 && soft.a * strength < 0.002 && (strength > 0.0 || line <= 0.0)) discard;

    // How much of the shape lies within the line's width.
    vec4 near = vec4(0.0);
    if (here.a == 0.0 && line > 0.0) {
        for (int i = 0; i < 16; i++) {
            float angle = (float(i) + 0.5) * 0.3926991;
            near += shape(texCoord + vec2(cos(angle), sin(angle)) * line * (i % 2 == 0 ? 1.0 : 0.55) * texel);
        }
    }
    float edge = here.a == 0.0 ? smoothstep(0.0, 4.0, near.a) : 0.0;
    float glow = here.a == 0.0 ? pow(clamp(soft.a * 2.0, 0.0, 1.0), 1.35) * strength : 0.0;

    vec3 own = here.a > 0.0 ? here.rgb : near.a > 0.0 ? near.rgb / near.a : soft.a > 0.0 ? soft.rgb / soft.a : vec3(1.0);
    float flow = TextureMat[1].y > 0.0 ? 0.5 + 0.5 * sin((texCoord.x * TextureMat[1].z - texCoord.y) * 7.0 + TextureMat[1].x * 2.2) : 0.0;
    vec4 light = mix(ColorModulator, TextureMat[0], flow);
    vec3 color = own * light.rgb;

    // The line is a little whiter than its light. The glow covers less than it shines, so it brightens what's behind.
    float a = edge * light.a, g = glow * light.a * (1.0 - edge), f = here.a * fill * light.a;
    fragColor = vec4(mix(color, vec3(1.0), 0.3) * a + color * (g + f), a + g * 0.55 + f);
}
