#version 330

// The shapes that should glow, at half size: their colour, multiplied with how much of the pixel they cover.
uniform sampler2D ShapeSampler;

in vec2 texCoord;

out vec4 fragColor;

vec4 shape(ivec2 at) {
    vec4 c = texelFetch(ShapeSampler, clamp(at, ivec2(0), textureSize(ShapeSampler, 0) - 1), 0);
#ifdef DEPTH
    return vec4(c.r < 1.0 ? 1.0 : 0.0);
#else
    return c.a > 0.01 ? vec4(c.rgb, 1.0) : vec4(0.0);
#endif
}

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy) * 2;
    fragColor = (shape(at) + shape(at + ivec2(1, 0)) + shape(at + ivec2(0, 1)) + shape(at + ivec2(1, 1))) * 0.25;
}
