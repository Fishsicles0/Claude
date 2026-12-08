#version 330
//#if MC26
//$$ #extension GL_ARB_separate_shader_objects : require
//#else
//#endif

// Evade Color Grading: saturation, contrast, brightness and warmth on the world image (no shader pack needed).
// ControlSampler is a 1x1 texture the client updates: red = saturation (0..2), green = contrast (0.5..1.5),
// blue = brightness (0.5..1.5), alpha = warmth (-1..1).

uniform sampler2D InSampler;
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
    vec3 c = texture(InSampler, texCoord).rgb;
    vec4 k = texture(ControlSampler, vec2(0.5));
    float saturation = k.r * 2.0, contrast = 0.5 + k.g, brightness = 0.5 + k.b, warmth = k.a * 2.0 - 1.0;
    c *= brightness;
    c *= vec3(1.0 + 0.08 * warmth, 1.0, 1.0 - 0.08 * warmth);
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(l), c, saturation);
    c = (c - 0.5) * contrast + 0.5;
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
