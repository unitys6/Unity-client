#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Clouds and lights of the painted skies, drawn small and enlarged by sky.fsh.
// ModelViewMat turns a place on the screen into the direction seen there. ColorModulator: main colour.
// TextureMat[0]: second colour. TextureMat[2]: seconds, brightness, stars, style. ModelOffset.x: size of a pixel in radians.
in vec2 texCoord;

out vec4 fragColor;

#define TIME TextureMat[2].x

vec3 slope(ivec3 c) {
    uint h = uint(c.x) * 0x8da6b343u ^ uint(c.y) * 0xd8163841u ^ uint(c.z) * 0xcb1ab31fu;
    h = (h ^ (h >> 15u)) * 0x2c1b3c6du;
    h = (h ^ (h >> 12u)) * 0x297a2d39u;
    h ^= h >> 15u;
    return vec3(uvec3(h, h >> 10u, h >> 20u) & 1023u) / 511.5 - 1.0;
}

// Gradient noise in space: smooth everywhere, without a seam in any direction. About -0.6 to 0.6.
float noise(vec3 p) {
    vec3 cell = floor(p), f = p - cell, u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    ivec3 i = ivec3(cell);
    const ivec2 o = ivec2(0, 1);
    float a = mix(dot(slope(i), f), dot(slope(i + o.yxx), f - vec3(1.0, 0.0, 0.0)), u.x);
    float b = mix(dot(slope(i + o.xyx), f - vec3(0.0, 1.0, 0.0)), dot(slope(i + o.yyx), f - vec3(1.0, 1.0, 0.0)), u.x);
    float c = mix(dot(slope(i + o.xxy), f - vec3(0.0, 0.0, 1.0)), dot(slope(i + o.yxy), f - vec3(1.0, 0.0, 1.0)), u.x);
    float e = mix(dot(slope(i + o.xyy), f - vec3(0.0, 1.0, 1.0)), dot(slope(i + o.yyy), f - vec3(1.0)), u.x);
    return mix(mix(a, b, u.y), mix(c, e, u.y), u.z);
}

// Three layers, each finer and fainter.
float layers(vec3 p) {
    return noise(p) + 0.5 * noise(p * 2.03 + 11.7) + 0.25 * noise(p * 4.11 + 5.3);
}

vec3 bend(vec3 p, vec3 drift) {
    return vec3(noise(p + drift), noise(p + 17.3 - drift), noise(p + 41.9 + drift.zxy));
}

// Navy, a faint river of light across it, and curtains of the main colour low in the sky.
vec3 midnight(vec3 d, vec3 tone, vec3 second) {
    vec3 drift = vec3(TIME * 0.008, 0.0, TIME * 0.005), warp = bend(d * 1.5, drift), fine = bend(d * 4.1 + warp, -drift);
    float up = abs(d.y);
    vec3 color = mix(vec3(0.052, 0.098, 0.196), vec3(0.013, 0.019, 0.043), smoothstep(0.0, 0.75, up));
    float across = dot(d, normalize(vec3(0.55, 0.42, -0.72))) + warp.x * 0.20 + fine.y * 0.05;
    float band = exp(-across * across * 11.0), core = exp(-across * across * 60.0);
    float mist = layers(d * 3.3 + warp * 0.8 + fine * 0.5 + drift), lane = layers(d * 4.7 - warp * 1.3 + fine * 0.6 + 3.0);
    float river = band * smoothstep(-0.55, 0.65, mist) * (1.0 - 0.75 * smoothstep(0.02, 0.45, lane) * smoothstep(0.05, 0.6, band));
    color += mix(second, tone, 0.45) * river * 0.40 + mix(tone, vec3(1.0), 0.5) * core * river * 0.22;
    vec2 around = normalize(d.xz + 1e-4);
    float sway = warp.x * 1.5 + fine.x * 0.35;
    float curtain = noise(vec3(around * 3.2 + sway, up * 0.9) + drift * 2.0), folds = noise(vec3(around * 15.0 + sway * 4.0, up * 1.2) - drift * 3.0);
    float light = smoothstep(-0.05, 0.55, curtain) * (0.62 + 0.75 * folds) * smoothstep(0.80, 0.06, up) * smoothstep(0.0, 0.16, up);
    return color + mix(second, tone, 0.35 + 0.5 * smoothstep(0.5, 0.1, up)) * light * 0.52;
}

// Icy streaks running up to the top of a blue sky, almost white towards the horizon.
vec3 aurora(vec3 d, vec3 tone, vec3 second) {
    vec3 drift = vec3(TIME * 0.010, TIME * 0.004, 0.0), warp = bend(d * 1.7, drift);
    float up = abs(d.y);
    vec2 around = normalize(d.xz + 1e-4) * mix(1.0, 0.55, up);
    vec3 q = vec3(around * 4.2, up * 1.5) + warp * vec3(1.5, 1.5, 0.7);
    float streak = noise(q + drift) + 0.55 * noise(q * vec3(2.6, 2.6, 1.8) + 4.0 - drift) + 0.35 * noise(q * vec3(6.3, 6.3, 2.6) + 9.0);
    float puff = layers(d * 3.0 + warp * 1.5 + drift);
    float low = 1.0 - smoothstep(0.0, 0.62, up);
    float light = smoothstep(-0.22, 0.72, streak * 0.75 + puff * 0.55 + low * 0.42 - 0.10);
    vec3 sky = mix(second * 0.92, second * 0.40, smoothstep(0.05, 0.85, up));
    return mix(sky, mix(tone, vec3(1.0), 0.25 + 0.45 * low), light * mix(0.62, 0.95, low));
}

