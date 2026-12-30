/* Evade Shaders - clouds.
 * CLOUD_MODE 1: one flat layer with a simple shade, drawn with the sky (POTATO/LOW).
 * CLOUD_MODE 2, 3: real 3D clouds: rays march through a layer of air whose density comes from a 64^3 noise volume
 *               (textures/clouds.bin, made by scripts/build-shader-textures.py): flat bases, billowing tops, frayed
 *               edges. Each step is lit through the cloud towards the sun, with a second, softer pass of light for
 *               the many bounces inside. Marched at half resolution by deferred.fsh; 3 takes more steps than 2.
 * Every mode reads the same map of where clouds are, so cloud shadows and reflections match the clouds you see.
 * drawClouds returns rgb = light scattered towards the camera, a = transmittance of the sky behind.
 */
#ifndef EVADE_CLOUDS
#define EVADE_CLOUDS

uniform sampler3D cloudTex; // r: cloud shapes, g: fine puffs

#define CLOUD_ALTITUDE 200.0
#define CLOUD_THICKNESS 105.0
#define CLOUD_SCALE 560.0      // blocks before the shapes repeat (a second, wider lookup hides the repeat)

vec3 cloudWind() { return vec3(frameTimeCounter * 2.4, 0.0, frameTimeCounter * 0.8); }

// How much of the sky is covered, varying slowly from place to place: open sky here, a bank of cloud there.
float cloudCover(vec2 xz) {
    float region = textureLod(cloudTex, vec3(xz / 3900.0, 0.37), 0.0).r - 0.5;
    float base = CLOUD_COVERAGE * 0.84;
  #if AURORA > 0 && CLOUD_MODE >= 2
    base -= 0.13 * (AURORA == 1 ? snowSky : 1.0) * smoothstep(-0.10, -0.30, sunDirWorld().y); // clearer nights to see them
  #endif
    return saturate(base + region * 0.30 * (1.0 - rainStrength) + rainStrength * 0.62);
}

// One cheap lookup of the cloud layer at half height: 0 clear, 1 thick cloud.
float cloudMap(vec2 xz) {
    vec2 q = xz + cloudWind().xz;
    float n = textureLod(cloudTex, vec3(q.x, CLOUD_THICKNESS * 0.30, q.y).xzy / CLOUD_SCALE, 0.0).r;
    return smoothstep(0.0, 0.22, n - (1.0 - cloudCover(q)));
}

/* Cloud shadows: how much of the sun/moon light the clouds let through at a world position (1 = clear sky above).
 * Only ever darkens direct light. */
float cloudShadow(vec3 worldPos) {
    vec3 l = lightDirWorld();
    if (l.y < 0.06) return 1.0;
    float t = (CLOUD_ALTITUDE + CLOUD_THICKNESS * 0.3 - worldPos.y) / l.y;
    if (t < 0.0) return 1.0;
    // Softer at low sun (light crosses more sky), and lighter overall so the land never goes flat.
    return 1.0 - cloudMap(worldPos.xz + l.xz * t) * 0.70 * smoothstep(0.06, 0.3, l.y);
}

#ifdef CLOUD_LIGHTS
// Sunlight and skylight on the clouds (fullscreen_sky.vsh.glsl hands them to the passes that draw clouds).
void cloudLights(out vec3 sunLight, out vec3 skyLight) {
    vec3 sunDir = sunDirWorld();
    vec3 sunT = bodyTransmittance(max(goldenSun(sunDir).y + 0.03, 0.02)) * smoothstep(-0.09, 0.05, sunDir.y);
    vec3 moon = vec3(0.42, 0.62, 1.0) * 0.017 * NIGHT_LIGHT * smoothstep(-0.05, 0.1, -sunDir.y);
    sunLight = (sunT * 4.6 + moon * 2.6) * (1.0 - rainStrength * 0.86);
    vec3 up = skyAtmosphere(vec3(0.0, 1.0, 0.0)), round_ = skyAtmosphere(vec3(0.0, 0.17, 1.0));
    skyLight = mix(up, round_, 0.45) * (0.85 - 0.25 * rainStrength) + vec3(0.0012, 0.0016, 0.0026);
    // Storm clouds are cold and grey whatever the hour.
    sunLight = mix(sunLight, luma(sunLight) * vec3(0.80, 0.97, 1.18), rainStrength * 0.85);
    skyLight = mix(skyLight, luma(skyLight) * vec3(0.80, 0.97, 1.18), rainStrength * 0.85);
}

#endif

#ifdef DRAW_CLOUDS
flat in vec3 cloudSun; // light on the clouds from the sun or moon, and from the sky
flat in vec3 cloudSky;

