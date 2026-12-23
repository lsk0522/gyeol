#version 300 es
// One of several passes that average neighbours of a similar colour, each reaching twice as far as the one before
// (Dammertz and others, "Edge-avoiding A-Trous wavelet transform").
precision highp float;

uniform sampler2D photo;
uniform int reach;             // distance between the neighbours, in pixels
uniform float brightnessLimit; // differences well above this are detail, not noise
uniform float colorLimit;
uniform float colorEdge;       // how different the brightness of a neighbour may be before its colour is ignored
uniform float top;             // the brightest value in the photo
out vec4 color;

const mat3 toParts = mat3(0.2126, -0.1146, 0.5, 0.7152, -0.3854, -0.4542, 0.0722, 0.5, -0.0458);
const mat3 fromParts = mat3(1.0, 1.0, 1.0, 0.0, -0.1873, 1.8556, 1.5748, -0.4681, 0.0);

// Not a constant array: some graphics drivers put those where the uniforms are.
float weight(int steps) {
    return steps == 0 ? 0.375 : (steps == 1 ? 0.25 : 0.0625);
}

void main() {
    ivec2 here = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(photo, 0) - 1;
    vec4 original = texelFetch(photo, here, 0);
    vec3 middle = toParts * original.rgb;
    vec3 sum = vec3(0.0);
    vec3 total = vec3(0.0);
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            vec3 other = toParts * texelFetch(photo, clamp(here + ivec2(x, y) * reach, ivec2(0), last), 0).rgb;
            vec3 apart = other - middle;
            float near = weight(abs(x)) * weight(abs(y));
            float sameBrightness = exp(-apart.x * apart.x / (brightnessLimit * brightnessLimit));
            float sameColor = exp(-dot(apart.yz, apart.yz) / (colorLimit * colorLimit)
                - apart.x * apart.x / (colorEdge * colorEdge));
            vec3 share = near * vec3(sameBrightness, sameColor, sameColor);
            sum += share * other;
            total += share;
        }
    }
    color = vec4(clamp(fromParts * (sum / total), 0.0, top), original.a);
}
