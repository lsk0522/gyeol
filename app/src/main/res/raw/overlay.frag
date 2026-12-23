#version 300 es
// Marks the places of a mask on the finished region.
precision highp float;

#pragma placement

uniform sampler2D photo;
uniform sampler2D sharp;
uniform sampler2D mask;
uniform vec3 tint;
uniform float heldBack;
in vec2 place;
out vec4 color;

vec3 toLight(vec3 value) {
    return mix(value / 12.92, pow((max(value, 0.0) + 0.055) / 1.055, vec3(2.4)), step(0.04045, value));
}

vec3 toValue(vec3 light) {
    return mix(light * 12.92, 1.055 * pow(max(light, 0.0), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, light));
}

// A raw photo is brighter than white in places. This is how it looks before any edit, which is what everything else
// was measured on.
vec3 plain(vec3 value) {
    if (heldBack == 0.0) return value;
    vec3 light = toLight(value);
    return toValue(light * pow(1.0 + heldBack * light * light * light, vec3(-1.0 / 3.0)));
}

void main() {
    vec4 value = texture(photo, place);
    vec4 line = texture(mask, placeInPhoto(place).xy);
    float part = clamp(dot(line.rgb, plain(texture(sharp, place).rgb)) + line.a, 0.0, 1.0);
    color = vec4(mix(value.rgb, tint, 0.55 * part), value.a);
}
