#version 300 es
// Cuts, turns and scales: fetches one region of the result from the photo.
precision highp float;

uniform sampler2D photo;
uniform mat3 placement;   // from the result to the photo, both 0 to 1
uniform vec4 region;      // the part of the result to draw: left, top, width, height
uniform vec4 loaded;      // the part of the photo that is in the texture
in vec2 place;
out vec4 color;

// Blends the four nearest pixels. Chips do this with coarse steps, which the later rounds would make visible.
vec3 blended(vec2 spot) {
    ivec2 last = textureSize(photo, 0) - 1;
    vec2 corner = floor(spot);
    vec2 part = spot - corner;
    ivec2 one = clamp(ivec2(corner), ivec2(0), last);
    ivec2 two = clamp(ivec2(corner) + 1, ivec2(0), last);
    vec3 upper = mix(texelFetch(photo, one, 0).rgb, texelFetch(photo, ivec2(two.x, one.y), 0).rgb, part.x);
    vec3 lower = mix(texelFetch(photo, ivec2(one.x, two.y), 0).rgb, texelFetch(photo, two, 0).rgb, part.x);
    return mix(upper, lower, part.y);
}

void main() {
    vec2 at = (placement * vec3(region.xy + place * region.zw, 1.0)).xy;
    vec2 beyond = abs(at - 0.5) - 0.5;
    vec2 inside = (at - loaded.xy) / loaded.zw;
    vec2 spot = inside * vec2(textureSize(photo, 0)) - 0.5;
    // Drawn smaller, the photo needs the averages that the chip keeps of it.
    bool shrinks = max(length(dFdx(spot)), length(dFdy(spot))) > 1.01;
    vec3 found = shrinks ? texture(photo, inside).rgb : blended(spot);
    color = vec4(found, max(beyond.x, beyond.y) > 1e-5 ? 0.0 : 1.0);
}
