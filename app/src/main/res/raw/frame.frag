#version 300 es
// Cuts, turns, tilts and scales: fetches one region of the result from the photo.
precision highp float;

#pragma placement

uniform sampler2D photo;
uniform vec4 loaded;      // the part of the photo that is in the texture
uniform vec2 fringe;      // how much larger red and blue are read than green, to undo what the lens did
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

vec3 read(vec2 at, bool shrinks, vec2 stepX, vec2 stepY) {
    vec2 inside = (at - loaded.xy) / loaded.zw;
    // Drawn smaller, the photo needs the averages that the chip keeps of it. It has to be told the steps, because it
    // guesses them wrongly where a tilted photo shrinks at one pixel and not at the next.
    return shrinks ? textureGrad(photo, inside, stepX, stepY).rgb : blended(inside * vec2(textureSize(photo, 0)) - 0.5);
}

void main() {
    vec3 found = placeInPhoto(place);
    vec2 at = found.xy;
    vec2 inside = (at - loaded.xy) / loaded.zw;
    vec2 stepX = dFdx(inside);
    vec2 stepY = dFdy(inside);
    vec2 size = vec2(textureSize(photo, 0));
    bool shrinks = max(length(stepX * size), length(stepY * size)) > 1.01;
    vec3 value = read(at, shrinks, stepX, stepY);
    if (fringe != vec2(0.0)) {
        value.r = read(0.5 + (at - 0.5) * (1.0 + fringe.x), shrinks, stepX, stepY).r;
        value.b = read(0.5 + (at - 0.5) * (1.0 + fringe.y), shrinks, stepX, stepY).b;
    }
    vec2 beyond = abs(at - 0.5) - 0.5;
    color = vec4(value, found.z <= 0.0 || max(beyond.x, beyond.y) > 1e-5 ? 0.0 : 1.0);
}
