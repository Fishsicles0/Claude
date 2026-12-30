#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Material finishes for cosmetics. One pipeline is compiled per finish (FINISH_*), so there is no branch per pixel.
// Every finish keeps the item's own texture readable: highlights are capped and sit at the edges.

//#if MC26
//$$ #include <minecraft:fog.glsl>
//$$ #include <minecraft:dynamictransforms.glsl>
//$$ #include <minecraft:globals.glsl>
//#else
#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:globals.glsl>
//#endif

uniform sampler2D Sampler0;

//#if MC26
//$$ layout(location = 0) in float sphericalVertexDistance;
//$$ layout(location = 1) in float cylindricalVertexDistance;
//$$ layout(location = 2) in vec4 tint;
//$$ layout(location = 3) in vec2 faceLight;
//$$ layout(location = 4) in vec4 lightMapColor;
//$$ layout(location = 5) in vec4 overlayColor;
//$$ layout(location = 6) in vec2 texCoord0;
//$$ layout(location = 7) in vec3 toEye;
//$$ layout(location = 8) in vec3 surfaceNormal;
//$$ layout(location = 0) out vec4 fragColor;
//#else
in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 tint;
in vec2 faceLight;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;
in vec3 toEye;
in vec3 surfaceNormal;

out vec4 fragColor;
//#endif

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

// a soft spectrum: never fully saturated, so it reads as a coating rather than a rainbow
vec3 spectrum(float t) {
    return 0.62 + 0.38 * cos(6.2831853 * (t + vec3(0.0, 0.33, 0.67)));
}

void main() {
    vec4 tex = texture(Sampler0, texCoord0);
    if (tex.a < ALPHA_CUTOUT) {
        discard;
    }
    vec4 base = tex * tint * ColorModulator;
    float diffuse = gl_FrontFacing ? faceLight.x : faceLight.y;
    vec3 n = normalize(surfaceNormal);
    vec3 v = normalize(toEye);
    float facing = abs(dot(n, v));
    float fresnel = pow(1.0 - facing, 3.0);
    // GameTime runs 0..1 over 20 minutes; whole numbers of cycles keep the wrap seamless
    float seconds = GameTime * 1200.0;
    vec3 lit = base.rgb * diffuse * lightMapColor.rgb;
    vec3 rgb = lit;
    float alpha = base.a;

#if defined(FINISH_MATTE)
    // flat and quiet: less contrast between faces, a touch less colour
    float soft = mix(diffuse, 0.86, 0.6);
    rgb = mix(vec3(dot(base.rgb, LUMA)), base.rgb, 0.86) * soft * lightMapColor.rgb;
#elif defined(FINISH_METAL)
    // a studio strip light reflected in the surface: it slides as you or the camera turn
    vec3 r = reflect(-v, n);
    float strip = smoothstep(0.35, 0.95, sin(r.y * 5.0 + r.x * 2.0 + texCoord0.y * 3.0));
    float level = dot(base.rgb, LUMA);
    vec3 metal = mix(base.rgb, base.rgb * base.rgb * 1.25, 0.55) * mix(0.75, 1.1, diffuse);
    metal += (0.55 + 0.45 * base.rgb) * strip * (0.12 + 0.45 * level);
    metal += base.rgb * fresnel * 0.55;
    rgb = metal * lightMapColor.rgb;
#elif defined(FINISH_GLOW)
    // lights itself, brightest where the art is bright, with a thin edge; dark lines in the art stay dark
    float level = smoothstep(0.25, 0.85, max(base.r, max(base.g, base.b)));
    float breathe = 0.92 + 0.08 * sin(6.2831853 * seconds / 4.0);
    rgb = mix(lit, base.rgb * breathe, 0.35 + 0.65 * level);
    rgb += (1.0 - rgb) * base.rgb * fresnel * 0.45;
#elif defined(FINISH_GLASS)
    // clear face on, denser and brighter toward the edge
    rgb = lit * 0.85 + (0.55 + 0.45 * base.rgb) * fresnel * 0.7 * max(lightMapColor.rgb, vec3(0.25));
    alpha *= mix(0.42, 0.95, clamp(fresnel * 1.6, 0.0, 1.0));
#elif defined(FINISH_HOLO)
    // thin-film colour that shifts with the view and drifts once every 8 seconds, strongest at the edge
    vec3 film = spectrum(facing * 1.3 + (texCoord0.x + texCoord0.y) * 0.9 + seconds / 8.0);
    float level = dot(base.rgb, LUMA);
    rgb = mix(lit, film * (0.35 + 0.65 * level) * max(lightMapColor.rgb, vec3(0.35)), 0.30 + 0.45 * (1.0 - facing));
    rgb += film * fresnel * 0.35;
#endif

    rgb = mix(overlayColor.rgb, min(rgb, vec3(1.0)), overlayColor.a);
    fragColor = apply_fog(vec4(rgb, alpha), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
