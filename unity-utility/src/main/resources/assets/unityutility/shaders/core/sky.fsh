#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// The painted sky at full size: the clouds from sky_clouds.fsh, stars behind them, and the haze where the world ends.
// ModelViewMat turns a place on the screen into the direction seen there. ColorModulator: main colour.
// TextureMat[1]: colour of the haze along the horizon. TextureMat[2]: seconds, brightness, stars, style.
// TextureMat[0]: second colour. TextureMat[3]: how large the planets are (0 for none), whether stars fall.
// ModelOffset: size of a pixel in radians, whether it's black below the horizon.
uniform sampler2D CloudSampler;

in vec2 texCoord;

out vec4 fragColor;

#define TIME TextureMat[2].x

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

// Stars on the faces of a cube, so they're as dense everywhere. Never smaller than a pixel, only fainter.
float stars(vec3 d, float cells, float share) {
    vec3 a = abs(d);
    vec2 uv;
    float face;
    if (a.x >= a.y && a.x >= a.z) { uv = d.zy / a.x; face = d.x > 0.0 ? 0.0 : 1.0; }
    else if (a.y >= a.z) { uv = d.xz / a.y; face = d.y > 0.0 ? 2.0 : 3.0; }
    else { uv = d.xy / a.z; face = d.z > 0.0 ? 4.0 : 5.0; }
    vec2 at = uv * cells, cell = floor(at), seed = cell + face * 311.0;
    float chance = hash(seed);
    if (chance > share) return 0.0;
    vec2 middle = vec2(0.2) + 0.6 * vec2(hash(seed + 7.1), hash(seed + 19.7));
    // Most are faint, a few stand out.
    float rank = pow(hash(seed + 3.3), 7.0), size = mix(0.0009, 0.0024, rank), radius = max(size, ModelOffset.x * 0.75);
    float away = length(fract(at) - middle) / cells, twinkle = 0.75 + 0.25 * sin(TIME * (0.5 + 1.6 * hash(seed + 5.5)) + chance * 700.0);
    float light = smoothstep(radius * 1.5, radius * 0.3, away) * min(1.0, size * size / (radius * radius) * 2.2) * mix(0.22, 1.0, rank + 0.35 * hash(seed + 11.9));
    return (light + rank * 0.22 * exp(-away * 420.0)) * twinkle;
}

float grain(vec3 p) {
    vec3 c = floor(p), f = p - c, u = f * f * (3.0 - 2.0 * f);
    vec2 o = vec2(0.0, 1.0);
    #define AT(a) hash(c.xy + (a).xy + (c.z + (a).z) * 57.0)
    float low = mix(mix(AT(o.xxx), AT(o.yxx), u.x), mix(AT(o.xyx), AT(o.yyx), u.x), u.y), high = mix(mix(AT(o.xxy), AT(o.yxy), u.x), mix(AT(o.xyy), AT(o.yyy), u.x), u.y);
    return mix(low, high, u.z);
}

float rough(vec3 p) {
    return grain(p) * 0.55 + grain(p * 2.1 + 7.0) * 0.28 + grain(p * 4.3 + 3.0) * 0.17;
}

const vec3 SUN = vec3(-0.4767, 0.5720, 0.6674);

// A ball in the sky: where it's hit, or a w below 0. The middle is one away, and r is its size.
vec4 ball(vec3 d, vec3 m, float r) {
    float b = dot(d, m), q = b * b - 1.0 + r * r;
    return b <= 0.0 || q <= 0.0 ? vec4(-1.0) : vec4((d * (b - sqrt(q)) - m) / r, b - sqrt(q));
}

// Soft towards its edge, by one pixel.
float cover(vec3 d, vec3 m, float r) {
    return dot(d, m) <= 0.0 ? 0.0 : 1.0 - smoothstep(r - ModelOffset.x * 1.6, r, length(cross(d, m)));
}

