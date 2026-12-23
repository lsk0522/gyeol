#version 300 es
// Marks the places of a mask on the finished region.
precision highp float;

#pragma placement

uniform sampler2D photo;
uniform sampler2D sharp;
uniform sampler2D mask;
uniform vec3 tint;
in vec2 place;
out vec4 color;

void main() {
    vec4 value = texture(photo, place);
    vec4 line = texture(mask, placeInPhoto(place).xy);
    float part = clamp(dot(line.rgb, texture(sharp, place).rgb) + line.a, 0.0, 1.0);
    color = vec4(mix(value.rgb, tint, 0.55 * part), value.a);
}
