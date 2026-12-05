#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Evade Motion Blur: mixes this frame with the blended result of the previous one.
// ControlSampler is a 1x1 texture the client updates: red = how much of the previous frame to keep (0 seeds).
// A freshly created "previous" target is cleared to transparent black, so its alpha also turns blending off.

uniform sampler2D InSampler;
uniform sampler2D PrevSampler;
uniform sampler2D ControlSampler;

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
    vec3 current = texture(InSampler, texCoord).rgb;
    vec4 previous = texture(PrevSampler, texCoord);
    float keep = clamp(texture(ControlSampler, vec2(0.5)).r, 0.0, 0.95) * previous.a;
    fragColor = vec4(mix(current, previous.rgb, keep), 1.0);
}
