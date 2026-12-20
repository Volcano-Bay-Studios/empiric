#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler3;

in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 base = texture(Sampler0, texCoord0);
    if (base.a < 0.1) {
        discard;
    }
    vec4 emissive = texture(Sampler3, texCoord0);
    if (emissive.a <= 0.0) {
        discard;
    }
    fragColor = vec4(pow(base.rgb, vec3(2.2)) * pow(emissive.rgb, vec3(2.2)) * emissive.a, 1.0);
}
