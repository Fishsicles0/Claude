#version 330 compatibility
/* Evade Shaders - deferred1: draws the sky (atmosphere, sun, stars, clouds) on every pixel no opaque geometry
 * covered. The moon (gbuffers_skytextured) is already in colortex0 and is added on top.
 *
 * Buffer setup, read by Iris. Every line must start with "const" (Iris skips lines starting with " * const"; until 3.0
 * they did, so the formats never applied and the whole pack drew into 8-bit buffers: banded nights, white sunsets).
const int colortex1Format = RGBA16;    // translucent surface data: packed normal, packed eye distance, kind
const int colortex2Format = RGBA8;     // water tint + sky light level
const int colortex3Format = RGBA16F;   // clouds, then volumetric light (half size), then bloom (quarter size)
const int colortex4Format = RGBA8;     // opaque pixels: r share of light ambient occlusion may darken, g shine, b sky light + metal
const int colortex5Format = RGBA16F;   // TAA history, and the finished image when TAA is on
const int colortex6Format = RGBA16F;   // the sky table (prepare.fsh)
const bool colortex5Clear = false;
const bool colortex6Clear = false;
const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const vec4 colortex4ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
const float eyeBrightnessHalflife = 4.0;
const float wetnessHalflife = 60.0;   // the ground gets wet, and puddles fill, over about 20 seconds of rain (tenths of a second)
const float drynessHalflife = 250.0;  // and dries over a minute or two
 */
// The HDR scene colour (written as code, not in the comment above, so the shader compiler accepts it too): the packed
// HDR format, half the memory traffic of RGBA16F. Its steps are coarse, so whatever writes smooth colours here goes
// through ditherPacked(), and with TAA the finished image is read from the full-precision history instead.
const int R11F_G11F_B10F = 0;
const int colortex0Format = R11F_G11F_B10F;
// Coloured Light: blocks this close to the camera always go through the shadow pass (shadow.culling=reversed).
const float voxelDistance = 64.0;

#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/sky.glsl"
#define DRAW_CLOUDS
#include "/lib/clouds.glsl"
#include "/lib/end.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex3;
uniform sampler2D colortex4;
uniform sampler2D depthtex0;

in vec2 uv;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;

#if AMBIENT_OCCLUSION > 0
/* Screen-space ambient occlusion: how much of the hemisphere above each opaque pixel is blocked by nearby geometry,
 * within about a block. Samples a few points in a cosine-weighted hemisphere around the normal (rebuilt from the
 * depth buffer), each tested against the depth buffer; the pattern turns every pixel and frame (TAA averages it).
 * Only the ambient share of the light is darkened (gbuffers write it to colortex4), so sunlit faces keep their
 * brightness and torch flames never go dark. It only ever darkens, so it shows nothing vanilla hides. */
// View-space z of a depth-buffer value: one divide (the projection's z row), cheaper than a full unprojection.
float viewZ(float depth) { return -gbufferProjection[3][2] / ((depth * 2.0 - 1.0) + gbufferProjection[2][2]); }

float ambientOcclusion(vec3 viewPos, float noise) {
  #if AMBIENT_OCCLUSION == 1
    const int N = 6;
  #else
    const int N = 8;
  #endif
    vec3 n = normalFromDepth(depthtex0, uv, viewPos);
    // Tangent frame around the normal.
    vec3 up = abs(n.z) < 0.999 ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0);
    vec3 tx = normalize(cross(up, n));
    vec3 ty = cross(n, tx);
    float dist = -viewPos.z;
    float radius = 0.85;                   // blocks
    float rot = noise * TAU;
    float occluded = 0.0;
    for (int i = 0; i < N; i++) {
        float fi = (float(i) + fract(noise * 7.31 + 0.5)) / float(N);
        float a = float(i) * 2.39996323 + rot;
        float r = sqrt(fi);
        // cosine-weighted hemisphere point, pushed out from the surface a little, length grows with i
        vec3 h = tx * (cos(a) * r) + ty * (sin(a) * r) + n * sqrt(max(1.0 - fi, 0.0));
        vec3 sp = viewPos + n * 0.03 + h * radius * mix(0.25, 1.0, fi);
        vec3 ss = viewToScreen(sp);
        if (any(lessThan(ss.xy, vec2(0.0))) || any(greaterThan(ss.xy, vec2(1.0)))) continue;
        float sceneDepth = texture(depthtex0, ss.xy).r;
        if (sceneDepth < 0.56) continue; // the hand never occludes the world
        float sceneZ = viewZ(sceneDepth);
        float diff = sceneZ - sp.z;          // > 0: the scene is in front of the sample point
        if (diff > 0.02) occluded += smoothstep(0.0, 1.0, radius * 1.5 / diff) ;
    }
    float ao = 1.0 - occluded / float(N);
    // Fade out with distance: far pixels are too small to sample reliably (and distant AO is invisible anyway).
    return mix(ao, 1.0, smoothstep(16.0, 80.0, dist));
}
#endif

