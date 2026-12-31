#version 330 compatibility
/* Evade Shaders - composite1: water (absorption, refraction, reflections), reflective glass, fog, then the god rays.
 * Water was written by gbuffers_water as surface data only (normal, sky light, tint), so it can be composed
 * here with per-channel absorption against the terrain behind it. */
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"
#include "/lib/sky.glsl"
#include "/lib/fog.glsl"
#define DRAW_CLOUDS
#include "/lib/clouds.glsl"
#include "/lib/waves.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex1;
uniform sampler2D colortex2;
uniform sampler2D colortex4;
#if defined VOLUMETRIC_LIGHT && defined SHADOWS
uniform sampler2D colortex3;
#endif
uniform sampler2D depthtex0;
uniform sampler2D depthtex1;

in vec2 uv;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 outColor;

#if WATER_REFLECTIONS == 2
// Screen-space reflection: march the reflected ray across the screen against the opaque depth buffer.
// Linear interpolation of NDC depth in screen space is exact for a perspective projection.
vec4 screenSpaceReflection(vec3 viewPos, vec3 rayDir, float noise) {
    float maxDist = 96.0;
    if (rayDir.z > 0.0) maxDist = min(maxDist, (-near * 1.5 - viewPos.z) / rayDir.z); // stop before the camera
    if (maxDist <= 0.1) return vec4(0.0);
    vec3 start = viewToScreen(viewPos);
    vec3 end = viewToScreen(viewPos + rayDir * maxDist);
    vec3 delta = (end - start) / float(SSR_STEPS);
    vec3 pos = start + delta * (0.15 + noise);
    for (int i = 0; i < SSR_STEPS; i++) {
        if (any(lessThan(pos.xy, vec2(0.0))) || any(greaterThan(pos.xy, vec2(1.0)))) break;
        float sceneDepth = texture(depthtex1, pos.xy).r;
        if (pos.z > sceneDepth && sceneDepth > 0.56) {
            // Refine the hit with a short binary search.
            vec3 lo = pos - delta, hi = pos;
            for (int j = 0; j < 4; j++) {
                vec3 mid = (lo + hi) * 0.5;
                if (mid.z > texture(depthtex1, mid.xy).r) hi = mid; else lo = mid;
            }
            float sd = texture(depthtex1, hi.xy).r;
            float gap = linearDepth(hi.z) - linearDepth(sd);
            if (gap < 1.0 + linearDepth(hi.z) * 0.05 && sd < 1.0) {
                vec2 edge = smoothstep(vec2(0.0), vec2(0.08), hi.xy) * smoothstep(vec2(1.0), vec2(0.92), hi.xy);
                return vec4(texture(colortex0, hi.xy).rgb, edge.x * edge.y);
            }
        }
        pos += delta;
    }
    return vec4(0.0);
}
#endif

#ifdef GLOSS_ON
// Rings spreading from raindrops: slope of the water at xz. Two layers of cells, each with its own drop and rhythm.
vec2 rainRipples(vec2 xz, float t) {
    vec2 slope = vec2(0.0);
    for (int i = 0; i < 2; i++) {
        vec2 p = xz * (i == 0 ? 1.7 : 2.6) + float(i) * 7.3;
        vec2 cell = floor(p);
        float h = hash12(cell);
        float age = fract(t * (0.9 + 0.5 * h) + h * 17.0);
        vec2 c = fract(p) - 0.5 - (vec2(hash12(cell + 3.7 + floor(t * (0.9 + 0.5 * h) + h * 17.0)), h) - 0.5) * 0.4;
        float d = length(c);
        float ring = d - age * 0.45;
        slope += c / max(d, 1e-3) * sin(ring * 45.0) * exp(-ring * ring * 260.0) * (1.0 - age);
    }
    return slope;
}

