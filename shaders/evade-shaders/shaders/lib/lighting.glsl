/* Evade Shaders - surface lighting.
 *
 * Fairness: brightness is anchored to the game's own lightmap texture, which already contains the light level,
 * the Brightness slider, night vision, the Darkness effect, lightning and the dimension's ambient light.
 *   - The "floor" (light level 0) and block light come straight from that texture, so a cave is never brighter
 *     than in vanilla. Block light is only re-tinted (same brightness).
 *   - Sky light is re-shaped into sun/moon light (with shadows) + sky ambient, scaled by the energy vanilla
 *     gives that sky-light level, so it vanishes exactly where vanilla's sky light does.
 */
#ifndef EVADE_LIGHTING
#define EVADE_LIGHTING

uniform sampler2D lightmap;
#include "/lib/coloredlight.glsl"

// Warm torch colour: whiter close to the source, deeper orange as it fades. Luminance ~1.
vec3 blockLightTint(float level) {
    vec3 c = mix(vec3(1.0, 0.55, 0.26), vec3(1.0, 0.80, 0.58), level * level);
    return c / luma(c);
}

struct LightInputs {
    vec2  lm;          // lightmap coordinates exactly as the game passes them (block, sky)
    vec3  playerPos;   // position relative to the camera (for coloured light)
    vec3  normal;      // world-space normal
    float NdotL;       // dot(normal, light direction), may be negative
    vec3  shadow;      // light visibility from the shadow map (1 if no shadows)
    float foliage;     // 1 for plants/leaves: softer wrap lighting
    vec3  directCol;   // directLightColor()
    vec3  ambientCol;  // ambientLightColor()
};

// Share of the last surfaceLight() result that is ambient (sky ambient, the light-level-0 floor and most block
// light), 0..1: the part screen-space ambient occlusion may darken. Direct sun/moon light is left alone.
float lightAmbientShare = 1.0;

vec3 surfaceLight(LightInputs li) {
    const float LM0 = 1.0 / 32.0;
    vec3 floorL = toLinear(texture(lightmap, vec2(LM0, LM0)).rgb);
    vec3 blockL = toLinear(texture(lightmap, vec2(li.lm.x, LM0)).rgb);
    vec3 skyL   = toLinear(texture(lightmap, vec2(LM0, li.lm.y)).rgb);

    vec3 blockOnly = max(blockL - floorL, 0.0);
#ifdef WARM_BLOCKLIGHT
    float blockLevel = saturate((li.lm.x - LM0) * 16.0 / 15.0);
    vec3 tint = blockLightTint(blockLevel);
#else
    vec3 tint = blockOnly / max(luma(blockOnly), 1e-4);
#endif
#ifdef COLORED_LIGHT_ON
    // The colour of the light that reached this spot (half a block out from the surface, so a wall picks up the
    // light in front of it). Fades back to the warm tint where the spread light is weak or missing.
    vec4 cl = coloredLightAt(li.playerPos + li.normal * 0.5);
    tint = mix(tint, cl.rgb, smoothstep(0.02, 0.25, cl.a) * 0.9);
#endif
    blockOnly = luma(blockOnly) * tint;
    vec3 light = floorL + blockOnly;
    float ambientPart = luma(floorL) + 0.6 * luma(blockOnly);

    if (isOverworld()) {
        float skyEnergy = max(luma(skyL) - luma(floorL), 0.0);
        float ndl = li.foliage > 0.5 ? 0.35 + 0.65 * abs(li.NdotL) : max(li.NdotL, 0.0);
        vec3 direct = li.directCol * ndl * li.shadow * 1.65;
        float upness = li.foliage > 0.5 ? 0.6 : li.normal.y;
        vec3 ambient = li.ambientCol * (0.34 + 0.18 * upness + 0.04 * li.normal.x);
        // Swimming: the game lifts the light as your eyes get used to the water, and the tone curve would undo that.
        if (isEyeInWater == 1) ambient *= 1.9;
        light += skyEnergy * (direct + ambient);
        ambientPart += skyEnergy * luma(ambient);
    } else {
        vec3 skyOnly = max(skyL - floorL, 0.0);
        light += skyOnly; // Nether/End: exactly as bright as vanilla
        if (hasCeiling) light *= 1.2; // the tone curve deepens shadows, and the Nether is all shadow: give that back
        // The game lights the End in sickly green; a paler light lets end stone show its own colour.
        if (!hasCeiling) light = mix(light, luma(light) * vec3(1.07, 0.96, 1.10), 0.85);
        ambientPart += luma(skyOnly);
    }
    lightAmbientShare = saturate(ambientPart / max(luma(light), 1e-4));
    return light;
}

#endif
