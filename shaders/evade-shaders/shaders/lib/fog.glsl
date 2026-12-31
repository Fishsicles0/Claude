/* Evade Shaders - fog. Atmospheric haze, the render-distance border, underwater/lava/powder snow fog and the
 * game's own blindness/darkness fog (kept at least as strong as vanilla's, so these effects stay fair). */
#ifndef EVADE_FOG
#define EVADE_FOG

vec3 underwaterFogColor() {
    // fogColor is the game's biome water fog colour while underwater; dim it with time of day and depth.
    float light = mix(0.04, 1.0, eyeSkyAccess() * mix(0.32, 1.0, dayFactor()));
    vec3 c = toLinear(fogColor);
    c = mix(c, luma(c) * vec3(0.30, 1.22, 1.45), 0.35); // sunlit sea is blue-green, never pure blue
    return c * 0.36 * light;
}
// The same, looking one way: bright towards the surface, brightest where the sun stands, dark towards the deep.
vec3 underwaterFogColor(vec3 dir) {
    float up = dir.y * 0.5 + 0.5;
    vec3 c = underwaterFogColor() * mix(0.40, 1.55, up * up * (3.0 - 2.0 * up));
    if (isOverworld()) c *= 1.0 + 0.9 * pow(saturate(dot(dir, lightDirWorld())), 6.0) * dayFactor() * (1.0 - rainStrength);
    return c;
}
const vec3 WATER_EXTINCTION = vec3(0.16, 0.065, 0.05);
const vec3 UNDERWATER_EXTINCTION = vec3(0.034, 0.011, 0.009); // clear sea: the camera is in it, so it must see through it

/* How much of a surface the game's own fog would leave visible at this distance. Every fog below hides at least as much,
 * so the pack never shows more than the plain game. The game mixes fog on the screen's own (gamma) values, where a bright
 * light in dark fog fades sooner than it does here in linear light: hence the power. */
float gameFogVisibility(float dist, float power) {
    if (fogEnd <= fogStart + 0.01 || fogEnd <= 0.0) return 1.0;
    return pow(saturate(1.0 - (dist - fogStart) / (fogEnd - fogStart)), power);
}

vec3 fogDebug = vec3(0.0); // DEBUG_VIEW 3: r = haze amount, g = sky access at the eye, b = distance / 64

vec3 applyFog(vec3 color, vec3 viewPos, bool isSky) {
    vec3 worldDir = normalize(mat3(gbufferModelViewInverse) * viewPos);
    float dist = isSky ? far * 2.0 : length(viewPos);

    if (isEyeInWater == 1) {
        vec3 T = exp(-UNDERWATER_EXTINCTION * dist * (0.8 + FOG_DENSITY * 0.2));
        T = min(T, vec3(gameFogVisibility(dist, 1.0)));
        color = color * T + underwaterFogColor(worldDir) * (1.0 - T);
    } else if (isEyeInWater >= 2) {
        // Lava / powder snow: the game's own short fog.
        float f = saturate((dist - fogStart) / max(fogEnd - fogStart, 0.01));
        color = mix(color, toLinear(fogColor), f);
    } else if (isOverworld()) {
        if (!isSky) {
            vec3 worldPos = viewToPlayer(viewPos) + cameraPosition;
            float heightFalloff = exp(-max(worldPos.y - 62.0, 0.0) / 48.0);
            float density = 0.0011 * FOG_AMOUNT * (1.0 + rainStrength * 4.0) * heightFalloff;
            float f = 1.0 - exp(-dist * density);
            // In caves the haze takes the colour of the dark, not the sky.
            vec3 fogCol = skyHaze(worldDir) * eyeSkyAccess();
            color = mix(color, fogCol, f);
            fogDebug = vec3(f, eyeSkyAccess(), dist / 64.0);
#ifdef BORDER_FOG
            float edge = smoothstep(far * 0.76, far * 0.98, length(viewToPlayer(viewPos).xz));
            if (edge > 0.0) color = mix(color, skyAtmosphere(worldDir), edge); // exact sky, to meet it seamlessly
#endif
        }
    } else if (hasCeiling) {
        vec3 fogCol = toLinear(fogColor);
#ifdef NETHER_HAZE
        float f = 1.0 - exp(-dist * 0.010 * FOG_AMOUNT);
#else
        float f = 0.0;
#endif
        f = max(f, smoothstep(far * 0.6, far * 0.98, dist));
        float seen = gameFogVisibility(dist, 2.2);
        // Lava and lamps are brighter here than the game can draw them: far off they may not cut through its fog.
        color /= 1.0 + (1.0 - seen) * max(max(color.r, color.g) - 0.3, 0.0) * 2.0;
        color = mix(color, fogCol, max(f, 1.0 - seen));
    } else {
        vec3 fogCol = vec3(0.016, 0.010, 0.024);
        float f = isSky ? 0.0 : max(1.0 - exp(-dist * 0.0035 * FOG_AMOUNT), smoothstep(far * 0.7, far, dist));
        color = mix(color, fogCol, f);
    }

    // Blindness and the Warden's Darkness: never see further than vanilla allows.
    float effect = max(blindness, darknessFactor);
    if (effect > 0.0) {
        float f = saturate((dist - fogStart) / max(fogEnd - fogStart, 0.01));
        color = mix(color, vec3(0.0), f * saturate(effect * 4.0));
    }
    return color;
}

#endif
