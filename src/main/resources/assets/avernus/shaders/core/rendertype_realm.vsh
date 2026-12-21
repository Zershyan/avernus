#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform int FogShape;

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out vec3 terrainPos;
out vec3 normal;
out vec4 lightColor;

void main() {
    vec3 pos = Position + ChunkOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    vertexDistance = FogShape == 0 ? length(pos) : max(length(pos.xz), abs(pos.y));
    lightColor = texture(Sampler2, clamp(vec2(UV2), 8.0, 248.0) / 256.0);
    vertexColor = Color;
    texCoord0 = UV0;
    terrainPos = Position;
    normal = Normal;
}
