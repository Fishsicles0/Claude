#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Evade's GUI shape primitive: an analytic signed-distance rounded rectangle (per-corner radii), drawn per pixel in
// device-pixel units, so corners and 1-device-pixel borders stay exact at any GUI scale and any window size.
//
// Modes (ShapeA.w & 3):
//   0 FILL   fill (flat, linear, radial or mirrored gradient), border ring, specular top rim, inner shade, grain
//   1 SHADOW Gaussian falloff of the (offset) shape, optionally knocked out of the shape's own body
//   2 GLOW   the same falloff without knockout (drawn by the additive pipeline)
//   3 ARC    a round-capped ring arc (circular progress)
// Flags: 4 knockout (shadow / glow), 8 Evade Glass (fills), 16 morph (smooth union with a shifted copy, ShapeM),
// 32 key-light sheen on a fill (ShapeM: centre x, y, sigma, strength), 64 an annular sector with rounded corners
// instead of the box (ShapeR: mid radius, half thickness, half angle, direction; ShapeM: corner radius, wheel centre).
// Evade Glass: a thick glass slab. A circular bevel profile across the lip (ShapeG.z wide) bends the backdrop along the
// SDF normal, strongest at the rim, with a faint red/blue split there (dispersion); the flat middle shows the frosted
// backdrop, more saturated, under a tint whose luminance is capped (ShapeM.w) so text on it keeps 4.5:1 over any
// scene. A specular band follows the key light and the cursor, the far rim catches a little light too, an inner
// shadow gives the slab thickness and the lip glows faintly. Without EVADE_GLASS (Lite) there are no backdrop reads:
// the tint lies over what is already drawn (which vanilla's menu blur has frosted) with the same lip lighting.
// Every pixel is dithered by +-0.5 LSB of interleaved gradient noise before the 8-bit write, so gradients, glows
// and scrims never band. Output is premultiplied alpha (the pipelines blend ONE, ONE_MINUS_SRC_ALPHA / ONE, ONE).
//#if MC26
//$$ layout(std140) uniform DynamicTransforms {
//$$     mat4 ModelViewMat;
//$$     mat4 TextureMat;
//$$     vec4 ColorModulator;
//$$     vec3 ModelOffset;
//$$ };
//#else
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};
//#endif

//#if MC26
//$$ layout(location = 0) in vec2 local;
//$$ layout(location = 1) flat in vec4 colA;
//$$ layout(location = 2) flat in vec4 colB;
//$$ layout(location = 3) flat in vec4 colC;
//$$ layout(location = 4) flat in vec4 shapeA;
//$$ layout(location = 5) flat in vec4 shapeR;
//$$ layout(location = 6) flat in vec4 shapeG;
//$$ layout(location = 7) flat in vec4 shapeL;
//$$ layout(location = 8) flat in vec4 shapeM;
//$$ layout(location = 9) in vec2 screenUV;
//#else
in vec2 local;
flat in vec4 colA;
flat in vec4 colB;
flat in vec4 colC;
flat in vec4 shapeA;
flat in vec4 shapeR;
flat in vec4 shapeG;
flat in vec4 shapeL;
flat in vec4 shapeM;
in vec2 screenUV;
//#endif

#ifdef EVADE_GLASS
uniform sampler2D Sampler0; // the backdrop, heavily blurred (frost), 1/4 resolution
uniform sampler2D Sampler1; // the backdrop, lightly blurred, 1/2 resolution: what the lip refracts
#endif

//#if MC26
//$$ layout(location = 0) out vec4 fragColor;
//#else
out vec4 fragColor;
//#endif

const float TAU = 6.28318530718;
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
// The key light: from the top left (100 degrees), in local coordinates (y down).
const vec2 LIGHT = vec2(-0.342, -0.940);

int gFlags;

float ign(vec2 px) {
    return fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))));
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float cornerRadius(vec2 p, vec4 r) {
    return p.x > 0.0 ? (p.y > 0.0 ? r.z : r.y) : (p.y > 0.0 ? r.w : r.x);
}

// Signed distance to a rounded box of half size b and corner radius r (negative inside).
float sdBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

