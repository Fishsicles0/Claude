#version 330 compatibility
/* Evade Shaders - composite2: temporal anti-aliasing.
 * The scene is rendered with a sub-pixel jitter each frame; here the previous result is re-projected with the
 * last frame's camera, clamped to the colour range of the current 3x3 neighbourhood (in YCoCg, to reject
 * ghosts) and blended in. Blending uses luminance-weighted colours so bright pixels don't flicker. */
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"

uniform sampler2D colortex0;
uniform sampler2D colortex5;
uniform sampler2D depthtex0;

in vec2 uv;

// final.fsh reads the result from the history itself: full precision, and one buffer less to write.
/* RENDERTARGETS: 5 */
layout(location = 0) out vec4 outHistory;

vec3 toYCoCg(vec3 c) { return vec3(0.25 * c.r + 0.5 * c.g + 0.25 * c.b, 0.5 * c.r - 0.5 * c.b, -0.25 * c.r + 0.5 * c.g - 0.25 * c.b); }
vec3 fromYCoCg(vec3 c) { return vec3(c.x + c.y - c.z, c.x + c.z, c.x - c.y - c.z); }
vec3 compress(vec3 c) { return c / (1.0 + luma(c)); }
vec3 expand(vec3 c) { return c / max(1.0 - luma(c), 1e-3); }

// History read with a 5-tap Catmull-Rom filter (bilinear taps at the weighted centres): a bilinear read blurs the
// history a little every frame, which is what made TAA soft; this keeps it sharp. Jimenez 2016 / Karis 2014.
vec3 historyCatmullRom(vec2 p) {
    vec2 size = vec2(viewWidth, viewHeight);
    vec2 pos = p * size;
    vec2 c1 = floor(pos - 0.5) + 0.5;
    vec2 f = pos - c1;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2;
    vec2 t0 = (c1 - 1.0) / size, t3 = (c1 + 2.0) / size, t12 = (c1 + w2 / w12) / size;
    vec3 r = textureLod(colortex5, vec2(t12.x, t0.y), 0.0).rgb * (w12.x * w0.y)
           + textureLod(colortex5, vec2(t0.x, t12.y), 0.0).rgb * (w0.x * w12.y)
           + textureLod(colortex5, t12, 0.0).rgb * (w12.x * w12.y)
           + textureLod(colortex5, vec2(t3.x, t12.y), 0.0).rgb * (w3.x * w12.y)
           + textureLod(colortex5, vec2(t12.x, t3.y), 0.0).rgb * (w12.x * w3.y);
    float w = w12.x * w0.y + w0.x * w12.y + w12.x * w12.y + w3.x * w12.y + w12.x * w3.y;
    return max(r / w, 0.0);
}

// Pulls the history toward the box's centre until it is inside (keeps its hue, unlike a per-channel clamp).
vec3 clipToBox(vec3 h, vec3 mn, vec3 mx) {
    vec3 c = 0.5 * (mx + mn), e = 0.5 * (mx - mn) + 1e-5;
    vec3 v = h - c;
    vec3 a = abs(v / e);
    float m = max(a.x, max(a.y, a.z));
    return m > 1.0 ? c + v / m : h;
}

void main() {
    vec2 texel = 1.0 / vec2(viewWidth, viewHeight);
    vec3 current = texture(colortex0, uv).rgb;
#ifdef TAA
    float depth = texture(depthtex0, uv).r;
    vec2 prevUV = uv;
    if (depth > 0.56) { // the hand (depth < 0.56) moves with the camera: no re-projection
        vec3 p = viewToPlayer(screenToView(uv, depth));
        if (depth >= 1.0) p = mat3(gbufferModelViewInverse) * screenToView(uv, depth); // sky: rotation only
        else p += cameraPosition - previousCameraPosition;
        vec4 prev = gbufferPreviousProjection * (gbufferPreviousModelView * vec4(p, 1.0));
        prevUV = prev.xy / prev.w * 0.5 + 0.5;
    }

    // Neighbourhood statistics (variance clipping): a box of mean +- 1.25 standard deviations, inside min/max.
    vec3 cmin = vec3(1e9), cmax = vec3(-1e9), m1 = vec3(0.0), m2 = vec3(0.0);
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec3 s = toYCoCg(compress(texture(colortex0, uv + vec2(x, y) * texel).rgb));
        cmin = min(cmin, s); cmax = max(cmax, s); m1 += s; m2 += s * s;
    }
    m1 /= 9.0;
    vec3 sigma = sqrt(max(m2 / 9.0 - m1 * m1, 0.0));
    vec3 bmin = max(cmin, m1 - 1.25 * sigma), bmax = min(cmax, m1 + 1.25 * sigma);
    vec3 history = toYCoCg(compress(historyCatmullRom(prevUV)));
    history = clipToBox(history, bmin, bmax);
    // A NaN or infinity in the history would stay forever as a black pixel: start that pixel again from this frame.
    vec3 cur = toYCoCg(compress(current));
    if (any(isnan(history)) || any(isinf(history))) history = cur;

    bool offscreen = any(lessThan(prevUV, vec2(0.0))) || any(greaterThan(prevUV, vec2(1.0)));
    vec2 motionPx = (uv - prevUV) * vec2(viewWidth, viewHeight);
    float weight = offscreen ? 0.0 : mix(0.9, 0.75, saturate(length(motionPx) / 12.0));
    vec3 result = expand(fromYCoCg(mix(cur, history, weight)));
    outHistory = vec4(result, 1.0);
#else
    outHistory = vec4(current, 1.0);
#endif
}
