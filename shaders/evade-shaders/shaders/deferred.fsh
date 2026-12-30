#version 330 compatibility
/* Evade Shaders - deferred: marches the 3D clouds at half resolution (scale.deferred) into colortex3, which
 * composite reuses later for light shafts. deferred1.fsh lays them over the sky. Off for flat or no clouds. */
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/sky.glsl"
#define DRAW_CLOUDS
#include "/lib/clouds.glsl"
#if AURORA > 0
#include "/lib/aurora.glsl"
#endif

uniform sampler2D depthtex0;

in vec2 uv;

/* RENDERTARGETS: 3 */
layout(location = 0) out vec4 outClouds;

void main() {
    outClouds = vec4(0.0, 0.0, 0.0, 1.0);
#if CLOUD_MODE >= 2
    if (!isOverworld()) return;
    // Skip pixels with no sky around them (two half-size pixels out, for the smoothing in deferred1).
    vec2 o = 3.0 / vec2(viewWidth, viewHeight);
    float open = max(max(texture(depthtex0, uv + o).r, texture(depthtex0, uv - o).r),
                     max(texture(depthtex0, uv + vec2(o.x, -o.y)).r, texture(depthtex0, uv + vec2(-o.x, o.y)).r));
    if (max(open, texture(depthtex0, uv).r) < 1.0) return;
    vec3 dir = normalize(mat3(gbufferModelViewInverse) * screenToView(uv, 1.0));
  #ifdef TAA
    // Every pixel walks through all offsets over time (golden ratio), so TAA leaves no comb pattern in far clouds.
    float jitter = fract(ign(gl_FragCoord.xy) + 0.61803399 * float(frameCounter & 63));
  #else
    float jitter = ign(gl_FragCoord.xy);
  #endif
    outClouds = drawClouds(dir, cameraPosition, jitter);
  #if AURORA > 0
    if (outClouds.a > 0.02) outClouds.rgb += aurora(dir, jitter) * outClouds.a; // far above the clouds
  #endif
#endif
}
