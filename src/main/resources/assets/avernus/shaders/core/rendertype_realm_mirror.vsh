#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 MirrorState;
in ivec2 Barycentric;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;

out vec3 viewPos;
out float shade;
out vec4 glow;
out vec2 texCoord0;
out vec3 bary;
flat out ivec2 state;

void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    viewPos = view.xyz;
    float direct = max(dot(Normal, normalize(Light0_Direction)), 0.0) + max(dot(Normal, normalize(Light1_Direction)), 0.0);
    shade = min(0.4 + 0.6 * direct, 1.0);
    glow = Color;
    texCoord0 = UV0;
    vec2 b = vec2(Barycentric) / 255.0;
    bary = vec3(b, 1.0 - b.x - b.y);
    state = MirrorState;
}
