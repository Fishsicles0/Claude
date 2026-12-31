#version 330
// Evade menu blur, one direction: every pixel within the radius counts the same, as in later versions' own blur.
uniform sampler2D InSampler;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 one = 1.0 / vec2(textureSize(InSampler, 0));
    vec2 way = DOWN == 1 ? vec2(0.0, one.y) : vec2(one.x, 0.0);
    vec3 sum = vec3(0.0);
    for (int i = -RADIUS; i <= RADIUS; i++) sum += texture(InSampler, texCoord + way * float(i)).rgb;
    fragColor = vec4(sum / float(2 * RADIUS + 1), 1.0);
}
