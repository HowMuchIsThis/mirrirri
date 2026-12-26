#version 330 core
layout(location = 0) in vec3 aPos;     // カメラからの相対座標
layout(location = 1) in vec3 aNormal;
layout(location = 2) in float aBounces;
uniform mat4 uViewProj;
out vec3 vPos;
flat out vec3 vNormal;
flat out int vBounces;
void main() {
    vPos = aPos;
    vNormal = aNormal;
    vBounces = int(aBounces + 0.5);
    gl_Position = uViewProj * vec4(aPos, 1.0);
}
