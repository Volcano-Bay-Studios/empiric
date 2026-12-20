uniform sampler2D Sampler0;

// Fragments with less alpha than this are dropped, and Opaque forces the rest to full alpha.
uniform float CutoutThreshold;
uniform float Opaque;
// 0 draws normally, 1 shows the world space normal as a colour and 2 shows the face shade as grey.
uniform float DebugView;

in vec4 tint;
in vec3 lightColor;
in float frontShade;
in float backShade;
in vec4 overlayColor;
in vec2 texCoord0;
in vec3 worldNormal;
in vec3 viewNormal;

out vec4 fragColor;

void main() {
    // Back faces are drawn too, so they face the other way.
    float shade = gl_FrontFacing ? frontShade : backShade;
    if (DebugView > 1.5) {
        fragColor = vec4(vec3(shade), 1.0);
        return;
    }
    if (DebugView > 0.5) {
        fragColor = vec4(normalize(gl_FrontFacing ? worldNormal : -worldNormal) * 0.5 + 0.5, 1.0);
        return;
    }
    vec4 base = texture(Sampler0, texCoord0);
    if (base.a < CutoutThreshold) {
        discard;
    }
    if (Opaque > 0.5) {
        base.a = 1.0;
    }
    base *= tint;

    // #veil:albedo
    vec4 albedo = vec4(mix(overlayColor.rgb, base.rgb, overlayColor.a), base.a);
    // #veil:normal
    vec3 surfaceNormal = normalize(gl_FrontFacing ? viewNormal : -viewNormal);

    // The overlay is not lit, so a hurt flash shows in the dark.
    vec4 color = base * vec4(lightColor * shade, 1.0);
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    fragColor = color;
}
