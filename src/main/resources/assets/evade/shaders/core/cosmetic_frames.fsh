#version 330

// One frame of an animated cosmetic texture, blended toward the next. The whole strip stays on the graphics card, so
// moving an animation on costs one small draw instead of blending and uploading the frame from main memory.

uniform sampler2D InSampler;

layout(std140) uniform Frames {
    vec4 Step;      // this frame, the next one, how far between them (0..1), rows in a frame
};

out vec4 fragColor;

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    int rows = int(Step.w + 0.5);
    vec4 a = texelFetch(InSampler, ivec2(p.x, p.y + int(Step.x + 0.5) * rows), 0);
    vec4 b = texelFetch(InSampler, ivec2(p.x, p.y + int(Step.y + 0.5) * rows), 0);
    fragColor = mix(a, b, Step.z);
}
