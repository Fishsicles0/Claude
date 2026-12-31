#version 330 compatibility
/* Evade Shaders - prepare: fills the sky table (colortex6, 192 x 96) before anything is drawn.
 * Across: how far round from the sun (0 = towards it, 1 = away). Up: height above the horizon, finer near it. */
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/sky.glsl"
#include "/lib/atmosphere.glsl"

in vec2 uv;

/* RENDERTARGETS: 6 */
layout(location = 0) out vec4 outSky;

void main() {
#if SKY_MODEL == 1
    if (!isOverworld()) { outSky = vec4(0.0); return; }
    // The sun moves slowly: each frame works out a quarter of the rows and keeps the rest from the frames before.
    vec4 kept = texelFetch(colortex6, ivec2(gl_FragCoord.xy), 0);
    if (((int(gl_FragCoord.y) >> 3) + frameCounter & 3) != 0 && kept.a > 0.5) { outSky = kept; return; }
    vec2 g = saturate((gl_FragCoord.xy - 0.5) / (SKY_TABLE - 1.0));
    float round_ = 2.0 * asin(g.x), up = asin(g.y * g.y); // see skyTable
    vec3 sun = sunDirWorld();
    // A low sun: the warm band along the horizon reaches higher up the sky and its colours carry further (the eye
    // sees a sunset as bigger and more colourful than the bare numbers do).
    float low = smoothstep(-0.26, -0.02, sun.y) * smoothstep(0.34, 0.06, sun.y);
    up *= mix(1.0, 0.30 + 0.70 * smoothstep(0.0, 0.9, up), low);
    up = mix(up, 0.55, rainStrength * 0.75);                          // an overcast sky is the same grey all over
    vec2 s = normalize(sun.xz + vec2(1e-5));
    vec2 flatDir = s * cos(round_) + vec2(-s.y, s.x) * sin(round_);
    vec3 dir = vec3(flatDir.x * cos(up), sin(up), flatDir.y * cos(up));
    vec3 sky = marchAtmosphere(dir, sun, goldenSun(sun)) * AIR_SUN;
    sky = max(mix(vec3(luma(sky)), sky, 1.0 + 0.55 * low), 0.0) * (1.0 - 0.12 * low);
    // Night: moonlit air (the moon is opposite the sun) and a faint glow so the sky stays deep blue, not black.
    float night = smoothstep(0.02, -0.22, sun.y);
    if (night > 0.0) {
        sky += marchAtmosphere(dir, -sun, -sun) * AIR_SUN * 0.0035 * night * NIGHT_LIGHT;
        sky += mix(vec3(0.0036, 0.0078, 0.0205), vec3(0.0016, 0.0032, 0.0098), smoothstep(0.0, 0.7, dir.y)) * night * NIGHT_LIGHT;
    }
    outSky = vec4(max(weatherTint(sky), 0.0), 1.0);
#else
    outSky = vec4(0.0);
#endif
}