vec3 planets(vec3 color, vec3 d, float size, float bright) {
    // A giant with bands and rings.
    vec3 m = normalize(vec3(0.66, 0.46, -0.60)), axis = normalize(vec3(0.38, 0.86, 0.34));
    float r = 0.150 * size, near = dot(d, m);
    if (near > 0.5) {
        vec4 hit = ball(d, m, r);
        float flat1 = dot(d, axis), t = abs(flat1) < 1e-4 ? -1.0 : dot(m, axis) / flat1;
        vec3 q = d * t - m;
        float away = length(q) / r, ring = 0.0;
        vec3 dust = vec3(0.0);
        if (t > 0.0 && away > 1.28 && away < 2.35) {
            float lane = grain(vec3(away * 26.0, 3.0, 1.0)) * 0.6 + grain(vec3(away * 71.0, 9.0, 1.0)) * 0.4;
            ring = smoothstep(1.28, 1.36, away) * smoothstep(2.35, 2.22, away) * (0.25 + 0.75 * lane) * (1.0 - 0.85 * smoothstep(0.035, 0.0, abs(away - 1.86)));
            // The planet's shadow lies across them.
            float along = dot(q, SUN), beside = length(q - SUN * along) / r;
            float lit = along < 0.0 ? smoothstep(0.93, 1.05, beside) : 1.0;
            dust = mix(vec3(0.96, 0.87, 0.74), ColorModulator.rgb, 0.45) * (0.08 + 0.92 * lit) * (0.55 + 0.45 * lane);
        }
        bool front = hit.w > 0.0 && t < hit.w;
        if (!front) color = mix(color, dust * bright, ring * 0.8);
        float solid = cover(d, m, r);
        if (solid > 0.0 && hit.w > 0.0) {
            vec3 n = hit.xyz;
            float lat = dot(n, axis), wild = rough(n * 3.2 + axis * TIME * 0.01) - 0.5;
            float band = 0.5 + 0.5 * sin(lat * 19.0 + wild * 3.4), fine = 0.5 + 0.5 * sin(lat * 53.0 + wild * 9.0);
            vec3 pale = mix(vec3(0.98, 0.89, 0.76), ColorModulator.rgb, 0.30), deep = mix(vec3(0.66, 0.44, 0.30), TextureMat[0].rgb, 0.40);
            float light = clamp(dot(n, SUN) * 1.15 + 0.12, 0.0, 1.0), rim = pow(1.0 - clamp(dot(n, -d), 0.0, 1.0), 3.0);
            vec3 body = mix(deep, pale, band * 0.75 + fine * 0.25) * (0.03 + 0.97 * light) + ColorModulator.rgb * rim * (0.08 + 0.55 * light);
            color = mix(color, body * bright, solid);
        }
        // A light around it.
        color += ColorModulator.rgb * exp(-max(0.0, length(cross(d, m)) - r) / r * 5.5) * 0.10 * (1.0 - solid) * bright;
        if (front) color = mix(color, dust * bright, ring * 0.8);
    }
    // And a small moon with craters, on the other side.
    m = normalize(vec3(-0.72, 0.34, 0.60));
    r = 0.062 * size;
    float solid = cover(d, m, r);
    if (solid > 0.0) {
        vec4 hit = ball(d, m, r);
        if (hit.w > 0.0) {
            vec3 n = hit.xyz;
            float land = rough(n * 2.6 + 4.0), pits = smoothstep(0.52, 0.70, rough(n * 7.0)), light = clamp(dot(n, normalize(vec3(0.2, 0.75, -0.5))) * 1.2 + 0.15, 0.0, 1.0);
            vec3 body = mix(vec3(0.42, 0.45, 0.53), vec3(0.88, 0.91, 0.97), land) * (1.0 - 0.32 * pits) * (0.04 + 0.96 * light);
            color = mix(color, body * bright, solid);
        }
    }
    return color + ColorModulator.rgb * exp(-max(0.0, length(cross(d, m)) - r) / r * 4.0) * (dot(d, m) > 0.0 ? 0.10 : 0.0) * (1.0 - solid) * bright;
}

// Now and then one falls: a bright head and a tail that fades.
float falling(vec3 d) {
    float light = 0.0;
    for (int i = 0; i < 3; i++) {
        float time = TIME * 0.23 + float(i) * 0.37, turn = floor(time), f = (time - turn) * 3.2;
        vec2 seed = vec2(turn, float(i) * 17.0);
        if (f > 1.0 || hash(seed) > 0.6) continue;
        float a = hash(seed + 3.0) * 6.2832, h = 0.35 + 0.45 * hash(seed + 5.0);
        vec3 from = normalize(vec3(cos(a), h, sin(a))), way = normalize(cross(from, normalize(vec3(hash(seed + 7.0) - 0.5, 0.9, hash(seed + 9.0) - 0.5))) + vec3(0.0, -0.45, 0.0));
        vec3 head = normalize(from + way * f * 0.55), tail = normalize(from + way * max(0.0, f * 0.55 - 0.16)), line = head - tail;
        float along = clamp(dot(d - tail, line) / max(1e-6, dot(line, line)), 0.0, 1.0), away = length(d - tail - line * along);
        float wide = max(0.0011, ModelOffset.x);
        light += smoothstep(wide * 1.6, 0.0, away) * along * along * smoothstep(0.0, 0.12, f) * smoothstep(1.0, 0.6, f);
    }
    return light;
}

void main() {
    vec4 far = ModelViewMat * vec4(texCoord * 2.0 - 1.0, 1.0, 1.0), near = ModelViewMat * vec4(texCoord * 2.0 - 1.0, -1.0, 1.0);
    vec3 d = normalize(far.xyz / far.w - near.xyz / near.w), color = texture(CloudSampler, texCoord).rgb;
    // The storm's overcast hides them all.
    if (TextureMat[2].z > 0.0 && TextureMat[2].w < 2.5) {
        // Bright clouds cover the stars.
        float clear = 1.0 - smoothstep(0.12, 0.5, max(color.r, max(color.g, color.b)));
        if (clear > 0.0) color += mix(vec3(1.0), ColorModulator.rgb, 0.25) * (stars(d, 34.0, 0.22 * TextureMat[2].z) + 0.7 * stars(d.zxy, 71.0, 0.10 * TextureMat[2].z)) * clear * TextureMat[2].y;
    }
    if (TextureMat[3].y > 0.0 && d.y > 0.0) color += mix(vec3(1.0), ColorModulator.rgb, 0.3) * falling(d) * TextureMat[2].y;
    if (TextureMat[3].x > 0.0) color = planets(color, d, TextureMat[3].x, TextureMat[2].y);
    // The world ends in this colour, so the sky begins with it.
    float haze = 1.0 - smoothstep(0.0, 0.2, abs(d.y));
    color = mix(color, TextureMat[1].rgb, haze * haze * TextureMat[1].a);
    if (ModelOffset.y > 0.0) color *= smoothstep(-0.05, 0.0, d.y);
    fragColor = vec4(color + (hash(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
}
