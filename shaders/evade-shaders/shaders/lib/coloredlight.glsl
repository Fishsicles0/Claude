/* Evade Shaders - coloured light (Evade's own flood fill).
 *
 * 1. The shadow pass marks every block within 64 blocks of the camera in a 128x64x128 grid that moves with you:
 *    solid blocks stop light, light blocks start it in their own colour (block.properties ids 60-68, lava).
 * 2. shadowcomp.csh spreads that light one block per frame, like the game's own light: one level weaker each
 *    block, colours mixing where two lights meet, never through walls.
 * 3. Surfaces re-tint their block light with the colour found there. Only the colour changes: how bright block
 *    light is still comes from the game's light level, so nothing is lit that vanilla leaves dark.
 */
#ifndef EVADE_COLOREDLIGHT
#define EVADE_COLOREDLIGHT

#if COLORED_LIGHT > 0 && defined IRIS_FEATURE_CUSTOM_IMAGES && defined IRIS_FEATURE_COMPUTE_SHADERS
    #define COLORED_LIGHT_ON
#endif

const ivec3 VOX_SIZE = ivec3(128, 64, 128);
const ivec3 VOX_HALF = ivec3(64, 32, 64);
// Voxel values: 0 air (light passes), 1 solid (stops light), 2.. a light block (2 + group), LAVA_VOXEL lava.
const uint VOX_SOLID = 1u;
const uint LAVA_VOXEL = 11u;

/** The colour of each light group (luminance about 1), and its usual brightness 0..1. */
vec4 emitterLight(uint v) {
    vec3 c;
    float level = 1.0;
    switch (int(v) - 2) {
        case 0: c = vec3(1.00, 0.52, 0.20); level = 14.0 / 15.0; break; // warm flame
        case 1: c = vec3(0.22, 0.70, 1.00); level = 10.0 / 15.0; break; // soul fire
        case 2: c = vec3(1.00, 0.12, 0.06); level = 7.0 / 15.0; break;  // redstone
        case 3: c = vec3(1.00, 0.78, 0.42); break;                        // glowstone, lamps
        case 4: c = vec3(0.72, 0.88, 1.00); break;                        // sea lantern, beacon, end rod
        case 5: c = vec3(0.40, 1.00, 0.45); level = 14.0 / 15.0; break; // copper flame
        case 6: c = vec3(0.68, 0.30, 1.00); level = 10.0 / 15.0; break; // amethyst, crying obsidian, portal
        case 7: c = vec3(1.00, 0.30, 0.08); level = 3.0 / 15.0; break;  // magma
        case 8: c = vec3(0.35, 1.00, 0.78); level = 7.0 / 15.0; break;  // glow lichen, sea pickle, sculk
        case 9: c = vec3(1.00, 0.40, 0.10); break;                        // lava
        default: c = vec3(1.0); level = 0.0;
    }
    return vec4(c / dot(c, vec3(0.2126, 0.7152, 0.0722)), level);
}

/** The voxel a point (player space: relative to the camera) is in, in the grid around the camera. */
ivec3 voxelOf(vec3 playerPos) { return ivec3(floor(playerPos + fract(cameraPosition))) + VOX_HALF; }
bool inVolume(ivec3 v) { return all(greaterThanEqual(v, ivec3(0))) && all(lessThan(v, VOX_SIZE)); }

#if defined COLORED_LIGHT_ON && !defined SHADOW_PASS && !defined COMPUTE_PASS
uniform sampler3D lightSamplerA;
uniform sampler3D lightSamplerB;

/**
 * The spread light at a point: rgb its colour (luminance about 1), a its level 0..1. Smoothly blended between
 * blocks; zero outside the grid. The image written this frame: B on even frames, A on odd ones.
 */
vec4 coloredLightAt(vec3 playerPos) {
    vec3 p = playerPos + fract(cameraPosition) + vec3(VOX_HALF);
    if (any(lessThan(p, vec3(1.0))) || any(greaterThan(p, vec3(VOX_SIZE) - 1.0))) return vec4(0.0);
    vec3 uvw = p / vec3(VOX_SIZE);
    return (frameCounter & 1) == 0 ? texture(lightSamplerB, uvw) : texture(lightSamplerA, uvw);
}
#endif

#endif
