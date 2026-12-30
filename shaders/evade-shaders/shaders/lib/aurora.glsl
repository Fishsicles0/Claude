/* Evade Shaders - the northern lights: curtains of light high above the clouds, on clear nights in snowy places
 * (AURORA 1) or everywhere (AURORA 2). A curtain is a winding line on the ground plan (where two drifting noise maps
 * cross) stretched upwards: bright green at its lower edge, fading through teal to violet. The ray steps up through it.
 * Requires sky.glsl and clouds.glsl (the noise volume). */
#ifndef EVADE_AURORA
#define EVADE_AURORA

uniform float snowSky; // 0..1, fades in where it snows (shaders.properties)

vec3 aurora(vec3 dir, float jitter) {
    float seen = smoothstep(-0.10, -0.30, sunDirWorld().y) * (1.0 - rainStrength) * smoothstep(0.03, 0.22, dir.y);
  #if AURORA == 1
    seen *= snowSky;
  #endif
    if (seen < 0.004) return vec3(0.0);
    const int STEPS = 14;
    vec3 sum = vec3(0.0);
    float t = frameTimeCounter;
    for (int i = 0; i < STEPS; i++) {
        float k = (float(i) + jitter) / float(STEPS);             // 0 at the lower edge, 1 at the top
        vec2 p = dir.xz * (1.0 + 0.75 * k * k + 0.18 * k) / (dir.y + 0.10) + cameraPosition.xz * 0.00004;
        float bend = textureLod(cloudTex, vec3(p * 0.075 + 0.31, 0.62 + t * 0.0011), 0.0).r;
        float line = textureLod(cloudTex, vec3(p * 0.055 + bend * 0.16 + vec2(t * 0.0009, 0.0), 0.18 + t * 0.0016), 0.0).r;
        float curtain = exp(-pow((line - 0.50) * 15.0, 2.0));     // thin where the map crosses one level
        float rays = textureLod(cloudTex, vec3(p * 0.62 + bend * 0.5, t * 0.006), 0.0).g; // vertical streaks
        curtain *= 0.35 + 1.1 * rays * rays;
        curtain *= smoothstep(0.36, 0.55, bend);                  // some of the sky stays empty
        vec3 hue = mix(vec3(0.10, 1.00, 0.42), vec3(0.08, 0.55, 0.75), smoothstep(0.05, 0.45, k));
        hue = mix(hue, vec3(0.55, 0.16, 0.85), smoothstep(0.35, 0.9, k));
        sum += hue * curtain * smoothstep(0.0, 0.06, k) * exp(-k * 2.2);
    }
    return sum * (1.35 / float(STEPS)) * seen * NIGHT_LIGHT;
}
#endif
