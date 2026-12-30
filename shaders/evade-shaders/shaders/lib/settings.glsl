/*
 * Evade Shaders - free with Evade Client (evadeclient.com).
 * Every user option lives here so Iris can list it on the shader options screen.
 * Defaults are the MEDIUM profile; shaders.properties defines POTATO..ULTRA on top of these.
 * Option syntax (read by Iris):  #define NAME value // [allowed values]   or   #define FLAG / //#define FLAG
 */
#ifndef EVADE_SETTINGS
#define EVADE_SETTINGS

// ---------------------------------------------------------------- shadows
#define SHADOWS                          // Sun and moon shadows (a shadow map). Off = vanilla-cost lighting.
const int shadowMapResolution = 1536;    // [512 768 1024 1536 2048 3072 4096]
const float shadowDistance = 96.0;       // [48.0 64.0 80.0 96.0 128.0 160.0 192.0 256.0]
const float shadowDistanceRenderMul = 1.0;
const float sunPathRotation = -25.0;     // [-45.0 -35.0 -25.0 -15.0 0.0 15.0 25.0 35.0 45.0]
const bool shadowHardwareFiltering0 = true;
#define SHADOW_FILTER 1                  // [0 1 2]
#define SHADOW_SOFTNESS 1.0              // [0.5 0.75 1.0 1.5 2.0 3.0]
//#define COLORED_SHADOWS                // Light through stained glass is tinted
//#define FOLIAGE_TRANSLUCENCY           // Leaves and grass glow softly when backlit by the sun

// ---------------------------------------------------------------- lighting
#define COLORED_LIGHT 0                  // [0 1] Light blocks light the world in their own colour: torches orange, soul fire blue, redstone red, amethyst purple
#define WARM_BLOCKLIGHT                  // Torches, lanterns and fire cast warm light (brightness stays vanilla)
#define EMISSIVE_BLOCKS                  // Glowstone, lava, lanterns etc. glow in their own colour
#define EMISSIVE_STRENGTH 1.0            // [0.5 0.75 1.0 1.5 2.0 3.0]
#define SUNLIGHT_STRENGTH 1.0            // [0.6 0.8 1.0 1.2 1.4]
#define AMBIENT_OCCLUSION 1              // [0 1 2]
#define AO_STRENGTH 1.0                  // [0.5 0.75 1.0 1.25 1.5]
#define PUDDLES                          // Rain gathers in puddles that mirror the world and ripple under the drops
#define SHINY_BLOCKS                     // Metal blocks, polished stone, obsidian and quartz shine and reflect
#define RAIN_WETNESS                     // Surfaces out in the rain turn darker and richer, like wet stone and soil

// ---------------------------------------------------------------- sky & atmosphere
#define SKY_MODEL 1                      // [0 1]
#define STARS                            // Procedural starfield at night
#define AURORA 1                         // [0 1 2] Northern lights on clear nights: off, in snowy places, everywhere
#define CLOUD_MODE 2                     // [0 1 2 3]
#define CLOUD_SHADOWS                    // Clouds cast soft shadows that drift across the land
#define CLOUD_COVERAGE 0.45              // [0.2 0.3 0.4 0.45 0.5 0.6 0.7 0.8]
//#define VOLUMETRIC_LIGHT               // Light shafts (god rays) through gaps in leaves and terrain
#define VL_SAMPLES 8                     // [6 8 12 16 24]
#define VL_STRENGTH 1.0                  // [0.5 0.75 1.0 1.5 2.0]
#define FOG_DENSITY 1.0                  // [0.0 0.5 0.75 1.0 1.5 2.0 3.0]
#define BORDER_FOG                       // Hide the edge of the render distance with soft fog

// ---------------------------------------------------------------- water & reflections
#define WATER_WAVES                      // Animated wave normals on water
#define WAVE_HEIGHT 1.0                  // [0.25 0.5 0.75 1.0 1.5 2.0]
#define WATER_REFLECTIONS 2              // [0 1 2]
#define WATER_REFRACTION                 // Bend the view through the water surface
//#define GLASS_REFLECTIONS              // Glass, stained glass and ice also reflect
#define SSR_STEPS 16                     // [12 16 24 32 48]
#define WATER_CAUSTICS                   // Rippling light patterns on everything under water
#define UNDERWATER_WOBBLE                // Gentle screen wobble while underwater

// ---------------------------------------------------------------- foliage
#define WAVING_PLANTS                    // Grass, flowers and crops sway in the wind
#define WAVING_LEAVES                    // Leaves and vines sway in the wind
#define WIND_STRENGTH 1.0                // [0.5 0.75 1.0 1.5 2.0]

// ---------------------------------------------------------------- post processing
#define LOOK 0                           // [0 1 2 3 4 5] The overall style: Evade, Vanilla+, Realistic, Vibrant, Moody, Stylised
#define NIGHT_BRIGHTNESS 1.0             // [0.6 0.8 1.0 1.25 1.5 2.0] Moonlight and night sky light outdoors
#define TAA                              // Temporal anti-aliasing: smooth edges, removes shimmer
#define SHARPENING 0.35                  // [0.0 0.15 0.25 0.35 0.5 0.75 1.0]
#define BLOOM                            // Soft glow around bright lights and the sun
#define BLOOM_STRENGTH 1.0               // [0.25 0.5 0.75 1.0 1.5 2.0]
#define TONEMAP 0                        // [0 1 2 3]
#define EXPOSURE 1.0                     // [0.6 0.7 0.8 0.9 1.0]
#define AUTO_EXPOSURE                    // Eyes adjust: caves and dark rooms brighten a little over a few seconds
#define SATURATION 1.1                   // [0.6 0.8 0.9 1.0 1.05 1.1 1.2 1.3 1.5]
#define CONTRAST 1.0                     // [0.8 0.9 1.0 1.1 1.2]
#define VIGNETTE                         // Slightly darker screen corners
#define VIGNETTE_STRENGTH 0.3            // [0.1 0.2 0.3 0.4 0.6]

