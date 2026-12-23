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
in vec2 place;
out vec4 color;

void main() {
    vec4 value = texture(photo, place);
    vec2 at = placeInPhoto(place).xy;
    vec4 line = texture(depth, at);
    vec3 soft = texture(blurred, at).rgb;
    float near = clamp(dot(line.rgb, value.rgb) + line.a, 0.0, 1.0);
    float away = clamp((abs(near - focus) - range) / max(1.0 - range, 0.2) * 1.6, 0.0, 1.0);
    vec3 mixed = mix(value.rgb, soft, smoothstep(0.35, 1.6, away * radius));
    // Blue for far, through violet to red for near. What is sharp shines.
    vec3 shown = mix(vec3(0.12, 0.25, 0.75), vec3(0.88, 0.22, 0.20), near);
    shown = mix(shown * 0.8, mix(shown, vec3(1.0), 0.6), away <= 0.0 ? 1.0 : 0.0);
    color = vec4(showsDepth ? shown : mixed, value.a);
}
