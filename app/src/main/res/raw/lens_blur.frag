#version 300 es
// The second step: averages over the disc of light that each place makes in a lens.
precision highp float;

uniform sampler2D photo;  // from lens_prepare: colours multiplied by the last number, which says how blurred they are
uniform float radius;     // of the largest disc, in pixels
uniform float lights;     // how much bright places stand out
uniform int shape;        // LightShape
in vec2 place;
out vec4 color;

vec3 toLight(vec3 value) {
    return mix(value / 12.92, pow((max(value, 0.0) + 0.055) / 1.055, vec3(2.4)), step(0.04045, value));
}

vec3 toValue(vec3 light) {
    return mix(light * 12.92, 1.055 * pow(max(light, 0.0), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, light));
}

// How much light falls on a place of the disc, which reaches to 1.
float lightAt(vec2 at) {
    float away = length(at);
    if (shape == 1) return 0.35 + 1.1 * smoothstep(0.62, 0.92, away);
    if (shape == 2) {
        // Five blades: the distance to the nearest side.
        float turn = mod(atan(at.x, -at.y) + 0.62832, 1.25664) - 0.62832;
        return 1.0 - smoothstep(0.76, 0.84, away * cos(turn));
    }
    if (shape == 3) return smoothstep(0.52, 0.64, away);
    if (shape == 4) {
        // Towards the corners the rim of the lens cuts discs off.
        vec2 off = (place - 0.5) * 1.5;
        return 1.0 - smoothstep(0.93, 1.03, length(at + off));
    }
    if (shape == 5) return 1.0 - smoothstep(0.95, 1.02, length(at * vec2(1.9, 1.0)));
    return 1.0;
}

void main() {
    vec4 middle = texture(photo, place);
    float away = middle.a <= 0.0 ? 0.0 : clamp((middle.a - 0.4) / 0.6, 0.0, 1.0);
    float reach = max(away * radius, 0.75);
    vec2 pixel = 1.0 / vec2(textureSize(photo, 0));
    // Between 96 places there is room in a large disc, so smaller copies of the photo are read there.
    float level = max(log2(reach * 0.2), 0.0);
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = 0; i < 96; i++) {
        float out_ = sqrt((float(i) + 0.5) / 96.0);
        float angle = float(i) * 2.39996;
        vec2 at = vec2(cos(angle), sin(angle)) * out_;
        vec4 found = textureLod(photo, place + at * reach * pixel, level);
        vec3 light = toLight(found.rgb / max(found.a, 0.004));
        float bright = max(light.r, max(light.g, light.b));
        float share = found.a * lightAt(at) * (1.0 + lights * 14.0 * smoothstep(0.55, 1.0, bright));
        sum += light * share;
        total += share;
    }
    vec3 plain = middle.rgb / max(middle.a, 0.004);
    color = vec4(mix(plain, toValue(sum / max(total, 1e-5)), step(1e-4, total)), 1.0);
}
