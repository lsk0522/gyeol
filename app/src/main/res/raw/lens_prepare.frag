#version 300 es
// The first step of a blurred background: how far out of focus each place of the whole photo is.
precision highp float;

uniform sampler2D photo;
uniform sampler2D depth;  // lines as in edgeLines: 0 for the furthest place, 1 for the nearest
uniform float focus;
uniform float range;      // how much nearer and further is still sharp
in vec2 place;
out vec4 color;

void main() {
    vec3 value = texture(photo, place).rgb;
    vec4 line = texture(depth, place);
    float near = clamp(dot(line.rgb, value) + line.a, 0.0, 1.0);
    float away = clamp((abs(near - focus) - range) / max(1.0 - range, 0.2) * 1.6, 0.0, 1.0);
    // What is sharp counts for nothing, so that it leaves no traces in the blur around it.
    float counts = smoothstep(0.0, 0.08, away) * (0.4 + 0.6 * away);
    color = vec4(value * counts, counts);
}
