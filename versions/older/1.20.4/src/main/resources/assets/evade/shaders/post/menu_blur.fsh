#version 330
// Evade menu blur, one direction: the pixels nearest count most, so edges fade out softly.
uniform sampler2D InSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 one = 1.0 / vec2(textureSize(InSampler, 0));
    vec2 way = DOWN == 1 ? vec2(0.0, one.y) : vec2(one.x, 0.0);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int i = -RADIUS; i <= RADIUS; i++) {
        float w = float(RADIUS + 1 - abs(i));
        sum += texture(InSampler, texCoord + way * float(i)).rgb * w;
        weights += w;
    }
    fragColor = vec4(sum / weights, 1.0);
}
