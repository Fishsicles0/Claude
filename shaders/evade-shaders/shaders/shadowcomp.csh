#version 430 compatibility
/* Evade Shaders - shadowcomp: spreads coloured light one block per frame through the grid the shadow pass filled.
 * See lib/coloredlight.glsl. Reads last frame's light (moved with the camera) and writes this frame's. */
#define COMPUTE_PASS
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/coloredlight.glsl"

layout(local_size_x = 8, local_size_y = 8, local_size_z = 8) in;
const ivec3 workGroups = ivec3(16, 8, 16);

#ifdef COLORED_LIGHT_ON
layout(r8ui) uniform readonly uimage3D voxelImg;
layout(rgba16f) uniform image3D lightImgA;
layout(rgba16f) uniform image3D lightImgB;

vec4 previous(ivec3 q) {
    if (!inVolume(q)) return vec4(0.0);
    return (frameCounter & 1) == 0 ? imageLoad(lightImgA, q) : imageLoad(lightImgB, q);
}
#endif

void main() {
#ifdef COLORED_LIGHT_ON
    ivec3 p = ivec3(gl_GlobalInvocationID);
    // Last frame's grid sat where the camera was then: the same block is `shift` further along in it.
    ivec3 shift = ivec3(floor(cameraPosition)) - ivec3(floor(previousCameraPosition));
    uint v = imageLoad(voxelImg, p).r;
    vec4 light = vec4(0.0);
    if (v != VOX_SOLID) {
        // Each neighbour's light, one level (1/15) weaker here; colours mixed by how strong each one is.
        ivec3 q = p + shift;
        vec4 n[6] = vec4[6](previous(q + ivec3(1, 0, 0)), previous(q - ivec3(1, 0, 0)), previous(q + ivec3(0, 1, 0)),
                            previous(q - ivec3(0, 1, 0)), previous(q + ivec3(0, 0, 1)), previous(q - ivec3(0, 0, 1)));
        float strongest = 0.0, weight = 0.0;
        vec3 colour = vec3(0.0);
        for (int i = 0; i < 6; i++) {
            float w = n[i].a * n[i].a;
            strongest = max(strongest, n[i].a);
            colour += n[i].rgb * w;
            weight += w;
        }
        light = vec4(weight > 1e-5 ? colour / weight : vec3(0.0), max(strongest - 1.0 / 15.0, 0.0));
        if (v >= 2u) {
            vec4 e = emitterLight(v);
            float we = e.a * e.a, wl = light.a * light.a;
            light = vec4((e.rgb * we + light.rgb * wl) / max(we + wl, 1e-5), max(e.a, light.a));
        }
    }
    if ((frameCounter & 1) == 0) imageStore(lightImgB, p, light);
    else imageStore(lightImgA, p, light);
#endif
}
