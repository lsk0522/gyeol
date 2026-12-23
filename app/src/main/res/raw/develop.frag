#version 300 es
// Light, colour and detail. The order is that of a darkroom: air, light, tones, colour, sharpness, and last the print.
precision highp float;

#pragma placement

uniform sampler2D photo;   // the region after framing and noise reduction
uniform sampler2D before;  // the same before any mask, to judge the surroundings by
uniform sampler2D sharp;   // the same before the background was blurred, to find the edges of a mask
uniform sampler2D under;   // what stays where the mask is not
uniform sampler2D mask;    // MaskMap, lying over the whole photo
uniform float masked;      // how much of the mask counts, or below 0 for the whole region
uniform float ditherStep;
uniform float heldBack;    // RawTone, or 0 for a photo that is nowhere brighter than white
uniform float top;         // the brightest value that is kept
uniform sampler2D tones;   // LocalMaps.tones and .details, lying over the whole photo
uniform sampler2D details;
uniform sampler2D table;   // ToneTable
uniform sampler2D glow;    // GlowMap, lying over the whole photo
uniform sampler2D recolor; // ColorTables: how far each colour moves, with a square for each step of blue
uniform bool recolors;

uniform vec3 haze;
uniform float dehaze;
uniform vec3 balance;      // what each colour of light is multiplied by
uniform float gain;        // Exposure
uniform float rollOff;
uniform vec3 shade;        // what the lens took from the corners, and the width of the photo divided by its height
uniform float clarity;
uniform float textureAmount;
uniform float vibrance;
uniform float saturation;
uniform float sharpen;
uniform float sharpenRadius; // in pixels of this region
uniform float sharpenDetail;
uniform float sharpenMask;
uniform vec2 ditherStart;  // where this region starts, so neighbouring regions share one pattern

uniform float curveSaturation;
uniform vec2 defringe;       // purple, green
uniform vec2 defringeReach;  // how far around these hues, as a sine
uniform float defringeRadius; // in pixels of this region
uniform float glowAmount;
uniform vec4 frame;          // the kept part of the result
uniform vec2 size;           // of the whole result, in pixels of the full photo
uniform float vignette;
uniform float vignetteMiddle;
uniform float vignetteRoundness;
uniform float vignetteFeather;
uniform float vignetteHighlights;
uniform float grain;
uniform float grainCell;     // in pixels of the full photo
uniform float grainRoughness;
uniform float scale;         // pixels of this region for each pixel of the full photo

in vec2 place;
out vec4 color;

const vec3 weights = vec3(0.2126, 0.7152, 0.0722);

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

vec4 lookUp(float value) {
    float size = float(textureSize(table, 0).x);
    return texture(table, vec2((clamp(value, 0.0, 1.0) * (size - 1.0) + 0.5) / size, 0.5));
}

float brightnessAt(vec2 pixels) {
    return dot(plain(texture(photo, place + pixels / vec2(textureSize(photo, 0))).rgb), weights);
}

// What the pixel has more, or less, than its neighbours.
float sharpness(float middle) {
    float r = max(sharpenRadius, 0.5);
    float d = r * 0.7071;
    float left = brightnessAt(vec2(-r, 0.0));
    float right = brightnessAt(vec2(r, 0.0));
    float up = brightnessAt(vec2(0.0, -r));
    float down = brightnessAt(vec2(0.0, r));
    float corners = brightnessAt(vec2(-d, -d) * 2.0) + brightnessAt(vec2(d, -d) * 2.0)
        + brightnessAt(vec2(-d, d) * 2.0) + brightnessAt(vec2(d, d) * 2.0);
    float blurred = (middle + 0.607 * (left + right + up + down) + 0.135 * corners) / (1.0 + 4.0 * 0.607 + 4.0 * 0.135);
    float extra = middle - blurred;
    // Little detail leaves faint grain alone and keeps strong edges from getting rims.
    extra *= mix(smoothstep(0.0, 0.025, abs(extra)), 1.0, sharpenDetail);
    float limit = mix(0.05, 0.25, sharpenDetail);
    extra = clamp(extra, -limit, limit);
    float edge = length(vec2(right - left, down - up));
    float isEdge = smoothstep(sharpenMask * 0.04, sharpenMask * 0.2 + 1e-4, edge);
    // A radius too small to see at this size has no visible effect either.
    return extra * mix(1.0, isEdge, step(0.001, sharpenMask)) * min(sharpenRadius / 0.5, 1.0);
}

float dither(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))) - 0.5;
}

vec3 moveOf(ivec3 spot) {
    return texelFetch(recolor, ivec2(spot.r, spot.g + spot.b * textureSize(recolor, 0).x), 0).rgb;
}