// ---------------------------------------------------------------- dimensions
#define NETHER_HAZE                      // Thick, warm haze in the Nether
#define END_NEBULA                       // Swirling nebula and stars in the End sky

// Iris lists a boolean #define as an option only when an #ifdef names it, so reference each one here.
#ifdef SHADOWS
#endif
#ifdef COLORED_SHADOWS
#endif
#ifdef FOLIAGE_TRANSLUCENCY
#endif
#ifdef WARM_BLOCKLIGHT
#endif
#if COLORED_LIGHT > 0
#endif
#ifdef RAIN_WETNESS
#endif
#ifdef PUDDLES
#endif
#ifdef SHINY_BLOCKS
#endif
#ifdef EMISSIVE_BLOCKS
#endif
#ifdef STARS
#endif
#ifdef VOLUMETRIC_LIGHT
#endif
#ifdef BORDER_FOG
#endif
#ifdef CLOUD_SHADOWS
#endif
#ifdef WATER_WAVES
#endif
#ifdef WATER_REFRACTION
#endif
#ifdef GLASS_REFLECTIONS
#endif
#ifdef WATER_CAUSTICS
#endif
#ifdef UNDERWATER_WOBBLE
#endif
#ifdef WAVING_PLANTS
#endif
#ifdef WAVING_LEAVES
#endif
#ifdef TAA
#endif
#ifdef BLOOM
#endif
#ifdef VIGNETTE
#endif
#ifdef NETHER_HAZE
#endif
#ifdef END_NEBULA
#endif

// ---------------------------------------------------------------- internal (not options)
// What each LOOK changes, on top of the player's own sliders: saturation, contrast, warmth (+ warmer, - cooler),
// bloom, fog and night light. 0 Evade (as tuned), 1 Vanilla+ (true colours, clear nights, light fog), 2 Realistic
// (softer colour, deeper fog and contrast), 3 Vibrant (bright saturated colour and glow), 4 Moody (cool, hazy,
// dark nights), 5 Stylised (rich fantasy colour and strong glow).
#if LOOK == 1
    #define LOOK_SAT 0.97
    #define LOOK_CONTRAST 1.0
    #define LOOK_WARMTH 0.0
    #define LOOK_BLOOM 0.8
    #define LOOK_FOG 0.75
    #define LOOK_NIGHT 1.4
#elif LOOK == 2
    #define LOOK_SAT 0.9
    #define LOOK_CONTRAST 1.08
    #define LOOK_WARMTH 0.03
    #define LOOK_BLOOM 1.0
    #define LOOK_FOG 1.5
    #define LOOK_NIGHT 0.9
#elif LOOK == 3
    #define LOOK_SAT 1.22
    #define LOOK_CONTRAST 1.05
    #define LOOK_WARMTH 0.04
    #define LOOK_BLOOM 1.5
    #define LOOK_FOG 0.9
    #define LOOK_NIGHT 1.15
#elif LOOK == 4
    #define LOOK_SAT 0.88
    #define LOOK_CONTRAST 1.1
    #define LOOK_WARMTH -0.05
    #define LOOK_BLOOM 1.2
    #define LOOK_FOG 1.9
    #define LOOK_NIGHT 0.8
#elif LOOK == 5
    #define LOOK_SAT 1.3
    #define LOOK_CONTRAST 1.02
    #define LOOK_WARMTH 0.02
    #define LOOK_BLOOM 1.9
    #define LOOK_FOG 1.25
    #define LOOK_NIGHT 1.25
#else
    #define LOOK_SAT 1.0
    #define LOOK_CONTRAST 1.0
    #define LOOK_WARMTH 0.0
    #define LOOK_BLOOM 1.0
    #define LOOK_FOG 1.0
    #define LOOK_NIGHT 1.0
#endif
#define FOG_AMOUNT (FOG_DENSITY * LOOK_FOG)
#define NIGHT_LIGHT (NIGHT_BRIGHTNESS * LOOK_NIGHT)
#define DEBUG_VIEW 0                     // [0 1 2 3 4 5]
#define SHADOW_DISTORT 0.85              // how strongly shadow texels are concentrated near the player
#define WATER_ID 1
#define PLANT_ID 2
#define TALL_PLANT_ID 3
#define LEAVES_ID 4
#define GLASS_ID 5
#define EMISSIVE_ID 6                    // (unused since 2.1: light blocks are 60-68, by the colour of their light)
#define EMITTER_FIRST 60
#define EMITTER_LAST 68
#define isEmitterId(id) ((id) >= EMITTER_FIRST && (id) <= EMITTER_LAST)
#define LAVA_ID 7
#define ICE_ID 8
#define METAL_ID 20
#define POLISHED_ID 21
#if defined PUDDLES || defined SHINY_BLOCKS
    #define GLOSS_ON                     // opaque pixels carry a shine amount in colortex4 (g) for composite1.fsh
#endif

#endif
