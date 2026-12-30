#version 330

// Unity Utility's whole interface goes through this one shader, so a screen is a single draw call.
// `local` is in physical pixels from the shape's centre (or atlas coordinates, for glyphs).
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:globals.glsl>

uniform sampler2D Sampler0;     // the font atlas
uniform sampler2D Sampler1;     // the blurred world; the atlas again when nothing is made of glass

in vec4 tint;
in vec2 local;
flat in vec2 halfSize;
flat in vec2 params;
flat in int mode;

out vec4 fragColor;

const float TAU = 6.28318531;

float roundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

// Less than one step of an 8-bit colour, different for every pixel: wide dark gradients show no bands.
float grain() {
    return (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;
}

void main() {
    vec4 color = tint;
    float coverage = 1.0;
    if (mode == 0) {            // filled rounded box; params: radius
        coverage = clamp(0.5 - roundedBox(local, halfSize, params.x), 0.0, 1.0);
        color.rgb += grain();
    } else if (mode == 1) {     // outline just inside the box; params: radius, width
        float d = roundedBox(local, halfSize, params.x);
        coverage = clamp(0.5 - (abs(d + params.y * 0.5) - params.y * 0.5), 0.0, 1.0);
    } else if (mode == 2) {     // soft shadow or glow; params: radius, softness
        float d = roundedBox(local, halfSize, params.x);
        float t = clamp(0.5 - d / (2.0 * params.y), 0.0, 1.0);
        coverage = t * t * (3.0 - 2.0 * t) + grain();
    } else if (mode == 3) {     // glyph; params: distance range in pixels, extra weight in pixels
        coverage = clamp((texture(Sampler0, local).r - 0.5) * params.x + params.y + 0.5, 0.0, 1.0);
    } else if (mode == 4) {     // moon: a disc minus a disc offset by params.y; params: radius, offset
        float disc = length(local) - params.x;
        float shade = length(local - vec2(params.y, 0.0)) - params.x * 1.04;
        coverage = clamp(0.5 - max(disc, -shade), 0.0, 1.0);
    } else if (mode == 6) {     // frosted glass; params: radius, opacity x 128. The tint's alpha says how much it covers
        coverage = clamp(0.5 - roundedBox(local, halfSize, params.x), 0.0, 1.0) * params.y / 128.0;
        vec3 behind = texture(Sampler1, gl_FragCoord.xy / ScreenSize).rgb;
        behind = mix(vec3(dot(behind, vec3(0.299, 0.587, 0.114))), behind, 1.25);
        color = vec4(mix(behind, tint.rgb, tint.a) + grain(), 1.0);
    } else if (mode == 7) {     // part of a ring, clockwise from the top; halfSize: start and length x 64, params: radius, width
        // A negative width means a tail: nothing at the start, full at the end.
        float start = halfSize.x / 64.0, turn = halfSize.y / 64.0, thick = abs(params.y) * 0.5, middle = params.x - thick;
        float d = abs(length(local) - middle) - thick, along = mod(atan(local.x, -local.y) - start, TAU);
        if (along > turn) {
            vec2 a = vec2(sin(start), -cos(start)) * middle, b = vec2(sin(start + turn), -cos(start + turn)) * middle;
            float da = length(local - a), db = length(local - b);
            d = min(da, db) - thick;
            along = da < db ? 0.0 : turn;
        }
        coverage = clamp(0.5 - d, 0.0, 1.0) * (params.y < 0.0 ? along / turn : 1.0);
    }
    float alpha = color.a * coverage;
    if (alpha < 0.002) discard;
    fragColor = vec4(color.rgb, alpha) * ColorModulator;
}
