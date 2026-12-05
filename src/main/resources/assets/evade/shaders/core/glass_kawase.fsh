#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Evade Glass backdrop: one step of a dual-Kawase blur (Marius Bjorge, SIGGRAPH 2015). DOWN halves the image with a
// 5-tap kernel (centre plus four diagonal bilinear taps, half a destination texel out); UP doubles it with an 8-tap
// tent. Down to 1/16 and back up to 1/4 gives a wide, smooth frost for a few hundred thousand texel reads.
uniform sampler2D InSampler;

//#if MC26
//$$ layout(location = 0) in vec2 texCoord;
//#else
in vec2 texCoord;
//#endif

//#if MC26
//$$ layout(location = 0) out vec4 fragColor;
//#else
out vec4 fragColor;
//#endif

void main() {
    vec2 ts = 1.0 / vec2(textureSize(InSampler, 0)); // source texel
#ifdef UP
    vec2 h = ts * 0.5;
    vec4 s = texture(InSampler, texCoord + vec2(-h.x * 2.0, 0.0));
    s += texture(InSampler, texCoord + vec2(-h.x, h.y)) * 2.0;
    s += texture(InSampler, texCoord + vec2(0.0, h.y * 2.0));
    s += texture(InSampler, texCoord + vec2(h.x, h.y)) * 2.0;
    s += texture(InSampler, texCoord + vec2(h.x * 2.0, 0.0));
    s += texture(InSampler, texCoord + vec2(h.x, -h.y)) * 2.0;
    s += texture(InSampler, texCoord + vec2(0.0, -h.y * 2.0));
    s += texture(InSampler, texCoord + vec2(-h.x, -h.y)) * 2.0;
    fragColor = vec4((s / 12.0).rgb, 1.0);
#else
    vec4 s = texture(InSampler, texCoord) * 4.0;
    s += texture(InSampler, texCoord - ts);
    s += texture(InSampler, texCoord + ts);
    s += texture(InSampler, texCoord + vec2(ts.x, -ts.y));
    s += texture(InSampler, texCoord - vec2(ts.x, -ts.y));
    fragColor = vec4((s / 8.0).rgb, 1.0);
#endif
}
