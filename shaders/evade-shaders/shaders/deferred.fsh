#version 330 compatibility
/* Evade Shaders - deferred: draws the sky (atmosphere, sun, stars, clouds) on every pixel no opaque geometry
 * covered. The moon (gbuffers_skytextured) is already in colortex0 and is added on top.
 *
 * Buffer setup (read by Iris):
 * const int colortex0Format = RGBA16F;   // HDR scene colour
 * const int colortex1Format = RGBA16;    // translucent surface data: packed normal, packed eye distance, kind
 * const int colortex2Format = RGBA8;     // water tint + sky light level
 * const int colortex3Format = RGBA16F;   // volumetric light (half resolution)
 * const int colortex4Format = R8;        // ambient share of each opaque pixel's light (for ambient occlusion)
 * const vec4 colortex4ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
 * const int colortex5Format = RGBA16F;   // TAA history
 * const bool colortex5Clear = false;
 * const vec4 colortex0ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
 * const vec4 colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
 * const float eyeBrightnessHalflife = 4.0;
 */
// Coloured Light: blocks this close to the camera always go through the shadow pass (shadow.culling=reversed).
const float voxelDistance = 64.0;

#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/sky.glsl"
#include "/lib/clouds.glsl"

uniform sampler2D colortex0;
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

vec3 viewNormalFromDepth(vec2 p, vec3 c) {
    vec2 t = 1.0 / vec2(viewWidth, viewHeight);
    vec3 r = screenToView(p + vec2(t.x, 0.0), texture(depthtex0, p + vec2(t.x, 0.0)).r) - c;
    vec3 l = c - screenToView(p - vec2(t.x, 0.0), texture(depthtex0, p - vec2(t.x, 0.0)).r);
    vec3 u = screenToView(p + vec2(0.0, t.y), texture(depthtex0, p + vec2(0.0, t.y)).r) - c;
    vec3 d = c - screenToView(p - vec2(0.0, t.y), texture(depthtex0, p - vec2(0.0, t.y)).r);
    // The smaller step on each axis stays on the same surface at edges.
    vec3 dx = abs(r.z) < abs(l.z) ? r : l;
    vec3 dy = abs(u.z) < abs(d.z) ? u : d;
    return normalize(cross(dx, dy));
}

float ambientOcclusion(vec3 viewPos, float noise) {
  #if AMBIENT_OCCLUSION == 1
    const int N = 6;
  #else
    const int N = 10;
  #endif
    vec3 n = viewNormalFromDepth(uv, viewPos);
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
    return mix(ao, 1.0, smoothstep(48.0, 96.0, dist));
}
#endif

void main() {
    vec4 scene = texture(colortex0, uv);
    float depth = texture(depthtex0, uv).r;
    if (depth < 1.0) {
#if AMBIENT_OCCLUSION > 0
        float share = texture(colortex4, uv).r;
        if (depth >= 0.56 && share > 0.01) {
            float ao = ambientOcclusion(screenToView(uv, depth), ignAnimated(gl_FragCoord.xy, frameCounter));
            ao = pow(saturate(ao), 1.0 + 0.6 * AO_STRENGTH);
            scene.rgb *= 1.0 - (1.0 - ao) * share;
        }
#endif
        outColor = scene;
        return;
    }

    vec3 dir = normalize(mat3(gbufferModelViewInverse) * screenToView(uv, 1.0));
    vec3 sky;
    if (isOverworld()) {
        sky = skyAtmosphere(dir) + sunDisk(dir) + scene.rgb; // scene.rgb = moon
#ifdef STARS
        sky += starField(dir);
#endif
#if CLOUD_MODE >= 1
        vec4 clouds = drawClouds(dir, cameraPosition);
        sky = sky * clouds.a + clouds.rgb;
#endif
    } else if (hasCeiling) {
        sky = netherSky(dir);
    } else {
        sky = endSky(dir);
    }
    outColor = vec4(sky, 1.0);
}
