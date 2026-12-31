#version 330 compatibility
/* Evade Shaders - composite3: bloom, drawn at a quarter of the resolution (scale.composite3) into the corner of
 * colortex3. It sums a few levels of the scene's mip chain. All of them are blurrier than this pass is coarse, so
 * final.fsh only needs one read to add it, instead of 24 for every pixel on the screen. */
#include "/lib/settings.glsl"
#include "/lib/uniforms.glsl"
#include "/lib/common.glsl"

#ifdef BLOOM
const bool colortex0MipmapEnabled = true;
#endif

uniform sampler2D colortex0;

in vec2 uv;

/* RENDERTARGETS: 3 */
layout(location = 0) out vec4 outBloom;

void main() {
    vec3 bloom = vec3(0.0);
    float total = 0.0;
    vec2 t = 1.0 / vec2(viewWidth, viewHeight);
    for (int i = 2; i <= 7; i++) {
        float lod = float(i);
        vec2 o = t * exp2(lod) * 0.5;
        vec3 s = textureLod(colortex0, uv + vec2( o.x,  o.y), lod).rgb + textureLod(colortex0, uv + vec2(-o.x,  o.y), lod).rgb
               + textureLod(colortex0, uv + vec2( o.x, -o.y), lod).rgb + textureLod(colortex0, uv + vec2(-o.x, -o.y), lod).rgb;
        float w = 1.0 / (1.0 + float(i - 2) * 0.6);
        bloom += s * 0.25 * w; total += w;
    }
    outBloom = vec4(bloom / total, 1.0);
}
