/* Evade Shaders - full-screen pass vertex shader for the passes that draw clouds: the light on the clouds is the same
 * for every pixel, so it is worked out here, once a corner. */
#define CLOUD_LIGHTS
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/sky.glsl"
#include "/lib/clouds.glsl"

out vec2 uv;
flat out vec3 cloudSun;
flat out vec3 cloudSky;

void main() {
    gl_Position = ftransform();
    uv = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    cloudSun = vec3(0.0);
    cloudSky = vec3(0.0);
#if CLOUD_MODE > 0
    if (isOverworld()) cloudLights(cloudSun, cloudSky);
#endif
}