// Between the four steps around a colour that form a tetrahedron, as in ColorCube.
vec3 recolored(vec3 value) {
    int last = textureSize(recolor, 0).x - 1;
    vec3 spot = clamp(value, 0.0, 1.0) * float(last);
    ivec3 here = min(ivec3(spot), ivec3(last - 1));
    vec3 part = spot - vec3(here);
    ivec3 second = part.r >= part.g
        ? (part.r >= part.b ? ivec3(1, 0, 0) : ivec3(0, 0, 1))
        : (part.g > part.b ? ivec3(0, 1, 0) : ivec3(0, 0, 1));
    float high = max(part.r, max(part.g, part.b));
    float low = min(part.r, min(part.g, part.b));
    float middle = part.r + part.g + part.b - high - low;
    // The third corner lacks only the direction with the smallest part.
    ivec3 third = part.b <= part.r && part.b <= part.g ? ivec3(1, 1, 0)
        : (part.g <= part.r ? ivec3(1, 0, 1) : ivec3(0, 1, 1));
    return value + moveOf(here) * (1.0 - high)
        + moveOf(here + second) * (high - middle)
        + moveOf(here + third) * (middle - low)
        + moveOf(here + 1) * low;
}

// As in Oklab: the first number is the brightness, the others are the colour.
vec2 hueOf(vec3 value) {
    vec3 light = toLight(value);
    vec3 cones = pow(max(vec3(
        dot(light, vec3(0.4122214708, 0.5363325363, 0.0514459929)),
        dot(light, vec3(0.2119034982, 0.6806995451, 0.1073969566)),
        dot(light, vec3(0.0883024619, 0.2817188376, 0.6299787005))), 0.0), vec3(1.0 / 3.0));
    return vec2(
        dot(cones, vec3(1.9779984951, -2.4285922050, 0.4505937099)),
        dot(cones, vec3(0.0259040371, 0.7827717662, -0.8086757660)));
}

// Takes the colour out of the rims that lenses leave along hard edges.
vec3 withoutRims(vec3 value) {
    vec2 hue = hueOf(value);
    float strength = length(hue);
    if (strength < 0.01) return value;
    // Purple is at 305 degrees and green at 145.
    vec2 towards = vec2(dot(hue, vec2(0.5736, -0.8192)), dot(hue, vec2(-0.8192, 0.5736))) / strength;
    vec2 belongs = smoothstep(1.0 - defringeReach, 1.0 - defringeReach * 0.6, towards) * defringe;
    float amount = max(belongs.x, belongs.y) * smoothstep(0.01, 0.04, strength);
    if (amount == 0.0) return value;
    float darkest = 1.0;
    float brightest = 0.0;
    for (int i = 0; i < 16; i++) {
        float angle = float(i) * 0.7854;
        float near = brightnessAt(vec2(cos(angle), sin(angle)) * defringeRadius * (i < 8 ? 1.0 : 0.5));
        darkest = min(darkest, near);
        brightest = max(brightest, near);
    }
    return mix(value, vec3(dot(value, weights)), amount * smoothstep(0.12, 0.35, brightest - darkest));
}

// 1 where the corners are changed fully.
float vignetteAt(vec2 spot) {
    vec2 at = abs((spot - frame.xy) / frame.zw - 0.5) * 2.0;
    vec2 shape = size * frame.zw;
    // From the shape of the picture to a circle that touches the same corners.
    at = mix(at, at * shape / length(shape) * 1.41421, max(vignetteRoundness, 0.0));
    // Towards a frame with round corners.
    float power = 2.0 + 6.0 * max(-vignetteRoundness, 0.0);
    float away = pow((pow(at.x, power) + pow(at.y, power)) / 2.0, 1.0 / power);
    float start = mix(0.25, 1.0, vignetteMiddle);
    float soft = mix(0.01, 0.6, vignetteFeather);
    return smoothstep(start - soft, start + soft, away);
}

float chance(ivec2 cell) {
    uvec2 mixed = uvec2(cell + 32768) * uvec2(1597334677u, 3812015801u);
    uint number = (mixed.x ^ mixed.y) * 1597334677u;
    number = (number ^ (number >> 15)) * 2246822519u;
    return float((number ^ (number >> 13)) & 65535u) / 65535.0;
}

// Grains of about one cell, from -1 to 1.
float grains(vec2 spot) {
    vec2 corner = floor(spot);
    vec2 part = spot - corner;
    part = part * part * (3.0 - 2.0 * part);
    ivec2 cell = ivec2(corner);
    float upper = mix(chance(cell), chance(cell + ivec2(1, 0)), part.x);
    float lower = mix(chance(cell + ivec2(0, 1)), chance(cell + 1), part.x);
    return 2.0 * mix(upper, lower, part.y) - 1.0;
}

// Grains smaller than a pixel would average out.
float grainAt(vec2 pixel) {
    // Turned both ways, so that no rows show and the two layers never line up.
    vec2 one = vec2(pixel.x * 0.88 + pixel.y * 0.475, pixel.y * 0.88 - pixel.x * 0.475);
    vec2 other = vec2(pixel.x * 0.81 - pixel.y * 0.587, pixel.y * 0.81 + pixel.x * 0.587);
    float fine = grains(one / grainCell) * min(grainCell * scale, 1.0);
    float coarse = grains(other / (grainCell * 2.1) + 71.0) * min(grainCell * 2.1 * scale, 1.0);
    return mix(fine, 0.8 * fine + 0.9 * coarse, grainRoughness);
}