void main() {
    vec4 scene = texture(colortex0, uv);
    float depth = texture(depthtex0, uv).r;
    if (depth < 1.0) {
#if AMBIENT_OCCLUSION > 0
        float share = texture(colortex4, uv).r;
        if (depth >= 0.56 && share > 0.01) {
            vec3 viewPos = screenToView(uv, depth);
            if (viewPos.z > -80.0) { // it has faded out beyond that
                float ao = ambientOcclusion(viewPos, ignAnimated(gl_FragCoord.xy, frameCounter));
                ao = pow(saturate(ao), 1.0 + 0.6 * AO_STRENGTH);
                scene.rgb *= 1.0 - (1.0 - ao) * share;
            }
        }
#endif
        outColor = scene;
        return;
    }

    vec3 dir = normalize(mat3(gbufferModelViewInverse) * screenToView(uv, 1.0));
    vec3 sky;
    if (isOverworld()) {
        sky = skyAtmosphere(dir) + sunDisk(dir) + scene.rgb; // scene.rgb = moon
        // The moon's glow in the haze around it, weaker as the moon wanes. Clouds in front of it hide it.
        float offMoon = 1.0 + dot(dir, sunDirWorld());
        sky += vec3(0.50, 0.68, 1.0) * (0.040 * exp(-offMoon * 130.0) + 0.011 * exp(-offMoon * 16.0)) * NIGHT_LIGHT
             * (0.15 + 0.85 * abs(4.0 - float(moonPhase)) / 4.0) * smoothstep(-0.04, -0.25, sunDirWorld().y) * (1.0 - rainStrength);
        vec3 stars = vec3(0.0);
#ifdef STARS
        stars = starField(dir); // points far brighter than the night: any real cloud hides them, not just a solid one
#endif
#if CLOUD_MODE == 1
        vec4 clouds = flatClouds(dir, cameraPosition);
        sky = sky * clouds.a + clouds.rgb;
        stars *= smoothstep(0.25, 1.0, clouds.a) * clouds.a;
#elif CLOUD_MODE >= 2
        // The half-size clouds (lower-left quarter of colortex3), smoothed over 3x3 with four blended reads.
        vec2 px = 1.0 / vec2(viewWidth, viewHeight);
        vec2 c = clamp(uv * 0.5, px * 1.5, 0.5 - px * 1.5);
        vec4 clouds = texture(colortex3, c + px * vec2(0.5, 0.5)) + texture(colortex3, c + px * vec2(-0.5, 0.5))
                    + texture(colortex3, c + px * vec2(0.5, -0.5)) + texture(colortex3, c - px * 0.5);
        clouds *= 0.25;
        sky = sky * clouds.a + clouds.rgb;
        stars *= smoothstep(0.25, 1.0, clouds.a) * clouds.a;
#endif
        sky += stars;
    } else if (hasCeiling) {
        sky = netherSky(dir);
    } else {
        sky = endSky(dir);
    }
    outColor = vec4(ditherPacked(sky, frameNoise(gl_FragCoord.xy, frameCounter)), 1.0);
}
