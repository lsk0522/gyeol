#version 300 es
// Covers the whole target with two triangles. Pictures are kept with their top row first, like bitmaps.
uniform bool toScreen;
out highp vec2 place;

void main() {
    place = vec2(gl_VertexID & 1, gl_VertexID >> 1);
    vec2 corner = place * 2.0 - 1.0;
    gl_Position = vec4(corner.x, toScreen ? -corner.y : corner.y, 0.0, 1.0);
}
