// The glow pass over empiric:model. The position must be worked out exactly as model.vsh does, so the depth matches.
layout(location = 0) in vec3 Position;
layout(location = 2) in vec2 UV0;

layout(location = 5) in vec4 PoseColumn0;
layout(location = 6) in vec4 PoseColumn1;
layout(location = 7) in vec4 PoseColumn2;
layout(location = 8) in vec4 PoseColumn3;
layout(location = 13) in vec4 Tint;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 tint;
out vec2 texCoord0;

void main() {
    mat4 pose = mat4(PoseColumn0, PoseColumn1, PoseColumn2, PoseColumn3);
    gl_Position = ProjMat * ModelViewMat * pose * vec4(Position, 1.0);
    tint = Tint;
    texCoord0 = UV0;
}