// The outward normal of the box's nearest edge (the light model reads its y). Only computed when lit.
vec2 boxNormal(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    vec2 s = vec2(p.x < 0.0 ? -1.0 : 1.0, p.y < 0.0 ? -1.0 : 1.0);
    if (q.x > 0.0 && q.y > 0.0) return normalize(q) * s;
    return q.x > q.y ? vec2(s.x, 0.0) : vec2(0.0, s.y);
}

// The shape's distance: the box, or (morph) its smooth union with a copy shifted by ShapeM.xy (polynomial smin,
// blend radius ShapeM.z): two positions of a gliding indicator flow into one gooey body.
// A rounded annular sector (emote wheel wedges): radial band and angular wedge combined like a rounded box.
float sdSector(vec2 p) {
    vec2 w = p - shapeM.yz;
    float len = length(w);
    float rel = atan(w.x, -w.y) - shapeR.w;
    rel = mod(rel + 3.14159265, TAU) - 3.14159265;
    vec2 q = len * vec2(sin(rel), -cos(rel));
    float h = shapeR.z;
    float dLine = dot(vec2(abs(q.x), q.y), vec2(cos(h), sin(h)));
    float dRing = abs(len - shapeR.x) - shapeR.y;
    float r = shapeM.x;
    vec2 v = vec2(dRing, dLine) + r;
    return length(max(v, 0.0)) + min(max(v.x, v.y), 0.0) - r;
}

float sdShape(vec2 p) {
    if ((gFlags & 64) != 0) return sdSector(p);
    float d = sdBox(p, shapeA.xy, cornerRadius(p, shapeR));
    if ((gFlags & 16) != 0) {
        vec2 q = p - shapeM.xy;
        float d2 = sdBox(q, shapeA.xy, cornerRadius(q, shapeR));
        // Never blend wider than the shift: two copies almost on top of each other would swell past the quad (square knobs).
        float k = clamp(2.0 * length(shapeM.xy), 1e-3, max(shapeM.z, 1e-3));
        float h = max(k - abs(d - d2), 0.0) / k;
        d = min(d, d2) - h * h * k * 0.25;
        // And never outside the pill around both copies: the blend would bulge past the quad and be cut off flat.
        vec2 m = p - shapeM.xy * 0.5;
        d = max(d, sdBox(m, shapeA.xy + abs(shapeM.xy) * 0.5, cornerRadius(m, shapeR)));
    }
    return d;
}

// A smooth outward normal: the gradient of the shape with its corners rounded at least {@code soft} (so the glass
// lip bends evenly round tight corners instead of creasing on the diagonal).
float sdSoft(vec2 p, float soft) {
    if ((gFlags & 64) != 0) return sdSector(p);
    float rr = min(max(cornerRadius(p, shapeR), soft), min(shapeA.x, shapeA.y));
    float d = sdBox(p, shapeA.xy, rr);
    if ((gFlags & 16) != 0) {
        vec2 q = p - shapeM.xy;
        float d2 = sdBox(q, shapeA.xy, rr);
        float k = max(shapeM.z, 1e-3);
        float h = max(k - abs(d - d2), 0.0) / k;
        d = min(d, d2) - h * h * k * 0.25;
    }
    return d;
}

vec2 softNormal(vec2 p, float soft) {
    vec2 e = vec2(0.5, 0.0);
    vec2 g = vec2(sdSoft(p + e.xy, soft) - sdSoft(p - e.xy, soft), sdSoft(p + e.yx, soft) - sdSoft(p - e.yx, soft));
    float l = length(g);
    return l > 1e-5 ? g / l : vec2(0.0, -1.0);
}

