#version 330 compatibility
/* Evade Shaders - final: bloom, exposure, tonemapping, colour grading, sharpening, vignette, output to sRGB.
 * Bloom reads the mip chain of the HDR image (Iris builds it because of the MipmapEnabled lines) and sums a few
 * blurred levels - cheap enough for integrated GPUs. */
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"

#ifdef TAA
uniform sampler2D colortex5; // the anti-aliased image, in full precision
#define SCENE colortex5
#ifdef BLOOM
const bool colortex5MipmapEnabled = true;
#endif
#else
uniform sampler2D colortex0;
#define SCENE colortex0
#ifdef BLOOM
const bool colortex0MipmapEnabled = true;
#endif
#endif

uniform sampler2D depthtex0;
uniform sampler2D depthtex1;

in vec2 uv;

layout(location = 0) out vec4 outColor;

// Evade's own curve. A smooth S on a log scale (x^p / (x^p + k)): gentle contrast in the shadows and a very long
// shoulder, so a sunset keeps its orange where a shorter curve would turn it white. It runs partly on each channel and
// partly on brightness alone, which keeps hues true but still lets the very brightest light burn out to white.
vec3 tonemapEvade(vec3 x) {
    const float P = 1.32, K = 0.345;  // K puts mid grey (0.18) at 0.23
    float peak = max(x.r, max(x.g, x.b));
    x = mix(vec3(luma(x)), x, 1.0 - 0.25 * peak / (peak + 6.0));
    vec3 c = pow(max(x, 0.0), vec3(P));
    c = c / (c + K);
    float l = max(luma(x), 1e-5);
    float lp = pow(l, P);
    vec3 h = x * (lp / (lp + K) / l);
    // Very bright light eases towards white; a strong colour (a red flower in the sun) only a little.
    float over = max(h.r, max(h.g, h.b));
    h = mix(h, vec3(1.0), 1.0 - exp(-max(l - 0.8, 0.0) * 0.22 - max(over - 1.0, 0.0) * 0.12));
    h = mix(min(h, 1.0), c, 0.35);
    float y = luma(h);
    h = mix(vec3(y), h, 1.0 + 0.24 * (1.0 - y) * smoothstep(0.03, 0.30, y)); // the curve pales bright colours: give that back
    return saturate(h * 1.03);
}
// ACES filmic curve, Narkowicz 2015 fit.
vec3 tonemapACES(vec3 x) { return saturate((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14)); }
// Soft: Reinhard on luminance with a white point, keeps hues.
vec3 tonemapSoft(vec3 x) {
    float l = luma(x);
    float m = l * (1.0 + l / 16.0) / (1.0 + l);
    return saturate(x * (m / max(l, 1e-5)));
}
// Neutral filmic (Hable 2010 curve).
vec3 hable(vec3 x) { return ((x * (0.15 * x + 0.05) + 0.004) / (x * (0.15 * x + 0.5) + 0.06)) - 0.0667; }
vec3 tonemapFilmic(vec3 x) { return saturate(hable(x * 2.0) / hable(vec3(11.2))); }

vec3 sampleScene(vec2 p) { return texture(SCENE, p).rgb; }

