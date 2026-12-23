#version 300 es
// Puts the finished region on the screen.
precision highp float;

uniform sampler2D photo;
uniform vec4 area;       // where the region is on the screen, 0 to 1: left, top, width, height
uniform vec3 background;
uniform bool isWide;     // Display P3 instead of sRGB
uniform bool warnings;   // marks burnt out places red and black ones blue
uniform float corner;    // how round the corners are in pixels, for what lies on top of something else
uniform vec2 shape;      // the size of that in pixels
in vec2 place;
out vec4 color;

const mat3 wideToScreen = mat3(1.2249, -0.0420, -0.0196, -0.2247, 1.0419, -0.0786, 0.0, 0.0, 1.0979);

vec3 toLight(vec3 value) {
    return mix(value / 12.92, pow((value + 0.055) / 1.055, vec3(2.4)), step(0.04045, value));
}

vec3 toValue(vec3 light) {
    return mix(light * 12.92, 1.055 * pow(max(light, 0.0), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, light));
}

void main() {
    vec2 at = (place - area.xy) / area.zw;
    vec2 beyond = abs(at - 0.5) - 0.5;
    vec4 found = texture(photo, at);
    vec3 value = found.rgb;
    float high = max(value.r, max(value.g, value.b));
    if (isWide) value = clamp(toValue(wideToScreen * toLight(value)), 0.0, 1.0);
    if (warnings && high > 254.5 / 255.0) value = vec3(1.0, 0.18, 0.18);
    if (warnings && high < 1.5 / 255.0) value = vec3(0.2, 0.45, 1.0);
    float covers = 1.0;
    if (corner > 0.0) {
        vec2 outwards = abs(place - 0.5) * shape - (0.5 * shape - corner);
        covers = clamp(corner + 0.5 - length(max(outwards, 0.0)), 0.0, 1.0);
    }
    color = vec4(mix(background, value, max(beyond.x, beyond.y) > 0.0 ? 0.0 : found.a), covers);
}
