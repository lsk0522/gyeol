// Included in place of "#pragma placement". The same as Placement in the core module.
uniform mat3 placement;   // from the result to the photo, both 0 to 1
uniform vec2 lens;        // how much straight lines are bent, and the width of the photo divided by its height
uniform vec4 region;      // the part of the result to draw: left, top, width, height

// Where this pixel is in the photo. The third number is below 0 for what lies behind the viewer.
vec3 placeInPhoto(vec2 place) {
    vec3 seen = placement * vec3(region.xy + place * region.zw, 1.0);
    vec2 away = seen.xy / seen.z - 0.5;
    vec2 square = away * vec2(lens.y, 1.0);
    float distance = dot(square, square) * 4.0 / (lens.y * lens.y + 1.0);
    return vec3(0.5 + away * (1.0 + lens.x * distance), seen.z);
}