// Glowing gas in threads and veils, with dust in front of it.
vec3 galaxy(vec3 d, vec3 tone, vec3 second) {
    vec3 drift = vec3(TIME * 0.006, 0.0, TIME * 0.004), warp = bend(d * 1.15, drift), fine = bend(d * 2.6 + warp * 1.4, -drift);
    vec3 p = d * 1.7 + warp * 1.25 + fine * 0.55;
    float gas = noise(p + drift) + 0.5 * noise(p * 2.1 + 3.1) + 0.28 * noise(p * 4.3 + 8.7) + 0.16 * noise(p * 8.9 + 1.9);
    // Folded noise makes threads.
    float one = 1.0 - abs(noise(p * 2.3 + fine * 0.8 + 5.0) * 1.0 + 0.45 * noise(p * 5.7 - drift)) * 2.0, two = 1.0 - abs(noise(p * 4.9 + 13.0) + 0.4 * noise(p * 11.0)) * 2.2;
    float threads = pow(max(one, 0.0), 3.0) * 0.8 + pow(max(two, 0.0), 4.0) * 0.45;
    float dust = smoothstep(-0.05, 0.50, layers(d * 2.4 - warp * 1.7 + fine * 0.6 + 21.0));
    float dense = smoothstep(-0.70, 0.85, gas), hot = smoothstep(0.45, 1.0, dense);
    vec3 veil = mix(second * 0.42, mix(second, tone, 0.55), smoothstep(0.30, 0.80, dense)) * dense * dense;
    vec3 color = vec3(0.016, 0.007, 0.030) + veil * (0.42 + 0.75 * threads);
    color += tone * hot * (0.08 + 0.52 * threads) + mix(tone, vec3(1.0), 0.5) * hot * hot * threads * threads * 0.34;
    color *= 1.0 - 0.78 * dust;
    // Bright places keep their colour instead of burning out.
    return 1.0 - exp(-color * 1.15);
}

// How far off the nearest place is where n passes zero, in radians.
float away(float n) {
    // Where the noise is nearly flat the distance would jump about, so it counts as sloping a little.
    return abs(n) / max(length(vec2(dFdx(n), dFdy(n))) / ModelOffset.x, 0.8);
}

// Threads of light winding through a dark overcast.
vec3 storm(vec3 d, vec3 tone, vec3 second) {
    vec3 drift = vec3(0.0, TIME * 0.011, TIME * 0.006), warp = bend(d * 1.45, drift);
    float cloud = noise(d * 2.2 + warp * 1.2 + drift) + 0.5 * noise(d * 4.7 - warp * 1.0 - drift);
    vec3 color = second * (0.92 + 0.85 * cloud);
    vec3 q = d * 2.05 + warp * 1.35;
    float one = away(noise(q + drift * 1.6) + 0.16 * noise(q * 3.1 - drift)), two = away(noise(q.zxy * 1.2 + 7.7 - drift) + 0.14 * noise(q.zxy * 3.3 + drift));
    // Each thread is bright in places and all but gone in others, and that wanders along it.
    float shine = smoothstep(-0.22, 0.34, noise(d * 1.9 + vec3(TIME * 0.05, 3.1, 0.0))), other = smoothstep(-0.08, 0.40, noise(d * 1.9 + vec3(5.7, TIME * -0.045, 1.3)));
    float light = (smoothstep(0.0040, 0.0010, one) + 0.42 * exp(-one * 80.0) + 0.17 * exp(-one * 21.0)) * mix(0.12, 1.0, shine);
    light += (smoothstep(0.0036, 0.0010, two) + 0.36 * exp(-two * 88.0) + 0.14 * exp(-two * 23.0)) * other;
    return color + mix(tone, vec3(1.0), 0.35) * light;
}

void main() {
    vec4 far = ModelViewMat * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0), near = ModelViewMat * vec4(texCoord * 2.0 - 1.0, -1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w - near.xyz / near.w), tone = ColorModulator.rgb, second = TextureMat[0].rgb;
    int style = int(TextureMat[2].w + 0.5);
    vec3 color = style == 0 ? midnight(d, tone, second) : style == 1 ? aurora(d, tone, second) : style == 2 ? galaxy(d, tone, second) : storm(d, tone, second);
    // Too little for the eye, enough to keep dark gradients from forming steps.
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
    fragColor = vec4(color * TextureMat[2].y + (grain - 0.5) / 255.0, 1.0);
}