// erf(x) for x >= 0 (Abramowitz and Stegun 7.1.26, |error| < 1.5e-7).
float erfPos(float x) {
    float t = 1.0 / (1.0 + 0.3275911 * x);
    float poly = ((((1.061405429 * t - 1.453152027) * t + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t;
    return 1.0 - poly * exp(-x * x);
}

// Coverage of a Gaussian-blurred edge at signed distance d (0.5 on the edge).
float gaussEdge(float d, float sigma) {
    float x = d / (sigma * 1.41421356);
    float e = erfPos(abs(x));
    return x >= 0.0 ? 0.5 - 0.5 * e : 0.5 + 0.5 * e;
}

// A ring arc around the centre: radius ra, thickness th, from angle a0 (0 = top, clockwise) sweeping sw radians.
float sdArc(vec2 p, float ra, float th, float a0, float sw) {
    float ang = atan(p.x, -p.y);
    float rel = mod(ang - a0, TAU);
    if (sw >= TAU - 1e-3 || rel <= sw) return abs(length(p) - ra) - th * 0.5;
    vec2 e0 = ra * vec2(sin(a0), -cos(a0));
    vec2 e1 = ra * vec2(sin(a0 + sw), -cos(a0 + sw));
    return min(length(p - e0), length(p - e1)) - th * 0.5;
}

vec4 premul(vec4 c) {
    return vec4(c.rgb * c.a, c.a);
}

void main() {
    // Framebuffer UV per device pixel (before any branch or discard: derivatives need every pixel of the quad).
    vec2 px2uv = vec2(dFdx(screenUV.x), dFdy(screenUV.y));
    vec2 p = local;
    vec2 hb = shapeA.xy;
    float bw = shapeA.z;
    int flags = int(shapeA.w + 0.5);
    gFlags = flags;
    int mode = flags & 3;
    bool morph = (flags & 80) != 0; // morph or sector: the shape is not a plain box
    vec4 outc;

    if (mode == 1 || mode == 2) {
        float knock = 1.0;
        if ((flags & 4) != 0) { // knocked-out body: most of a big shadow's pixels end here, before any erf
            float d0 = sdShape(p);
            if (d0 < -0.5) discard;
            knock = 1.0 - clamp(0.5 - d0, 0.0, 1.0);
        }
        vec2 ps = p - vec2(0.0, shapeL.w);
        float sigma = max(shapeL.z, 0.05);
        float d = sdShape(ps);
        if (d > 3.2 * sigma) discard;
        float a = gaussEdge(d, sigma) * knock;
        outc = premul(vec4(colA.rgb, colA.a * a));
    } else {
        vec2 n = vec2(0.0, -1.0);
        float d;
        float r = cornerRadius(p, shapeR);
        if (mode == 3) {
            float th = shapeG.z;
            d = sdArc(p, min(hb.x, hb.y) - th * 0.5, th, shapeG.x, shapeG.y);
        } else {
            d = morph ? sdShape(p) : sdBox(p, hb, r);
        }
        float cov = clamp(0.5 - d, 0.0, 1.0);
        if (cov <= 0.0) discard;
        // A bare ring (a stroke or hairline): nothing to draw inside it.
        if (bw > 0.0 && d < -bw - 0.5 && colA.a <= 0.0 && shapeG.w < 0.5 && shapeL.x <= 0.0 && shapeL.y == 0.0) discard;
        bool glass = mode == 0 && (flags & 8) != 0;
        if (!glass && mode == 0 && (shapeL.x > 0.0 || shapeL.y != 0.0)) n = morph ? softNormal(p, 0.0) : boxNormal(p, hb, r);

        vec4 fill = premul(colA);
        int kind = mode == 3 || glass ? 0 : int(shapeG.w + 0.5);
        if (kind != 0) {
            float t;
            if (kind == 2) {
                t = length(p - shapeG.xy) / max(shapeG.z, 1e-3);
            } else {
                vec2 g = shapeG.xy;
                float len = max(length(g), 1e-3);
                float along = dot(p, g / len);
                if (kind == 3) {
                    float s = clamp(shapeG.z, 0.0, 0.999);
                    t = (abs(along) / (len * 0.5) - s) / (1.0 - s);
                } else {
                    float e = shapeG.z > 0.0 ? shapeG.z : 1.0;
                    t = (along / len + 0.5) / e;
                }
            }
            fill = mix(fill, premul(colB), clamp(t, 0.0, 1.0));
        }

        if (glass) {
            float depth = -d;
            float lip = max(shapeG.z, 1.0);
            vec2 gn;
            if ((flags & 16) != 0) {
                // A morphing drop is lit as one slab: depth and normal come from the hull spanning both ends, so the
                // joint between them is deep glass, not a rim (the smooth union only underestimates depth inside).
                vec2 hc = shapeM.xy * 0.5, hh = hb + abs(shapeM.xy) * 0.5;
                float hr = min(max(cornerRadius(p, shapeR), lip), min(hh.x, hh.y));
                depth = -min(d, sdBox(p - hc, hh, hr));
                vec2 e = vec2(0.5, 0.0);
                vec2 gg = vec2(sdBox(p - hc + e.xy, hh, hr) - sdBox(p - hc - e.xy, hh, hr),
                               sdBox(p - hc + e.yx, hh, hr) - sdBox(p - hc - e.yx, hh, hr));
                gn = length(gg) > 1e-5 ? normalize(gg) : vec2(0.0, -1.0);
            } else {
                gn = softNormal(p, lip);
            }
            float t = clamp(depth / lip, 0.0, 1.0);
            // The bevel: 1 at the rim, easing to 0 where the lip meets the flat top (a rounded, thick lip: the bend
            // spreads across the whole lip instead of hugging the outermost pixels).
            float bevel = pow(1.0 - t, 1.5);
            vec2 toCur = shapeG.xy - p;
            float camt = shapeL.w;
            vec2 ld = normalize(mix(LIGHT, normalize(toCur + vec2(0.0, -0.001)), 0.55 * camt));
            float facing = dot(gn, ld);
            float band = exp(-max(depth, 0.0) / max(lip * 0.30, 0.75));
            // Specular: the lit rim, a weaker catch on the far rim (light leaving the slab), a soft cursor glint.
            float spec = pow(max(facing, 0.0), 5.0) * band + 0.42 * pow(max(-facing, 0.0), 6.0) * band;
            spec += camt * 0.7 * band * exp(-length(toCur) / max(36.0, 0.6 * min(hb.x, hb.y)));
            spec *= shapeL.x;
            float topRim = clamp(depth + 0.5, 0.0, 1.0) * clamp(1.5 - depth, 0.0, 1.0) * clamp(-gn.y, 0.0, 1.0);
            float gFade = floor(shapeM.w) / 1000.0;
            float lumCap = fract(shapeM.w) / 0.999;
            vec4 g;
#ifdef EVADE_GLASS
            // Device px: the lip sees past the rim. At the very edge it shows what lies shapeG.w px outside, easing to
            // no shift where the lip meets the flat top, so the scene round the slab is squeezed into the lip and every
            // line crossing the edge bends (a thick convex lip, not a flat cut).
            vec2 o = gn * bevel * shapeG.w;
            vec2 ouv = vec2(o.x, -o.y) * px2uv;
            // The slab is a lens: what is under the flat top is magnified a little (about the shape's centre).
            vec2 lens = vec2(-p.x, p.y) * 0.035 * px2uv;
            vec3 frost = texture(Sampler0, screenUV + lens + ouv * 0.5).rgb;
            // A wider frost under the flat top (CRITIQUE6: large lettering behind a window still smudged through):
            // more taps further out, weighted in away from the lip, so the content area is an even haze.
            // Only text-holding glass (windows and sheets, tint 0.7 and up): cards keep their clearer frost.
            float flatW = (1.0 - smoothstep(0.0, 0.25, bevel)) * smoothstep(0.55, 0.70, colA.a);
            if (flatW > 0.0) {
                // Sixteen taps on a golden-angle spiral out to 112 device px over the 1/4-res frost. Irregular spacing on
                // purpose: evenly spaced taps line up with evenly spaced stripes or letters and average nothing.
                vec2 c0 = screenUV + lens;
                vec3 wide = vec3(0.0);
                for (int i = 0; i < 16; i++) {
                    float fi = float(i) + 0.5;
                    float a = fi * 2.39996;
                    wide += texture(Sampler0, c0 + vec2(cos(a), sin(a)) * (112.0 * sqrt(fi / 16.0)) * px2uv).rgb;
                }
                frost = mix(frost, (frost + wide) / 17.0, 0.95 * flatW);
                // Big dark shapes still shade the haze: halve the luminance swing round a mid grey (hue kept), so text
                // holding glass reads as one even pane. Never brighter than white's frost, so the contrast cap holds.
                float fl = dot(frost, LUMA);
                frost += vec3((mix(fl, 0.6, 0.5) - fl) * flatW * step(fl, 0.6));
            }
            vec3 sharp = frost;
            if (bevel > 0.03) {
                // The lip reads the pre-blurred half-resolution backdrop, softened further toward the frost (no
                // sharp source: a crisp line crossing the rim must not print a hard notch). Dispersion fades out where
                // the backdrop has strong local contrast, so edges of high-contrast lines never fringe.
                vec3 mid = texture(Sampler1, screenUV + ouv).rgb;
                vec3 far = texture(Sampler0, screenUV + ouv).rgb;
                float busy = smoothstep(0.04, 0.22, abs(dot(mid - far, LUMA)));
                float KD = 0.05 * (1.0 - busy);            // dispersion: red bends least, blue most
                sharp = vec3(texture(Sampler1, screenUV + ouv * (1.0 - KD)).r, mid.g,
                             texture(Sampler1, screenUV + ouv * (1.0 + KD)).b);
                sharp = mix(sharp, far, 0.75); // mostly the soft frost: a dark line crossing the rim must not print a notch
                sharp = max(sharp, far * 0.9); // and never darker than the frost round it (CRITIQUE5: rim notches)
                // The lip concentrates light: a lens edge is brighter than the scene it bends (edge glow sets how much).
                sharp *= 1.0 + 12.0 * colB.a * smoothstep(0.0, 0.5, bevel);
            }
            // The flat top is frost with a touch of clarity; the lip is the bent, brightened scene.
            vec3 bg = mix(frost, sharp, 0.15 + 0.85 * smoothstep(0.02, 0.35, bevel));
            float l0 = dot(bg, LUMA);
            bg = max(mix(vec3(l0), bg, 1.2), 0.0);         // vibrancy
            // Adaptive smoked tint: over a bright backdrop (frost luminance above about 0.45) the tint turns to a
            // lighter, cooler smoked glass (#2A2E37) with a faint white haze, instead of grey plastic.
            float bright = smoothstep(0.30, 0.60, dot(frost * frost, LUMA));
            // Text-holding glass (windows, sheets) takes the smoke half way everywhere: switching it per pixel made big
            // shapes behind a window show through as light and dark patches (CRITIQUE7).
            vec3 tintRgb = mix(colA.rgb, vec3(0.165, 0.180, 0.216), mix(bright, 0.5, 0.8 * flatW));
            vec3 col = mix(bg, tintRgb, colA.a * (1.0 - 0.55 * bevel)); // the tint thins out over the lip
            // Adaptive tint: cap the luminance (linear, gamma 2 approximation) so text keeps its contrast over a white
            // sky; the lip, where no text goes, may stay a little brighter so the bend still shows.
            float Y = dot(col * col, LUMA);
            float cap = mix(lumCap, max(lumCap, 0.45), smoothstep(0.0, 0.5, bevel));
            if (Y > cap) {
                col *= sqrt(cap / Y);
                // At the cap over a bright scene, lean the hue to the cool smoked tint (same luminance): smoked
                // glass, not neutral grey.
                vec3 smoke = tintRgb * sqrt(cap / max(dot(tintRgb * tintRgb, LUMA), 1e-4));
                col = mix(col, smoke, 0.6 * bright);
            }
            // Fresnel: glass grows lighter and more reflective toward its grazing edge; smoked glass has a faint haze.
            col = mix(col, vec3(1.0), 0.10 * bevel * bevel) + 0.005 * bright;
            g = vec4(col, 1.0);
#else
            g = premul(colA);
#endif
            // Inner shadow (the slab's thickness), deepest on the side away from the light.
            float sh = shapeL.y * (1.0 - smoothstep(0.0, lip * 1.4, depth)) * (0.5 + 0.5 * max(-facing, 0.0));
            g = vec4(g.rgb * (1.0 - sh), sh + g.a * (1.0 - sh));
            // Edge glow: light caught inside the lip (additive).
            g.rgb += colB.rgb * colB.a * 0.5 * exp(-max(depth, 0.0) / max(lip * 0.45, 1.0));
            // The rim line: a thin bright edge all the way round (the cut edge of the slab catching light), brightest
            // where it faces the light, a little on the far side too.
            float edge = clamp(depth + 0.5, 0.0, 1.0) * clamp(1.8 - depth, 0.0, 1.0);
            float rimLine = edge * (0.09 + 0.45 * pow(max(facing, 0.0), 2.0) + 0.22 * pow(max(-facing, 0.0), 3.0)) * min(1.0, shapeL.x * 1.4);
#ifdef EVADE_GLASS
            rimLine += edge * 0.10 * bright;               // smoked glass: a brighter rim (white at about .22)
#endif
            float w = clamp(spec + 0.12 * topRim + rimLine, 0.0, 1.0);
            g = vec4(1.0) * w + g * (1.0 - w);
            if (shapeL.z > 0.0) g.rgb += (hash12(floor(gl_FragCoord.xy)) - 0.5) * shapeL.z * g.a;
            fill = g * gFade;
        } else if (mode == 0) {
            float depth = -d - bw; // distance inside the border ring
            // Key light sheen: a soft white light where the cursor is (light added to the fill, premultiplied).
            if ((flags & 32) != 0) {
                vec2 dc = p - shapeM.xy;
                float sg = max(shapeM.z, 1.0);
                fill.rgb += vec3(shapeM.w * exp(-dot(dc, dc) / (2.0 * sg * sg))) * fill.a;
            }
            // Grain: static per-pixel noise that breaks up flat translucent fills.
            if (shapeL.z > 0.0) fill.rgb += (hash12(floor(gl_FragCoord.xy)) - 0.5) * shapeL.z * fill.a;
            // Inner shade: a soft dark band inside the bottom edge (> 0, raised) or the top edge (< 0, sunken).
            if (shapeL.y != 0.0) {
                float facing = shapeL.y > 0.0 ? max(n.y, 0.0) : max(-n.y, 0.0);
                float k = abs(shapeL.y) * (1.0 - smoothstep(0.0, 2.5, depth)) * facing;
                fill = vec4(fill.rgb * (1.0 - k), k + fill.a * (1.0 - k));
            }
            // Specular rim: one device pixel inside the top edge, lit from above, brightest at the highlight x and
            // fading out toward the left and right ends (a light catch, not a frame).
            if (shapeL.x > 0.0) {
                float band = clamp(depth + 0.5, 0.0, 1.0) * clamp(1.5 - depth, 0.0, 1.0);
                float facing = clamp(-n.y, 0.0, 1.0);
                float across = 1.0 - clamp(abs(p.x - shapeL.w) / max(hb.x, 1.0), 0.0, 1.0);
                float k = shapeL.x * band * facing * facing * smoothstep(0.0, 0.45, across);
                fill = vec4(1.0) * k + fill * (1.0 - k);
            }
        }

        outc = fill * cov;
        if (bw > 0.0) {
            float inner = clamp(0.5 - (d + bw), 0.0, 1.0);
            float ring = max(cov - inner, 0.0);
            vec4 bc = premul(colC);
            outc = bc * ring + outc * (1.0 - bc.a * ring);
        }
    }

    // +-0.5 LSB dither at full strength everywhere, faint alpha included (the far tail of a large additive glow is
    // exactly where 1-step rings show). It never adds visible noise: the output is premultiplied, so the noise lands
    // on the final 8-bit value as at most half a step, and a value that is already a whole step (a flat opaque fill,
    // or the untouched background under a zero-strength pixel) rounds back to itself. Only values between two steps
    // (gradients, glows, fades) are spread across their two neighbours.
    if (outc.a <= 0.0005 && max(outc.r, max(outc.g, outc.b)) <= 0.0005) discard; // nothing to add (checked before the noise)
    outc.rgb += (ign(gl_FragCoord.xy) - 0.5) / 255.0;
    outc.rgb = max(outc.rgb, vec3(0.0));
    fragColor = outc;
}
