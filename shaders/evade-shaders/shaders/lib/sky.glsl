/* Evade Shaders - sky model.
 *
 * SKY_MODEL 1: a real atmosphere, solved once per frame into a small table by prepare.fsh (see atmosphere.glsl) and
 *   looked up here, so the sky, the fog and water reflections always match.
 * SKY_MODEL 0: a gradient between the game's own sky and fog colours, for resource packs with their own sky colours.
 *
 * All values are linear HDR; final.fsh tonemaps them.
 * Requires uniforms.glsl and common.glsl.
 */
#ifndef EVADE_SKY
#define EVADE_SKY

const vec3  BETA_R = vec3(5.8e-6, 13.5e-6, 33.1e-6); // Rayleigh scattering coefficients at sea level (1/m)
const float BETA_M = 1.2e-5;                          // Mie scattering coefficient (1/m)
const float H_R = 8000.0, H_M = 1200.0;               // scale heights (m)

// Relative optical air mass for a ray with zenith cosine mu (Kasten & Young 1989). 1 at zenith, ~38 at horizon.
float airMass(float mu) {
    mu = clamp(mu, 0.0, 1.0); // below the horizon: treat as grazing (the caller fades the body out)
    float zenithDeg = degrees(acos(mu));
    return 1.0 / (mu + 0.50572 * pow(96.07995 - zenithDeg, -1.6364));
}

// Optical depth (Rayleigh + Mie extinction) along a path of the given air mass.
vec3 opticalDepth(float m) { return (BETA_R * H_R + BETA_M * 1.11 * H_M) * m; }

// Transmittance of sunlight from a body at zenith cosine mu down to the ground.
vec3 bodyTransmittance(float mu) { return exp(-opticalDepth(airMass(mu))); }

// Cornette-Shanks phase function, g ~ 0.76 for hazy air.
float phaseMie(float c, float g) {
    float g2 = g * g;
    return 0.1193662 * (1.0 - g2) * (1.0 + c * c) / ((2.0 + g2) * pow(max(1.0 + g2 - 2.0 * g * c, 1e-4), 1.5));
}

// The sun's direction as the air sees it: a little lower than it stands while it is low, so the golden hour starts
// earlier and lasts longer (Minecraft's sun crosses it in under a minute).
vec3 goldenSun(vec3 sun) {
    sun.y -= 0.075 * smoothstep(0.42, 0.14, sun.y) * smoothstep(-0.02, 0.10, sun.y);
    return normalize(sun);
}

// Darker, greyer sky in rain and thunder (applied to the sky and to sky-coloured fog).
vec3 weatherTint(vec3 c) {
    float storm = rainStrength * 0.92 + thunderStrength * 0.08;
    vec3 grey = vec3(luma(c)) * vec3(0.82, 0.97, 1.16);
    return mix(c, grey * 0.27, storm);
}

#if SKY_MODEL == 1
uniform sampler2D colortex6; // the sky table filled by prepare.fsh
const vec2 SKY_TABLE = vec2(192.0, 96.0);

vec3 skyTable(float cosRound, float up) {
    vec2 g = vec2(acos(clamp(cosRound, -1.0, 1.0)) / PI, sqrt(max(up, 0.0) / (0.5 * PI)));
    return textureLod(colortex6, (g * (SKY_TABLE - 1.0) + 0.5) / SKY_TABLE, 0.0).rgb;
}
#endif

// Sky radiance in a world-space direction, without the sun disk. Overworld only.
vec3 skyAtmosphere(vec3 dir) {
    vec3 sunDir = sunDirWorld();
#if SKY_MODEL == 1
    float round = dot(normalize(dir.xz + vec2(1e-5)), normalize(sunDir.xz + vec2(1e-5)));
    // Below the horizon: a dim, hazy ground colour, where the sun's glow spreads out instead of running down in a stripe.
    round *= 1.0 - 0.55 * smoothstep(0.02, -0.22, dir.y);
    vec3 sky = skyTable(round, asin(clamp(dir.y, 0.0, 1.0)));
    return sky * mix(vec3(1.0), vec3(0.42, 0.43, 0.46), smoothstep(0.0, -0.30, dir.y));
#else
    vec3 top = toLinear(skyColor);
    vec3 horizon = toLinear(fogColor);
    vec3 sky = mix(horizon, top, smoothstep(-0.05, 0.45, dir.y)) * 1.2;
    float c = dot(dir, sunDir);
    sky += toLinear(fogColor) * pow(saturate(c), 6.0) * 0.6 * smoothstep(-0.1, 0.1, sunDir.y);
    return weatherTint(sky);
#endif
}