void main() {
    vec2 p = uv;
    if (isEyeInWater == 1) {
#ifdef UNDERWATER_WOBBLE
        p += vec2(sin(p.y * 24.0 + frameTimeCounter * 2.0), cos(p.x * 20.0 + frameTimeCounter * 1.7)) * 0.0012;
#endif
    }
    vec3 color = sampleScene(p);

    if (SHARPENING > 0.0) {   // Light unsharp mask (restores detail TAA softens). Clamped to avoid halos.
        vec2 t = 1.0 / vec2(viewWidth, viewHeight);
        vec3 nb = sampleScene(p + vec2(t.x, 0.0)) + sampleScene(p - vec2(t.x, 0.0))
                + sampleScene(p + vec2(0.0, t.y)) + sampleScene(p - vec2(0.0, t.y));
        vec3 sharp = color + (color - nb * 0.25) * float(SHARPENING);
        color = clamp(sharp, color * 0.5, color * 1.5 + 0.02);
    }

#ifdef BLOOM
    {
        vec3 bloom = vec3(0.0);
        float total = 0.0;
        vec2 t = 1.0 / vec2(viewWidth, viewHeight);
        for (int i = 2; i <= 7; i++) {
            float lod = float(i);
            vec2 o = t * exp2(lod) * 0.5;
            vec3 s = textureLod(SCENE, p + vec2( o.x,  o.y), lod).rgb + textureLod(SCENE, p + vec2(-o.x,  o.y), lod).rgb
                   + textureLod(SCENE, p + vec2( o.x, -o.y), lod).rgb + textureLod(SCENE, p + vec2(-o.x, -o.y), lod).rgb;
            float w = 1.0 / (1.0 + float(i - 2) * 0.6);
            bloom += s * 0.25 * w; total += w;
        }
        bloom /= total;
        // Energy-conserving: a small share of every pixel's light spreads out; very bright lights spread more.
        float amount = 0.045 * BLOOM_STRENGTH * LOOK_BLOOM * (isEyeInWater == 1 ? 2.5 : 1.0);
        color = mix(color, bloom, amount) + max(bloom - 1.5, 0.0) * 0.04 * BLOOM_STRENGTH * LOOK_BLOOM;
    }
#endif

    color *= EXPOSURE;
#ifdef AUTO_EXPOSURE
    // Eye adaptation from the light around the camera (smoothed over a few seconds by eyeBrightnessHalflife): up to
    // 1.25x in a dark cave, none in daylight or by a torch. The night sky counts as dim, so nights brighten a little
    // too. Not in the Nether or the End, whose fog and sky are graded for their own light.
    if (isOverworld()) {
        float sky = float(eyeBrightnessSmooth.y) / 240.0 * mix(0.3, 1.0, dayFactor());
        float block = float(eyeBrightnessSmooth.x) / 240.0 * 0.85;
        color *= mix(1.25, 1.0, smoothstep(0.04, 0.55, max(sky, block)));
    }
#endif
#if TONEMAP == 0
    color = tonemapEvade(color);
#elif TONEMAP == 3
    color = tonemapACES(color);
#elif TONEMAP == 1
    color = tonemapSoft(color);
#else
    color = tonemapFilmic(color);
#endif

    // Grading in display-referred linear space.
    color *= vec3(1.0 + LOOK_WARMTH, 1.0, 1.0 - LOOK_WARMTH);
    float l = luma(color);
    color = max(mix(vec3(l), color, SATURATION * LOOK_SAT), 0.0);
    color = toGamma(color);
    color = saturate((color - 0.5) * (CONTRAST * LOOK_CONTRAST) + 0.5);

#ifdef VIGNETTE
    vec2 c = uv - 0.5;
    color *= 1.0 - dot(c, c) * VIGNETTE_STRENGTH * 1.6;
#endif
    color += (ign(gl_FragCoord.xy) - 0.5) / 255.0; // dither away banding
    outColor = vec4(color, 1.0);
#if DEBUG_VIEW == 1
    // Developer view: distance (grey, 64 blocks = white), sky pixels red, hand blue.
    float d = texture(depthtex0, uv).r;
    outColor = d >= 1.0 ? vec4(1, 0, 0, 1) : d < 0.56 ? vec4(0, 0, 1, 1) : vec4(vec3(linearDepth(d) / 64.0), 1.0);
#elif DEBUG_VIEW == 3 || DEBUG_VIEW == 4
    outColor = vec4(texture(SCENE, uv).rgb, 1.0);
#elif DEBUG_VIEW == 5
    // HDR check: red where the scene buffer holds values above 1 (needs an HDR format to be in effect).
    outColor = vec4(max(texture(SCENE, uv).rgb, vec3(0.0)).r > 1.001 ? vec3(1, 0, 0) : outColor.rgb, 1.0);
#elif DEBUG_VIEW == 2
    float d = texture(depthtex1, uv).r;
    outColor = d >= 1.0 ? vec4(1, 0, 0, 1) : vec4(vec3(linearDepth(d) / 64.0), 1.0);
#endif
}
