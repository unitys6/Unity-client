#version 330

#moj_import <minecraft:dynamictransforms.glsl>

// How much light reaches each place, from what stands around it: less in corners and in the sun's shadow (alpha), and
// what bright surfaces close by throw onto it (red, green, blue). Drawn small, and laid over the picture by bounced.fsh.
// ModelViewMat: from the screen back into the world around the camera. TextureMat: the other way.
// ColorModulator: corners, shadows of the sun, bounced light, how far it looks in blocks. ModelOffset: towards the sun, or 0.
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;

in vec2 texCoord;

out vec4 fragColor;

const int AROUND = 14, TOWARDS = 12;

vec3 place(vec2 at, float depth) {
    vec4 p = ModelViewMat * vec4(vec3(at, depth) * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 place(vec2 at) {
    return place(at, texture(DepthSampler, at).r);
}

vec3 screen(vec3 p) {
    vec4 s = TextureMat * vec4(p, 1.0);
    return s.w <= 0.02 ? vec3(-1.0) : vec3(s.xy / s.w * 0.5 + 0.5, s.w);
}

void main() {
    fragColor = vec4(0.0, 0.0, 0.0, 1.0);
    float depth = texture(DepthSampler, texCoord).r;
    if (depth >= 1.0) return;
    vec3 p = place(texCoord, depth);
    float away = length(p), seen = 1.0 - smoothstep(60.0, 110.0, away);
    if (seen <= 0.0) return;
    vec2 dot1 = 1.0 / vec2(textureSize(DepthSampler, 0));
    vec3 l = p - place(texCoord - vec2(dot1.x, 0.0)), r = place(texCoord + vec2(dot1.x, 0.0)) - p;
    vec3 d = p - place(texCoord - vec2(0.0, dot1.y)), u = place(texCoord + vec2(0.0, dot1.y)) - p;
    vec3 n = normalize(cross(dot(l, l) < dot(r, r) ? l : r, dot(d, d) < dot(u, u) ? d : u));
    if (dot(n, p) > 0.0) n = -n;
    vec3 side = normalize(abs(n.y) < 0.9 ? cross(n, vec3(0.0, 1.0, 0.0)) : cross(n, vec3(1.0, 0.0, 0.0))), over = cross(n, side);

    // Another turn for each of 16 dots beside each other, which bounced.fsh puts together again.
    ivec2 cell = ivec2(gl_FragCoord.xy) & 3;
    float turn = float((cell.x * 4 + cell.y * 7 + cell.x * cell.y * 3) & 15) / 16.0;
    float reach = ColorModulator.w * (1.0 + away * 0.02), hidden = 0.0;
    vec3 light = vec3(0.0), start = p + n * (0.02 + away * 0.002);
    for (int i = 0; i < AROUND; i++) {
        float k = (float(i) + turn) / float(AROUND), a = (float(i) * 2.399963 + turn * 6.2832), up = sqrt(1.0 - k * 0.92), flat1 = sqrt(1.0 - up * up);
        vec3 way = side * cos(a) * flat1 + over * sin(a) * flat1 + n * up;
        vec3 at = start + way * reach * mix(0.12, 1.0, fract(k * 5.0 + turn));
        vec3 s = screen(at);
        if (s.z <= 0.0 || s.x < 0.0 || s.x > 1.0 || s.y < 0.0 || s.y > 1.0) continue;
        vec3 q = place(s.xy), to = q - p;
        float gap = length(at) - length(q), far = length(to);
        if (gap <= 0.01 || far > reach * 1.7) continue;
        float close1 = 1.0 - smoothstep(reach * 0.7, reach * 1.7, far);
        hidden += close1;
        // What's in the way is lit itself, and passes some of it on.
        vec3 own = texture(InSampler, s.xy).rgb;
        float bright = max(own.r, max(own.g, own.b));
        light += own * own * smoothstep(0.35, 0.95, bright) * max(0.0, dot(n, to / max(far, 0.05))) * close1;
    }
    hidden /= float(AROUND);
    float open = 1.0 - ColorModulator.x * smoothstep(0.04, 0.85, hidden);

    // From here towards the sun: whether something close by is in the way.
    if (dot(ModelOffset, ModelOffset) > 0.5 && ColorModulator.y > 0.0) {
        float facing = dot(n, ModelOffset);
        if (facing > 0.05) {
            float shadow = 0.0, longest = 2.2 + away * 0.05;
            for (int i = 0; i < TOWARDS; i++) {
                float k = (float(i) + 0.35 + turn) / float(TOWARDS), go = longest * k * k + 0.05;
                vec3 at = start + ModelOffset * go, s = screen(at);
                if (s.z <= 0.0 || s.x < 0.0 || s.x > 1.0 || s.y < 0.0 || s.y > 1.0) break;
                float there = texture(DepthSampler, s.xy).r;
                if (there >= 1.0) continue;
                float gap = length(at) - length(place(s.xy, there));
                if (gap > 0.02 + away * 0.004 && gap < 0.55 + go * 0.5) {
                    shadow = 1.0 - smoothstep(0.55, 1.0, k);
                    break;
                }
            }
            open *= 1.0 - ColorModulator.y * shadow * smoothstep(0.05, 0.3, facing);
        }
    }
    fragColor = vec4(min(vec3(1.0), light / float(AROUND) * 2.6 * ColorModulator.z * seen), mix(1.0, open, seen));
}
