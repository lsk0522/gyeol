#version 300 es
// The last step: the blurred photo where it is out of focus, and the sharp region elsewhere.
precision highp float;

#pragma placement

uniform sampler2D photo;    // the region after framing and noise reduction
uniform sampler2D blurred;  // the whole photo
uniform sampler2D depth;
uniform float focus;
uniform float range;
uniform float radius;       // of the largest disc, in pixels of the blurred photo
uniform bool showsDepth;
uniform float heldBack;     // as in develop.frag
uniform float top;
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

// The other way round, for a photo that was already held back.
vec3 bright(vec3 value) {
    if (heldBack == 0.0) return value;
    vec3 light = toLight(value);
    return min(toValue(light * pow(max(1.0 - heldBack * light * light * light, vec3(1e-6)), vec3(-1.0 / 3.0))), top);
}

void main() {
    vec4 value = texture(photo, place);
    vec2 at = placeInPhoto(place).xy;
    vec4 line = texture(depth, at);
    vec3 soft = bright(texture(blurred, at).rgb);
    float near = clamp(dot(line.rgb, plain(value.rgb)) + line.a, 0.0, 1.0);
    float away = clamp((abs(near - focus) - range) / max(1.0 - range, 0.2) * 1.6, 0.0, 1.0);
    vec3 mixed = mix(value.rgb, soft, smoothstep(0.35, 1.6, away * radius));
    // Blue for far, through violet to red for near. What is sharp shines.
    vec3 shown = mix(vec3(0.12, 0.25, 0.75), vec3(0.88, 0.22, 0.20), near);
    shown = mix(shown * 0.8, mix(shown, vec3(1.0), 0.6), away <= 0.0 ? 1.0 : 0.0);
    color = vec4(showsDepth ? shown : mixed, value.a);
}