// The colour distant land fades to: the sky a little above the horizon in that direction, without the bright spot
// around the sun (haze in front of a hill glows less than the open sky behind it).
vec3 skyHaze(vec3 dir) {
#if SKY_MODEL == 1
    vec3 sunDir = sunDirWorld();
    float c = dot(normalize(dir.xz + vec2(1e-5)), normalize(sunDir.xz + vec2(1e-5)));
    return skyTable(c * 0.88, max(asin(clamp(dir.y, 0.0, 1.0)), 0.10));
#else
    return skyAtmosphere(normalize(vec3(dir.x, max(dir.y, 0.08), dir.z)));
#endif
}

// The sun disk with a soft limb (added on top of the sky in deferred.fsh).
vec3 sunDisk(vec3 dir) {
    vec3 sunDir = sunDirWorld();
    float c = dot(dir, sunDir);
    float disk = smoothstep(0.99955, 0.99975, c);
    vec3 col = bodyTransmittance(sunDir.y) * 220.0 * disk;
    return col * (1.0 - rainStrength) * smoothstep(-0.02, 0.0, dir.y);
}

// Colour and strength of the direct light that casts shadows (the sun by day, the moon by night).
// Its brightness is later scaled by the game's own sky-light value, so this only sets hue and sun/moon balance.
vec3 directLightColor() {
    vec3 sunDir = sunDirWorld();
    vec3 sunCol = bodyTransmittance(max(goldenSun(sunDir).y, 0.0)) / bodyTransmittance(1.0).g;
    sunCol *= smoothstep(-0.03, 0.10, sunDir.y);
    vec3 moonCol = vec3(0.52, 0.68, 1.0) * 0.95 * NIGHT_LIGHT * smoothstep(-0.03, 0.10, -sunDir.y);
    return (sunCol + moonCol) * (1.0 - rainStrength * 0.85) * SUNLIGHT_STRENGTH;
}

// Colour of the light from the whole sky dome (normalised; scaled by the game's sky light later).
vec3 ambientLightColor() {
    float day = dayFactor();
    vec3 dayAmb = vec3(0.60, 0.78, 1.0);
    vec3 duskAmb = vec3(0.85, 0.68, 0.62);
    vec3 nightAmb = vec3(0.62, 0.78, 1.15) * NIGHT_LIGHT;
    float dusk = 1.0 - abs(sunDirWorld().y * 2.5);
    vec3 amb = mix(nightAmb, mix(dayAmb, duskAmb, saturate(dusk) * 0.6), day);
    return mix(amb, vec3(0.7, 0.74, 0.8), rainStrength * 0.8);
}

// ---------------------------------------------------------------- stars
float skyNoise(vec3 p) { // smooth value noise on the sphere, for the Milky Way
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec2 a = i.xy + i.z * vec2(37.0, 17.0), b = a + vec2(37.0, 17.0);
    float lo = mix(mix(hash12(a), hash12(a + vec2(1, 0)), f.x), mix(hash12(a + vec2(0, 1)), hash12(a + 1.0), f.x), f.y);
    float hi = mix(mix(hash12(b), hash12(b + vec2(1, 0)), f.x), mix(hash12(b + vec2(0, 1)), hash12(b + 1.0), f.x), f.y);
    return mix(lo, hi, f.z);
}

// One layer of stars: cells on a cube around the sky, some hold one star. Most are faint and a few are bright, as in
// the real sky, and each is a round point about a pixel wide whatever the resolution. pixel = one pixel's angle.
vec3 starLayer(vec3 p, float cells, float chance, float pixel) {
    vec3 a = abs(p);
    vec2 face = a.x > a.y && a.x > a.z ? p.yz / a.x : (a.y > a.z ? p.xz / a.y : p.xy / a.z);
    float faceId = a.x > a.y && a.x > a.z ? sign(p.x) : (a.y > a.z ? 2.0 * sign(p.y) : 3.0 * sign(p.z));
    vec2 grid = face * cells;
    vec2 cell = floor(grid);
    float h = hash12(cell + faceId * 517.0);
    if (h > chance) return vec3(0.0);
    vec2 centre = vec2(hash12(cell + 11.3), hash12(cell + 29.7)) * 0.6 + 0.2;
    float size = h / chance;                                   // 0..1, few large ones after the power below
    float power = 0.10 + 2.2 * pow(size, 8.0);
    float d = length(fract(grid) - centre) / cells;            // radians, near enough
    float r = pixel * (0.55 + 0.40 * pow(size, 6.0));
    float twinkle = 0.82 + 0.18 * sin(frameTimeCounter * (1.5 + h * 60.0) + h * 900.0);
    vec3 tint = mix(vec3(1.0, 0.82, 0.62), vec3(0.68, 0.82, 1.0), hash12(cell + 3.1));
    return tint * exp(-d * d / (r * r)) * power * twinkle;
}