// The flat layer (modes 1, and clouds mirrored in water in every mode).
vec4 flatClouds(vec3 dir, vec3 eye) {
    float planeY = CLOUD_ALTITUDE + CLOUD_THICKNESS * 0.3 - eye.y;
    if (dir.y * planeY <= 0.0) return vec4(0.0, 0.0, 0.0, 1.0);
    float t = planeY / dir.y;
    if (t > 7000.0) return vec4(0.0, 0.0, 0.0, 1.0);
    vec2 xz = eye.xz + dir.xz * t;
    vec2 q = xz + cloudWind().xz;
    float n = textureLod(cloudTex, vec3(q, CLOUD_THICKNESS * 0.30) / CLOUD_SCALE, 0.0).r;
    float fine = textureLod(cloudTex, vec3(q / 130.0, 0.2), 0.0).g;
    float d = smoothstep(0.0, 0.30, n - (1.0 - cloudCover(q)) - (1.0 - fine) * 0.09);
    if (d <= 0.001) return vec4(0.0, 0.0, 0.0, 1.0);
    vec3 sunDir = sunDirWorld();
    float forward = 1.0 + 1.3 * pow(saturate(dot(dir, sunDir)), 8.0); // silver lining near the sun
    vec3 col = cloudSun * mix(0.34, 0.20, d) * forward + cloudSky * 0.75;
    float a = d * 0.93 * exp(-t * 0.00034);
    return vec4(col * a, 1.0 - a);
}

#if CLOUD_MODE >= 2
float cloudDensity(vec3 p, float cover, float detail) { // detail: how much of the fine puffs to add, 0 to 1
    float h = (p.y - CLOUD_ALTITUDE) / CLOUD_THICKNESS;
    if (h <= 0.0 || h >= 1.0) return 0.0;
    vec3 q = p + cloudWind();
    float n = textureLod(cloudTex, vec3(q.xz, p.y - CLOUD_ALTITUDE) / CLOUD_SCALE, 0.0).r;
    // Clouds need more to exist the higher up they are, so the bases are wide and flat and the tops round.
    float d = n - (1.0 - cover) - h * h * 0.26;
    if (d <= 0.0) return 0.0;
    d *= smoothstep(0.0, 0.10, h);
    if (detail > 0.0) {
        // Fray the edges: wisps low down, tight puffs on top.
        float f = textureLod(cloudTex, vec3(q.xz, p.y - CLOUD_ALTITUDE + frameTimeCounter * 0.5) / 128.0, 0.0).g;
        f = mix(0.49, f, detail);
        d -= (1.0 - f) * 0.24 * smoothstep(0.34, 0.0, d);
    }
    return saturate(d * 5.0);
}

vec4 drawClouds(vec3 dir, vec3 eye, float jitter) {
  #if CLOUD_MODE == 3
    const int STEPS = 20, LIGHT_STEPS = 4;
  #else
    const int STEPS = 13, LIGHT_STEPS = 3;
  #endif
    float y0 = CLOUD_ALTITUDE - eye.y, y1 = CLOUD_ALTITUDE + CLOUD_THICKNESS - eye.y;
    if (abs(dir.y) < 1e-3) return vec4(0.0, 0.0, 0.0, 1.0);
    float ta = y0 / dir.y, tb = y1 / dir.y;
    float t0 = max(min(ta, tb), 0.0), t1 = max(ta, tb);
    if (t1 <= 0.0 || t0 > 6500.0) return vec4(0.0, 0.0, 0.0, 1.0);
    t1 = min(t1, t0 + 700.0);
    float stepLen = (t1 - t0) / float(STEPS);
    vec3 sunDir = sunDirWorld();
    vec3 toLight = sunDir.y > -0.05 ? sunDir : -sunDir;
    float cover = cloudCover((eye + dir * (t0 + t1) * 0.5).xz + cloudWind().xz);
    float c = dot(dir, toLight);
    float phase = 0.55 * phaseMie(c, 0.72) + 0.45 * phaseMie(c, -0.25);   // bright rim towards the sun, some light back
    float soft = 0.0796 * 1.15;
    vec3 scatter = vec3(0.0);
    float trans = 1.0, dist = 0.0, weight = 0.0;
    float t = t0 + jitter * stepLen, lit = -1.0;
    for (int i = 0; i < STEPS; i++, t += stepLen) {
        vec3 p = eye + dir * t;
        float fine = 0.02 + 0.98 * smoothstep(1700.0, 700.0, t); // far off the puffs are smaller than a pixel: use their average
        float d = cloudDensity(p, cover, fine);
        if (d <= 0.0) continue;
        float stepT = exp(-d * 0.075 * stepLen);
        float w = trans * (1.0 - stepT);
        if (lit < 0.0 || w > 0.05) { // a step that adds next to nothing takes the light of the one before
            float od = 0.0, reach = 7.0, at = 0.0;
            for (int j = 0; j < LIGHT_STEPS; j++) {                           // towards the sun, in longer and longer steps
                od += cloudDensity(p + toLight * (at + reach * 0.5), cover, j == 0 ? fine : 0.0) * reach;
                at += reach; reach *= 1.9;
            }
            // Straight light, plus light that bounced around inside: it reaches deeper and comes from everywhere.
            lit = exp(-od * 0.085) * (phase + soft * 0.5) + exp(-od * 0.022) * soft * 1.15;
        }
        float h = saturate((p.y - CLOUD_ALTITUDE) / CLOUD_THICKNESS);
        vec3 s = cloudSun * lit * 4.2 * mix(0.62, 1.0, smoothstep(0.0, 0.35, h)) + cloudSky * mix(0.34, 0.95, h);
        scatter += w * s;
        dist += w * t; weight += w;
        trans *= stepT;
        if (trans < 0.04) { trans = 0.0; break; }
    }
    // Far clouds melt into the air between them and the eye.
    float air = exp(-(weight > 0.0 ? dist / weight : t0) * 0.00030);
    return vec4(scatter * air, mix(1.0, trans, air));
}
#endif
#endif

#endif