// Puddles, metal and polished stone: the world mirrored in opaque blocks.
vec3 shine(vec3 color, vec3 viewPos, vec3 viewDir, vec4 info) {
    float gloss = info.g;
    float metal = step(0.495, info.b);
    float sky = saturate((info.b - metal * 0.5) / 0.49 * 1.07 - 0.04);
    float dist = length(viewPos);
    vec3 n = normalize(mat3(gbufferModelViewInverse) * normalFromDepth(depthtex1, uv, viewPos));
    vec3 a = abs(n);                                        // blocks face along the axes: snap away depth noise
    if (max(a.x, max(a.y, a.z)) > 0.94) n = a.x > 0.94 ? vec3(sign(n.x), 0.0, 0.0) : a.y > 0.94 ? vec3(0.0, sign(n.y), 0.0) : vec3(0.0, 0.0, sign(n.z));
    float noise = ignAnimated(gl_FragCoord.xy, frameCounter);
    bool puddle = metal < 0.5 && gloss > 0.56 && n.y > 0.9;
    if (puddle && rainStrength > 0.05) {
        vec2 xz = viewToPlayer(viewPos).xz + cameraPosition.xz;
        n.xz += rainRipples(xz, frameTimeCounter) * 0.30 * rainStrength * exp(-dist * 0.05);
    } else if (!puddle) {
        n += (vec3(noise, fract(noise * 7.13), fract(noise * 13.7)) - 0.5) * 0.07 * (1.0 - gloss); // slightly rough
    }
    n = normalize(mat3(gbufferModelView) * normalize(n));
    float cosV = saturate(dot(-viewDir, n));
    float f0 = metal > 0.5 ? 0.45 : 0.045;
    float amount = (f0 + (1.0 - f0) * pow(1.0 - cosV, 5.0)) * gloss * (metal > 0.5 ? 0.8 : 1.0) * smoothstep(110.0, 70.0, dist);
    if (amount < 0.004) return color;
    vec3 rv = reflect(viewDir, n);
    vec3 rw = mat3(gbufferModelViewInverse) * rv;
    vec3 refl = color; // under a roof with nothing to mirror: unchanged
    if (isOverworld()) refl = mix(color, skyAtmosphere(rw) * mix(1.0, 0.3, smoothstep(0.06, -0.12, rw.y)), sky * sky); // land is darker than sky
  #if WATER_REFLECTIONS == 2
    if (gloss > 0.33) { // damp ground only gets the sky's sheen
        vec4 ssr = screenSpaceReflection(viewPos, rv, noise);
        refl = mix(refl, ssr.rgb, ssr.a);
    }
  #endif
    if (metal > 0.5) refl *= mix(vec3(1.0), color / max(max(color.r, max(color.g, color.b)), 1e-4), 0.9); // metal colours what it mirrors
    return mix(color, refl, amount);
}
#endif

