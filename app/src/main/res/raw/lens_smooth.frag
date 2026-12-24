#version 300 es
// Fills the gaps that single places leave in a disc of light, with a much smaller disc.
precision highp float;

uniform sampler2D blurred;
uniform sampler2D photo;  // as in lens_blur
uniform float radius;     // of the largest disc, in pixels
in vec2 place;
out vec4 color;

void main() {
    float away = clamp((texture(photo, place).a - 0.4) / 0.6, 0.0, 1.0);
    vec2 pixel = 1.0 / vec2(textureSize(blurred, 0));
    float reach = away * radius * 0.17;
    vec3 middle = texture(blurred, place).rgb;
    vec3 sum = middle * middle;
    for (int i = 0; i < 12; i++) {
        float out_ = sqrt((float(i) + 0.8) / 12.0);
        float angle = float(i) * 2.39996;
        vec3 found = texture(blurred, place + vec2(cos(angle), sin(angle)) * out_ * reach * pixel).rgb;
        // Close enough to light.
        sum += found * found;
    }
    color = vec4(sqrt(sum / 13.0), 1.0);
}
