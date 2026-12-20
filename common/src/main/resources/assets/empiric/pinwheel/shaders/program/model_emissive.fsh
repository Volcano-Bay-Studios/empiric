uniform sampler2D Sampler0;
// The emissive atlas, laid out like the block atlas in Sampler0.
uniform sampler2D EmissiveSampler;

uniform float CutoutThreshold;
uniform float Opaque;
// 1 when drawing into a glow target, which holds linear light.
uniform float Linear;

in vec4 tint;
in vec2 texCoord0;

out vec4 fragColor;

void main() {
    vec4 base = texture(Sampler0, texCoord0);
    if (base.a < CutoutThreshold) {
        discard;
    }
    vec4 emissive = texture(EmissiveSampler, texCoord0);
    if (emissive.a <= 0.0) {
        discard;
    }
    if (Linear > 0.5) {
        base.rgb = pow(base.rgb, vec3(2.2));
        emissive.rgb = pow(emissive.rgb, vec3(2.2));
    }
    float alpha = Opaque > 0.5 ? 1.0 : base.a * tint.a;
    fragColor = vec4(base.rgb * tint.rgb * emissive.rgb * emissive.a * alpha, 1.0);
}
