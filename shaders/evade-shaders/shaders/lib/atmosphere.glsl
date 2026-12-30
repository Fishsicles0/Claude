/* Evade Shaders - the atmosphere, solved once per frame into a small table (prepare.fsh -> colortex6).
 *
 * For every table entry the view ray is marched through a round planet's air: Rayleigh (air), Mie (haze) and ozone,
 * lit by the sun and, much weaker, by the moon. How much light reaches a point is the Chapman function (Schueler 2012),
 * a closed form that also works below the horizon, so twilight and the planet's shadow come out by themselves.
 * Light that scattered more than once is a small fitted fill. Units: kilometres.
 *
 * The rest of the pack reads the table (skyAtmosphere in sky.glsl): the sky, fog and water reflections all agree, and
 * each pixel pays one texture read instead of the whole formula.
 */
#ifndef EVADE_ATMOSPHERE
#define EVADE_ATMOSPHERE

const float AIR_R0 = 6371.0;          // planet radius
const float AIR_TOP = 90.0;           // top of the air
const vec3  AIR_RAY = vec3(5.8, 13.5, 33.1) * 1e-3;  // Rayleigh scattering at sea level
const float AIR_MIE = 4.2e-3;                          // haze scattering at sea level (extinction x1.11)
const vec3  AIR_OZONE = vec3(0.65, 1.88, 0.085) * 1e-3;
const float AIR_HR = 8.0, AIR_HM = 1.2;                // scale heights
const float AIR_SUN = 22.0;                            // sunlight above the air, scene units

// Amount of air (relative to straight up) towards a direction with zenith cosine mu, from a point at radius r.
float chapman(float r, float h, float mu) {
    float x = r / h;
    float c = sqrt(1.5707963 * x);
    if (mu >= 0.0) return c / ((c - 1.0) * mu + 1.0);
    float x0 = sqrt(max(1.0 - mu * mu, 0.0)) * x;                      // closest approach to the planet's centre
    return 2.0 * sqrt(1.5707963 * x0) * exp(min(x - x0, 60.0)) - c / ((c - 1.0) * -mu + 1.0);
}

// Sun or moon light left at a point: air, haze and ozone on the way, nothing in the planet's shadow (soft edge).
vec3 lightAt(float r, float mu) {
    float h = r - AIR_R0;
    vec3 od = AIR_RAY * AIR_HR * exp(-h / AIR_HR) * chapman(r, AIR_HR, mu)
            + AIR_MIE * 1.11 * AIR_HM * exp(-h / AIR_HM) * chapman(r, AIR_HM, mu);
    float s = r / (AIR_R0 + 25.0);                                     // ozone sits in a layer near 25 km
    od += AIR_OZONE * 15.0 / sqrt(max(1.0 - s * s * (1.0 - mu * mu), 0.004));
    float closest = r * sqrt(max(1.0 - mu * mu, 0.0));
    float seen = mu >= 0.0 ? 1.0 : smoothstep(AIR_R0 - 3.0, AIR_R0 + 3.0, closest);
    return exp(-od) * seen;
}

float airPhaseMie(float c) {                                           // haze: a wide lobe plus a tight one at the sun
    float wide = 0.0796 * (1.0 - 0.36) / pow(1.36 - 1.2 * c, 1.5);
    float tight = 0.0796 * (1.0 - 0.7225) / pow(1.7225 - 1.7 * c, 1.5);
    return mix(wide, tight, 0.35);
}

// Light scattered towards the eye along dir (dir.y >= 0) from one body.
vec3 marchAtmosphere(vec3 dir, vec3 body, vec3 lit) { // lit: where its light comes from (goldenSun)
    const int STEPS = 18;
    float r0 = AIR_R0 + 0.3;
    float b = r0 * dir.y;
    float rt = AIR_R0 + AIR_TOP;
    float len = -b + sqrt(b * b + rt * rt - r0 * r0);
    float c = dot(dir, body);
    float pr = 0.0597 * (1.0 + c * c), pm = airPhaseMie(c);
    vec3 od = vec3(0.0), sum = vec3(0.0);
    float prev = 0.0;
    for (int i = 0; i < STEPS; i++) {
        float f = (float(i) + 1.0) / float(STEPS);
        float t = len * f * f;                                         // short steps in the thick air near the eye
        float dt = t - prev;
        float m = prev + dt * 0.5;
        prev = t;
        vec3 p = vec3(0.0, r0, 0.0) + dir * m;
        float r = length(p), h = r - AIR_R0, mu = dot(p, lit) / r;
        float dr = exp(-h / AIR_HR), dm = exp(-h / AIR_HM), oz = max(1.0 - abs(h - 25.0) / 15.0, 0.0);
        vec3 sr = AIR_RAY * dr;
        float sm = AIR_MIE * dm;
        vec3 stepOd = (sr + sm * 1.11 + AIR_OZONE * oz) * dt;
        vec3 T = exp(-(od + stepOd * 0.5));
        od += stepOd;
        vec3 many = vec3(0.036, 0.052, 0.070) * smoothstep(-0.18, 0.40, mu);
        sum += T * dt * ((sr * pr + sm * pm) * lightAt(r, mu) + (sr + sm) * many);
    }
    return sum;
}

#endif
