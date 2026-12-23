#version 300 es
// Light, colour and detail. The order is that of a darkroom: air, light, tones, colour, sharpness.
precision highp float;

uniform sampler2D photo;   // the region after framing and noise reduction
uniform sampler2D tones;   // LocalMaps.tones and .details, lying over the whole photo
uniform sampler2D details;
uniform sampler2D table;   // ToneTable
uniform mat3 placement;
uniform vec4 region;

uniform vec3 haze;
uniform float dehaze;
uniform vec3 balance;      // what each colour of light is multiplied by
uniform float gain;        // Exposure
uniform float rollOff;
uniform float clarity;
uniform float textureAmount;
uniform float vibrance;
uniform float saturation;
uniform float sharpen;
uniform float sharpenRadius; // in pixels of this region
uniform float sharpenDetail;
uniform float sharpenMask;
uniform vec2 grainStart;   // where this region starts, so neighbouring regions share one dither pattern

in vec2 place;
out vec4 color;

const vec3 weights = vec3(0.2126, 0.7152, 0.0722);

vec3 toLight(vec3 value) {
    return mix(value / 12.92, pow((max(value, 0.0) + 0.055) / 1.055, vec3(2.4)), step(0.04045, value));
}

vec3 toValue(vec3 light) {
    return mix(light * 12.92, 1.055 * pow(max(light, 0.0), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, light));
}

vec4 lookUp(float value) {
    float size = float(textureSize(table, 0).x);
    return texture(table, vec2((clamp(value, 0.0, 1.0) * (size - 1.0) + 0.5) / size, 0.5));
}

float brightnessAt(vec2 pixels) {
    return dot(texture(photo, place + pixels / vec2(textureSize(photo, 0))).rgb, weights);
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

void main() {
    vec4 original = texture(photo, place);
    vec3 value = original.rgb;
    float brightness = dot(value, weights);
    vec2 at = (placement * vec3(region.xy + place * region.zw, 1.0)).xy;
    vec4 around = texture(tones, at);
    vec4 closer = texture(details, at);
    float wide = around.x * brightness + around.y;

    if (dehaze > 0.0) {
        float air = clamp(closer.z * brightness + closer.w, 0.1, 1.0);
        value = max((value - haze) / mix(1.0, air, dehaze * 0.85) + haze, 0.0);
    } else if (dehaze < 0.0) {
        float air = clamp(closer.z * brightness + closer.w, 0.0, 1.0);
        value = mix(value, haze, -dehaze * mix(0.6, 0.3, air));
    }

    vec3 light = toLight(value) * balance;
    light = gain * light * pow(1.0 + rollOff * light * light * light, vec3(-1.0 / 3.0));
    light *= lookUp(wide).a;
    value = toValue(light);

    // Local contrast is scaled along with the brightness, and rests in the brightest and darkest places.
    float middling = 1.0 - pow(abs(2.0 * clamp(wide, 0.0, 1.0) - 1.0), 4.0);
    float extra = clarity * (clarity > 0.0 ? 1.1 : 0.6) * middling * (brightness - around.z * brightness - around.w)
        + textureAmount * (textureAmount > 0.0 ? 1.3 : 0.8) * (brightness - closer.x * brightness - closer.y);
    value *= clamp(1.0 + extra / max(brightness, 0.06), 0.2, 4.0);

    value = vec3(lookUp(value.r).r, lookUp(value.g).g, lookUp(value.b).b);

    float grey = dot(value, weights);
    float high = max(value.r, max(value.g, value.b));
    float low = min(value.r, min(value.g, value.b));
    float strength = (high - low) / max(high, 0.001);
    // Vibrance leaves strong colours alone, and skin mostly.
    float skin = smoothstep(0.0, 0.15, value.r - value.g) * smoothstep(-0.02, 0.08, value.g - value.b);
    float lift = vibrance * (vibrance > 0.0 ? (1.0 - strength) * (1.0 - strength) * (1.0 - 0.6 * skin) * 1.5 : 0.7 * (1.0 - 0.5 * strength));
    value = grey + (value - grey) * max((1.0 + saturation) * (1.0 + lift), 0.0);

    if (sharpen > 0.0) value += 2.5 * sharpen * sharpness(brightness);
    value += dither(gl_FragCoord.xy + grainStart) / 255.0;
    color = vec4(clamp(value, 0.0, 1.0), original.a);
}