vec3 starField(vec3 dir) {
    vec3 sunDir = sunDirWorld();
    float night = smoothstep(-0.02, -0.24, sunDir.y) * (1.0 - rainStrength);
    if (night <= 0.0 || dir.y < -0.02) return vec3(0.0);
    // A frame tied to the sun's path, so the stars turn across the sky with time.
    vec3 axis = normalize(vec3(0.0, sin(radians(-sunPathRotation)), -cos(radians(-sunPathRotation))));
    vec3 b = normalize(cross(axis, sunDir));
    vec3 p = vec3(dot(dir, axis), dot(dir, b), dot(dir, sunDir));
    float pixel = 2.0 * gbufferProjectionInverse[1][1] / viewHeight;
    // The Milky Way: a glowing band with dark dust lanes, and more faint stars inside it.
    float across = dot(p, normalize(vec3(0.62, 0.70, -0.35)));
    float cloudy = skyNoise(p * 5.0) * 0.55 + skyNoise(p * 11.0) * 0.30 + skyNoise(p * 25.0) * 0.15;
    float band = exp(-across * across * 16.0);
    float dust = smoothstep(0.42, 0.62, skyNoise(p * 7.0 + 9.0) * 0.6 + skyNoise(p * 17.0) * 0.4) * exp(-across * across * 90.0);
    float glow = band * smoothstep(0.25, 0.85, cloudy) * (1.0 - 0.75 * dust);
    vec3 col = mix(vec3(0.30, 0.42, 0.85), vec3(0.85, 0.66, 0.62), saturate(cloudy * band * 1.4 - 0.2)) * glow * 0.045;
    col += starLayer(p, 90.0, 0.055, pixel);
    col += starLayer(p, 230.0, 0.012 + 0.07 * glow, pixel * 0.85) * 0.45;
    return col * night * NIGHT_LIGHT * smoothstep(-0.02, 0.28, dir.y);
}

// ---------------------------------------------------------------- other dimensions
vec3 netherSky(vec3 dir) {
    return toLinear(fogColor) * 0.9;
}

vec3 endSky(vec3 dir) {
    vec3 base = mix(vec3(0.010, 0.006, 0.018), vec3(0.035, 0.018, 0.055), smoothstep(-0.4, 0.6, dir.y));
#ifdef END_NEBULA
    // Two layers of slowly drifting value noise make a faint purple-teal nebula.
    vec2 p = dir.xz / (abs(dir.y) + 0.6) * 2.0;
    float t = frameTimeCounter * 0.004;
    float n = 0.0, amp = 0.55;
    for (int i = 0; i < 4; i++) {
        vec2 c = floor(p), f = fract(p);
        f = f * f * (3.0 - 2.0 * f);
        float v = mix(mix(hash12(c), hash12(c + vec2(1, 0)), f.x), mix(hash12(c + vec2(0, 1)), hash12(c + 1.0), f.x), f.y);
        n += v * amp;
        p = p * 2.03 + t;
        amp *= 0.5;
    }
    n = smoothstep(0.45, 1.0, n);
    base += mix(vec3(0.10, 0.03, 0.16), vec3(0.03, 0.10, 0.12), saturate(dir.x * 0.5 + 0.5)) * n * 0.6;
    // Stars: reuse the cell trick with a fixed frame.
    vec3 a = abs(dir);
    vec2 face = a.x > a.y && a.x > a.z ? dir.yz / a.x : (a.y > a.z ? dir.xz / a.y : dir.xy / a.z);
    vec2 cell = floor(face * 140.0);
    float h = hash12(cell + (a.x > a.y && a.x > a.z ? 1.0 : (a.y > a.z ? 2.0 : 3.0)) * sign(dot(dir, vec3(1.0))) * 91.0);
    if (h > 0.975) base += vec3(0.9, 0.85, 1.0) * smoothstep(0.3, 0.0, length(fract(face * 140.0) - 0.5)) * (h - 0.975) * 30.0;
#endif
    return base;
}

#endif