void main() {
    vec3 color = texture(colortex0, uv).rgb;
    float depth0 = texture(depthtex0, uv).r;
    vec4 surface = texture(colortex1, uv);
    vec3 viewPos = screenToView(uv, depth0);
    vec3 viewDir = normalize(viewPos);

    // The surface data must belong to the surface actually visible here (same distance), never to an old frame
    // or to something now in front of it (the hand, particles).
    bool sameSurface = depth0 < 1.0 && abs(unpackDistance(surface.z) - length(viewPos)) < 0.05 + 0.01 * length(viewPos);
    bool isWater = sameSurface && surface.a > 0.55;
    bool isGlass = sameSurface && surface.a > 0.2 && surface.a < 0.4;
    float sunVis = saturate((surface.a - 0.6) / 0.4);

    if (isWater || isGlass) {
        vec3 nWorld = octDecode(surface.xy);
        vec3 n = normalize(mat3(gbufferModelView) * nWorld);
        vec4 water = texture(colortex2, uv);
        float skyLevel = saturate((water.a - 1.0 / 32.0) * 16.0 / 15.0);

        if (isWater && isEyeInWater != 1) {
            // ---- what is seen through the water
            vec2 refrUV = uv;
            float depth1 = texture(depthtex1, uv).r;
#ifdef WATER_REFRACTION
            vec3 behindPos = screenToView(uv, depth1);
            float strength = saturate(distance(behindPos, viewPos) * 0.5) * 0.05 / (1.0 + length(viewPos) * 0.08);
            vec2 candidate = uv + n.xy * strength;
            float candDepth = texture(depthtex1, candidate).r;
            if (candDepth > depth0) { refrUV = candidate; depth1 = candDepth; } // only bend to things below the surface
            color = texture(colortex0, refrUV).rgb;
#endif
            vec3 floorPos = screenToView(refrUV, depth1);
            float thickness = depth1 >= 1.0 ? 64.0 : distance(floorPos, viewPos);
            vec3 tint = toLinear(water.rgb);
            vec3 extinction = mix(WATER_EXTINCTION * 1.2, (1.0 - tint) * 0.4 + 0.02, 0.5);
            vec3 T = exp(-extinction * thickness);
  #ifdef WATER_CAUSTICS
            if (isOverworld() && depth1 < 1.0) {
                vec3 l = lightDirWorld();
                vec3 fw = viewToPlayer(floorPos) + cameraPosition;
                float focus = saturate(thickness * 0.8) * exp(-thickness * 0.10) * sunVis * smoothstep(0.1, 0.4, l.y);
                color *= mix(1.0, waterCaustics(fw.xz - fw.y * l.xz / max(l.y, 0.3), frameTimeCounter), focus * 0.75);
            }
  #endif
            float skyEnergy = skyLevel * skyLevel * (1.0 - rainStrength * 0.5);
            // The water's own glow: the biome's colour pulled towards clear blue-green, lit by the sky and the sun on it.
            vec3 body = mix(tint, vec3(0.035, 0.30, 0.42) * (0.4 + 1.2 * luma(tint) / 0.2), 0.55);
            vec3 scatterCol = body * (ambientLightColor() * 0.13 + directLightColor() * 0.07 * sunVis)
                            * mix(0.05, 1.0, dayFactor()) * skyEnergy + tint * 0.002;
            color = color * T + scatterCol * (1.0 - T);
        }

        // ---- reflections
        float cosV = saturate(dot(-viewDir, n));
        float f0 = isWater ? 0.02 : 0.04;
        float fresnel = f0 + (1.0 - f0) * pow(1.0 - cosV, 5.0);
        if (isGlass) fresnel *= 0.6;
        if (isWater && isEyeInWater == 1) {
            // Looking up through the surface from below: past the critical angle it mirrors the water.
            float window = smoothstep(0.62, 0.70, cosV);
            vec3 down = reflect(mat3(gbufferModelViewInverse) * viewDir, nWorld);
            vec3 mirror = underwaterFogColor(normalize(down)) * 1.15;
  #ifdef WATER_CAUSTICS
            // The waves show as a net of light on the underside.
            vec3 sp = viewToPlayer(viewPos) + cameraPosition;
            mirror *= 0.55 + 0.75 * waterCaustics(sp.xz * 0.8, frameTimeCounter);
  #endif
            color = mix(mirror, color, window);
        } else {
#if WATER_REFLECTIONS >= 1
            vec3 reflView = reflect(viewDir, n);
            vec3 reflWorld = mat3(gbufferModelViewInverse) * reflView;
            vec3 refl = vec3(0.0);
            if (isOverworld()) {
                refl = skyAtmosphere(reflWorld);
    #if CLOUD_MODE >= 1
                if (isWater && skyLevel > 0.4) {
                    vec4 cl = flatClouds(reflWorld, viewToPlayer(viewPos) + cameraPosition);
                    refl = refl * cl.a + cl.rgb;
                }
    #endif
                refl *= skyLevel * skyLevel;
            }
            else if (hasCeiling) refl = toLinear(fogColor) * 0.5;
            else refl = vec3(0.02, 0.012, 0.03);
  #if WATER_REFLECTIONS == 2
            vec4 ssr = screenSpaceReflection(viewPos, reflView, ignAnimated(gl_FragCoord.xy, frameCounter));
            refl = mix(refl, ssr.rgb, ssr.a);
  #endif
            color = mix(color, refl, fresnel);
            // Sun/moon glint (normalised Blinn-Phong), only where the surface itself is in light.
            if (isOverworld() && isWater) {
                vec3 l = lightDirWorld();
                vec3 h = normalize(l - mat3(gbufferModelViewInverse) * viewDir);
                float spec = pow(saturate(dot(nWorld, h)), 900.0) * 140.0;
                color += directLightColor() * spec * sunVis * fresnel * 6.0;
            }
#endif
        }
    }
#ifdef GLOSS_ON
    else if (depth0 < 1.0 && depth0 > 0.56 && texture(depthtex1, uv).r == depth0) {
        vec4 info = texture(colortex4, uv);
        if (info.g > 0.02) color = shine(color, viewPos, viewDir, info);
    }
#endif

    color = applyFog(color, viewPos, depth0 >= 1.0);
#if defined VOLUMETRIC_LIGHT && defined SHADOWS
    color += texture(colortex3, uv * 0.5).rgb; // composite.fsh drew it into the lower-left quarter
#endif
    outColor = vec4(ditherPacked(color, frameNoise(gl_FragCoord.xy, frameCounter)), 1.0);
#if DEBUG_VIEW == 3
    outColor = vec4(fogDebug, 1.0);
#elif DEBUG_VIEW == 4
    outColor = vec4(texture(colortex0, uv).rgb, 1.0); // before water and fog
#endif
}
