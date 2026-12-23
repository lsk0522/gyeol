#version 300 es
// Cuts, turns and scales: fetches one region of the result from the photo.
precision highp float;

uniform sampler2D photo;
uniform mat3 placement;   // from the result to the photo, both 0 to 1
uniform vec4 region;      // the part of the result to draw: left, top, width, height
uniform vec4 loaded;      // the part of the photo that is in the texture
in vec2 place;
out vec4 color;

void main() {
    vec2 at = (placement * vec3(region.xy + place * region.zw, 1.0)).xy;
    vec2 beyond = abs(at - 0.5) - 0.5;
    vec3 found = texture(photo, (at - loaded.xy) / loaded.zw).rgb;
    color = vec4(found, max(beyond.x, beyond.y) > 1e-5 ? 0.0 : 1.0);
}
