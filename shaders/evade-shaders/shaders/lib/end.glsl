/* Evade Shaders - the End's sky: glowing gas in violet and teal with dark lanes through it, and stars of every size.
 * Built from the noise volume along the view direction itself, so it has no seams or poles.
 * Requires sky.glsl and clouds.glsl (the noise volume). */
#ifndef EVADE_END
#define EVADE_END

vec3 endSky(vec3 dir) {
    vec3 base = mix(vec3(0.010, 0.006, 0.018), vec3(0.030, 0.016, 0.048), smoothstep(-0.4, 0.6, dir.y));
#ifdef END_NEBULA
    float t = frameTimeCounter * 0.0004;
    vec3 q = dir + vec3(0.0, 0.0, t);
    float warp = textureLod(cloudTex, q * 0.17 + 0.23, 0.0).r;
    float gas = textureLod(cloudTex, q * 0.31 + warp * 0.22 + vec3(0.0, 0.7, 0.2), 0.0).r;
    float fine = textureLod(cloudTex, q * 0.83 + gas * 0.18, 0.0).r;
    float puffs = textureLod(cloudTex, q * 2.10 + fine * 0.10, 0.0).g;
    float cloudy = gas * 0.55 + fine * 0.30 + puffs * 0.15;
    float body = smoothstep(0.36, 0.86, cloudy);
    float dust = smoothstep(0.45, 0.75, textureLod(cloudTex, q * 0.55 + vec3(0.6, 0.1, warp * 0.2), 0.0).r * 0.7 + puffs * 0.3);
    float hot = pow(smoothstep(0.56, 0.95, cloudy), 2.0);          // the thickest gas glows brightest
    float teal = smoothstep(0.42, 0.66, warp);
    base += mix(vec3(0.062, 0.018, 0.115), vec3(0.012, 0.050, 0.075), teal) * body * (1.0 - 0.70 * dust);
    base += mix(vec3(0.200, 0.070, 0.190), vec3(0.050, 0.170, 0.190), teal) * hot * (1.0 - 0.80 * dust);
    float pixel = 2.0 * gbufferProjectionInverse[1][1] / viewHeight;
    vec3 stars = starLayer(dir, 80.0, 0.05, pixel) + starLayer(dir, 210.0, 0.03 + 0.05 * body, pixel * 0.85) * 0.5;
    base += stars * vec3(0.95, 0.85, 1.1) * 0.55 * (1.0 - 0.5 * dust);
#endif
    return base;
}

#endif
