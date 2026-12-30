/* Evade Shaders - water surface. textures/water.png holds the slopes and height of a tiling wind-wave ocean (made by
 * scripts/build-shader-textures.py). Three copies at different sizes drift across each other, so the swell never lines
 * up or visibly repeats; the small ones fade with distance, where they would only shimmer. */
#ifndef EVADE_WAVES
#define EVADE_WAVES

uniform sampler2D waterTex; // rg: slope along x and z, b: height

vec2 waveSlope(vec2 p) { return textureLod(waterTex, p, 0.0).rg * 2.0 - 0.99608; }

vec3 waterWaveNormal(vec2 xz, float t, float dist) {
    vec2 s = waveSlope(xz / 37.0 + vec2(0.016, 0.009) * t) * 0.115;
    s += waveSlope(xz.yx / 17.0 + vec2(-0.017, 0.024) * t).yx * 0.105 / (1.0 + dist * 0.012);
    s += waveSlope(xz / 6.3 + vec2(0.043, -0.052) * t) * 0.080 * exp(-dist * 0.045);
    return normalize(vec3(-s.x * WAVE_HEIGHT, 1.0, -s.y * WAVE_HEIGHT));
}

/* Light focused by the waves onto whatever is under water: thin bright lines, about 1 on average.
 * p = a point on the sea floor (world xz, moved along the light to the surface above it). */
float waterCaustics(vec2 p, float t) {
    float a = textureLod(waterTex, p / 15.0 + vec2(0.021, 0.013) * t, 0.0).b;
    float b = textureLod(waterTex, p.yx / 11.0 - vec2(0.017, 0.026) * t, 0.0).b;
    float line = saturate(1.0 - abs(a - b) * 5.5);
    line *= line; line *= line;
    return 0.72 + 1.9 * line * line;
}

/* How hot lava glows at a point: dull red crust, orange, and yellow-white seams where two slow patterns meet. */
vec3 lavaHeat(vec2 p, float t) {
    float a = textureLod(waterTex, p / 19.0 + vec2(0.0025, 0.0041) * t, 0.0).b;
    float b = textureLod(waterTex, p.yx / 13.0 - vec2(0.0040, 0.0022) * t, 0.0).b;
    float seam = saturate(1.0 - abs(a - b) * 7.0);
    float body = smoothstep(0.30, 0.70, (a + b) * 0.5);
    float heat = 0.75 * body + 0.65 * seam * seam;
    return mix(vec3(0.42, 0.24, 0.18), vec3(1.35, 1.45, 1.5), saturate(heat));
}

#endif