void main() {
    vec4 original = texture(photo, place);
    vec3 value = original.rgb;
    if (defringe != vec2(0.0)) value = withoutRims(value);
    float brightness = dot(plain(value), weights);
    // The maps know the photo as it was, so it is compared with that and not with what masks made of it.
    float known = dot(plain(texture(before, place).rgb), weights);
    vec2 at = placeInPhoto(place).xy;
    vec4 around = texture(tones, at);
    vec4 closer = texture(details, at);
    float wide = around.x * known + around.y;

    if (dehaze > 0.0) {
        float air = clamp(closer.z * known + closer.w, 0.1, 1.0);
        value = max((value - haze) / mix(1.0, air, dehaze * 0.85) + haze, 0.0);
    } else if (dehaze < 0.0) {
        float air = clamp(closer.z * known + closer.w, 0.0, 1.0);
        value = mix(value, haze, -dehaze * mix(0.6, 0.3, air));
    }

    vec3 light = toLight(value);
    vec2 away = (at - 0.5) * vec2(shade.z, 1.0);
    float distance = dot(away, away) * 4.0 / (shade.z * shade.z + 1.0);
    light *= max(1.0 + (shade.x + shade.y * distance) * distance, 0.0);
    if (glowAmount > 0.0) light += min(texture(glow, at).rgb * glowAmount, 1.0) * max(1.0 - light, 0.0);
    light *= balance;
    light = gain * light * pow(1.0 + rollOff * light * light * light, vec3(-1.0 / 3.0));
    light *= lookUp(wide).a;
    value = toValue(light);

    // Local contrast is scaled along with the brightness, and rests in the brightest and darkest places.
    float middling = 1.0 - pow(abs(2.0 * clamp(wide, 0.0, 1.0) - 1.0), 4.0);
    float extra = clarity * (clarity > 0.0 ? 1.1 : 0.6) * middling * (known - around.z * known - around.w)
        + textureAmount * (textureAmount > 0.0 ? 1.3 : 0.8) * (known - closer.x * known - closer.y);
    value *= clamp(1.0 + extra / max(known, 0.06), 0.2, 4.0);

    // Masks leave the brightest light as it is for the whole photo to hold back.
    vec3 beyond = clamp(value - 1.0, 0.0, top - 1.0);
    vec3 curved = vec3(lookUp(value.r).r, lookUp(value.g).g, lookUp(value.b).b);
    if (curveSaturation != 0.0) {
        // The same change of brightness for all three would leave the colour as strong as it was.
        vec3 evenly = value * dot(curved, weights) / max(dot(value, weights), 0.001);
        curved = clamp(curved + curveSaturation * (curved - evenly), 0.0, 1.0);
    }
    value = curved;

    float grey = dot(value, weights);
    float high = max(value.r, max(value.g, value.b));
    float low = min(value.r, min(value.g, value.b));
    float strength = (high - low) / max(high, 0.001);
    // Vibrance leaves strong colours alone, and skin mostly.
    float skin = smoothstep(0.0, 0.15, value.r - value.g) * smoothstep(-0.02, 0.08, value.g - value.b);
    float lift = vibrance * (vibrance > 0.0 ? (1.0 - strength) * (1.0 - strength) * (1.0 - 0.6 * skin) * 1.5 : 0.7 * (1.0 - 0.5 * strength));
    value = grey + (value - grey) * max((1.0 + saturation) * (1.0 + lift), 0.0);
    if (recolors) value = recolored(clamp(value, 0.0, 1.0));

    value += beyond;
    if (sharpen > 0.0) value += 2.5 * sharpen * sharpness(brightness);

    vec2 spot = region.xy + place * region.zw;
    if (vignette != 0.0) {
        float amount = vignetteAt(spot);
        amount *= 1.0 - vignetteHighlights * smoothstep(0.55, 0.95, dot(value, weights));
        value = vignette < 0.0 ? value * (1.0 + 0.9 * vignette * amount) : mix(value, vec3(1.0), 0.9 * vignette * amount);
    }
    if (grain > 0.0) {
        float level = clamp(dot(value, weights), 0.0, 1.0);
        // Black and white hold no grain, and the middle shows it most.
        value += grain * 0.2 * grainAt(spot * size) * sqrt(max(4.0 * level * (1.0 - level), 0.0));
    }
    vec4 line = texture(mask, at);
    float part = clamp(dot(line.rgb, plain(texture(sharp, place).rgb)) + line.a, 0.0, 1.0);
    value = mix(texture(under, place).rgb, value, masked < 0.0 ? 1.0 : part * masked);
    value += dither(gl_FragCoord.xy + ditherStart) * ditherStep;
    color = vec4(clamp(value, 0.0, top), original.a);
}
