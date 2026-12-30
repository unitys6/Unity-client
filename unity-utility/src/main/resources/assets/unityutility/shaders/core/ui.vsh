#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV1;
in ivec2 UV2;
in float LineWidth;

out vec4 tint;
out vec2 local;
flat out vec2 halfSize;
flat out vec2 params;
flat out int mode;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    tint = Color;
    local = UV0;
    halfSize = vec2(UV1) / 8.0;
    params = vec2(UV2) / 8.0;
    mode = int(LineWidth + 0.5);
}
