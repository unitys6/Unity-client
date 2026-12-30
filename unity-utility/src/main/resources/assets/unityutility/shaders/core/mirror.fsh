#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// Makes ground that lies flat shine as if it were wet, and mirrors what's on the screen in it.
// ModelViewMat: from the screen back into the world around the camera. TextureMat: the other way.
// ColorModulator: strength, how dark wet ground is, height of the ripples, colour of the sky as one number (below 0: none).
// ModelOffset: seconds, and where the camera is, so ripples stay in their places.
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;

in vec2 texCoord;

out vec4 fragColor;

const int STEPS = 44;

vec3 place(vec2 at, float depth) {
    vec4 p = ModelViewMat * vec4(vec3(at, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 place(vec2 at) {
    return place(at, texture(DepthSampler, at).r);
}

vec3 screen(vec3 p) {
    vec4 s = TextureMat * vec4(p, 1.0);
    return s.w <= 0.01 ? vec3(-1.0) : vec3(s.xy / s.w * 0.5 + 0.5, s.w);
}

// How the water lies: a few slow waves across each other.
vec2 ripple(vec2 p, float t) {
    vec2 r = vec2(0.0);
    r += vec2(0.8, 0.6) * cos(dot(p, vec2(0.8, 0.6)) * 2.1 + t * 0.9);
    r += vec2(-0.5, 0.86) * cos(dot(p, vec2(-0.5, 0.86)) * 3.7 - t * 1.2) * 0.6;
    r += vec2(0.98, -0.2) * cos(dot(p, vec2(0.98, -0.2)) * 7.9 + t * 1.9) * 0.3;
    return r;
}

float inside(vec2 s) {
    vec2 e = smoothstep(vec2(0.0), vec2(0.07), s) * smoothstep(vec2(0.0), vec2(0.07), 1.0 - s);
    return e.x * e.y;
}

void main() {
    vec4 own = texture(InSampler, texCoord);
    fragColor = own;
    float depth = texture(DepthSampler, texCoord).r;
    if (depth >= 1.0) return;
    vec3 p = place(texCoord, depth);
    float away = length(p);
    float seen = 1.0 - smoothstep(56.0, 110.0, away);
    if (seen <= 0.0) return;

    // Which way the surface faces, from the neighbours that lie on it.
    vec2 dot1 = 1.0 / vec2(textureSize(DepthSampler, 0));
    vec3 l = p - place(texCoord - vec2(dot1.x, 0.0)), r = place(texCoord + vec2(dot1.x, 0.0)) - p;
    vec3 d = p - place(texCoord - vec2(0.0, dot1.y)), u = place(texCoord + vec2(0.0, dot1.y)) - p;
    vec3 n = normalize(cross(dot(l, l) < dot(r, r) ? l : r, dot(d, d) < dot(u, u) ? d : u));
    if (dot(n, p) > 0.0) n = -n;
    float flat1 = smoothstep(0.90, 0.985, n.y);
    if (flat1 <= 0.0) return;

    vec3 look = p / away;
    vec2 wave = ripple(p.xz + ModelOffset.yz, ModelOffset.x) * ColorModulator.z;
    // Far away the waves are smaller than a pixel.
    vec3 mirror = normalize(vec3(-wave * (1.0 - smoothstep(12.0, 70.0, away) * 0.7), 1.0).xzy);
    vec3 way = reflect(look, mirror);
    way.y = max(way.y, 0.015);
    way = normalize(way);

    // Along the way until it's behind something that's on the screen.
    vec3 found = vec3(0.0);
    float hit = 0.0, step1 = 0.12 + away * 0.006, gone = step1;
    vec3 start = p + n * (0.01 + away * 0.0015);
    for (int i = 0; i < STEPS; i++) {
        vec3 s = screen(start + way * gone);
        if (s.z <= 0.0 || s.x < 0.0 || s.x > 1.0 || s.y < 0.0 || s.y > 1.0) break;
        float there = texture(DepthSampler, s.xy).r;
        if (there < 1.0) {
            float behind = length(start + way * gone) - length(place(s.xy, there));
            if (behind > 0.0 && behind < step1 * 1.6 + 0.35) {
                float low = gone - step1, high = gone;
                for (int k = 0; k < 5; k++) {
                    float mid = (low + high) * 0.5;
                    vec3 m = screen(start + way * mid);
                    if (length(start + way * mid) > length(place(m.xy))) high = mid;
                    else low = mid;
                }
                s = screen(start + way * high);
                found = texture(InSampler, s.xy).rgb;
                hit = inside(s.xy);
                break;
            }
        }
        step1 *= 1.13;
        gone += step1;
    }

    // The sky: what's seen of it in that direction, or else its colour.
    vec3 sky = vec3(0.0);
    float clear = 0.0;
    float packed1 = ColorModulator.w;
    if (packed1 >= 0.0) {
        vec3 plain = vec3(floor(packed1 / 65536.0), floor(mod(packed1, 65536.0) / 256.0), mod(packed1, 256.0)) / 255.0;
        vec3 s = screen(way * 4000.0);
        float real = s.z > 0.0 ? inside(s.xy) : 0.0;
        if (real > 0.0 && texture(DepthSampler, s.xy).r < 1.0) real = 0.0;
        sky = mix(plain, texture(InSampler, s.xy).rgb, real);
        clear = 1.0;
    }
    vec3 light = mix(sky, found, hit);
    float any = max(hit, clear);

    // Shallow looks reflect most, as on real water.
    float shallow = pow(1.0 - clamp(-look.y, 0.0, 1.0), 2.5);
    float much = ColorModulator.x * flat1 * seen * any * mix(0.28, 0.92, shallow);
    vec3 wet = own.rgb * (1.0 - ColorModulator.y * flat1 * seen);
    fragColor = vec4(mix(wet, light, much), own.a);
}
