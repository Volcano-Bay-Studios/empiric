uniform sampler2D Sampler0;
// The emissive atlas, laid out like the block atlas in Sampler0.
uniform sampler2D Sampler3;

// 1 when drawing into a glow target, which holds linear light.
uniform float Linear;

in vec4 vertexColor;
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
    if (Linear > 0.5) {
        base.rgb = pow(base.rgb, vec3(2.2));
        emissive.rgb = pow(emissive.rgb, vec3(2.2));
    }
    fragColor = vec4(base.rgb * vertexColor.rgb * emissive.rgb * emissive.a, 1.0);
}
