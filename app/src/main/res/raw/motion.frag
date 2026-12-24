#version 300 es
// One picture of a video that moves over a photo, with near things moving against far ones.
precision highp float;

uniform sampler2D photo;
uniform sampler2D nearness;  // 0 far to 1 near, lying over the whole photo
uniform vec3 view;           // the middle of what is seen, and how much of the photo
uniform vec2 pixel;          // how much of the photo one pixel of the picture covers
uniform vec2 tilt;           // how far the nearest places move against the furthest ones
in vec2 place;
out vec4 color;

void main() {
    vec2 at = view.xy + (place - 0.5) * view.z;
    vec2 found = at;
    if (tilt != vec2(0.0)) {
        // Goes from the nearest layer back until something is there, so that near things cover far ones.
        float before = 1.0;
        float above = 0.0;
        for (int i = 0; i <= 24; i++) {
            float layer = 1.0 - float(i) / 24.0;
            vec2 spot = at - tilt * (layer - 0.5);
            float over = textureLod(nearness, spot, 0.0).r - layer;
            if (over >= 0.0) {
                // Between the last two layers, where the surface is crossed.
                float part = above < 0.0 ? over / (over - above) : 0.0;
                found = at - tilt * (mix(layer, before, part) - 0.5);
                break;
            }
            before = layer;
            above = over;
            found = spot;
        }
    }
    color = vec4(textureGrad(photo, found, vec2(pixel.x, 0.0), vec2(0.0, pixel.y)).rgb, 1.0);
}
