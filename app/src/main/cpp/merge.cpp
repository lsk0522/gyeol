#include "merge.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <numeric>
#include <random>

namespace merge {
namespace {

using Matrix = std::array<double, 9>;
using Vector = std::array<double, 3>;

Matrix operator*(const Matrix &a, const Matrix &b) {
    Matrix c{};
    for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) c[i * 3 + j] += a[i * 3 + k] * b[k * 3 + j];
    return c;
}

Vector operator*(const Matrix &a, const Vector &v) {
    return {a[0] * v[0] + a[1] * v[1] + a[2] * v[2], a[3] * v[0] + a[4] * v[1] + a[5] * v[2], a[6] * v[0] + a[7] * v[1] + a[8] * v[2]};
}

Matrix turned(const Matrix &m) { return {m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]}; }

Matrix inverse(const Matrix &m) {
    double a = m[4] * m[8] - m[5] * m[7], b = m[5] * m[6] - m[3] * m[8], c = m[3] * m[7] - m[4] * m[6];
    double size = m[0] * a + m[1] * b + m[2] * c;
    Matrix r{a, m[2] * m[7] - m[1] * m[8], m[1] * m[5] - m[2] * m[4], b, m[0] * m[8] - m[2] * m[6], m[2] * m[3] - m[0] * m[5],
             c, m[1] * m[6] - m[0] * m[7], m[0] * m[4] - m[1] * m[3]};
    for (double &x : r) x /= size;
    return r;
}

const Matrix SAME{1, 0, 0, 0, 1, 0, 0, 0, 1};

/** Solves a x = b in place, for a square a. False when there is no single answer. */
bool solve(std::vector<double> &a, std::vector<double> &b) {
    int n = int(b.size());
    for (int i = 0; i < n; i++) {
        int best = i;
        for (int r = i + 1; r < n; r++) if (std::abs(a[r * n + i]) > std::abs(a[best * n + i])) best = r;
        if (std::abs(a[best * n + i]) < 1e-12) return false;
        if (best != i) {
            for (int c = 0; c < n; c++) std::swap(a[i * n + c], a[best * n + c]);
            std::swap(b[i], b[best]);
        }
        for (int r = i + 1; r < n; r++) {
            double f = a[r * n + i] / a[i * n + i];
            if (f == 0) continue;
            for (int c = i; c < n; c++) a[r * n + c] -= f * a[i * n + c];
            b[r] -= f * b[i];
        }
    }
    for (int i = n - 1; i >= 0; i--) {
        for (int c = i + 1; c < n; c++) b[i] -= a[i * n + c] * b[c];
        b[i] /= a[i * n + i];
    }
    return true;
}

float smooth(float from, float to, float x) {
    x = std::clamp((x - from) / (to - from), 0.f, 1.f);
    return x * x * (3 - 2 * x);
}

float brightness(const __fp16 *p) { return 0.2126f * float(p[0]) + 0.7152f * float(p[1]) + 0.0722f * float(p[2]); }

/** One number for each place. */
struct Plane {
    int width = 0, height = 0;
    std::vector<float> values;
    Plane() = default;
    Plane(int w, int h, float value = 0) : width(w), height(h), values(size_t(w) * h, value) {}
    float &at(int x, int y) { return values[size_t(y) * width + x]; }
    float at(int x, int y) const { return values[size_t(y) * width + x]; }
    /** Between the four nearest, where whole numbers are the middles. */
    float between(float x, float y) const {
        x = std::clamp(x, 0.f, float(width - 1));
        y = std::clamp(y, 0.f, float(height - 1));
        int l = std::min(int(x), width - 2 < 0 ? 0 : width - 2), t = std::min(int(y), height - 2 < 0 ? 0 : height - 2);
        int r = std::min(l + 1, width - 1), b = std::min(t + 1, height - 1);
        float u = x - l, v = y - t;
        return (at(l, t) * (1 - u) + at(r, t) * u) * (1 - v) + (at(l, b) * (1 - u) + at(r, b) * u) * v;
    }
};

void blur(Plane &plane, int radius, int rounds = 2) {
    if (radius < 1) return;
    std::vector<float> line(std::max(plane.width, plane.height));
    for (int round = 0; round < rounds; round++) {
        for (int y = 0; y < plane.height; y++) {
            float *row = &plane.at(0, y);
            float sum = 0;
            for (int x = -radius; x <= radius; x++) sum += row[std::clamp(x, 0, plane.width - 1)];
            for (int x = 0; x < plane.width; x++) {
                line[x] = sum / (2 * radius + 1);
                sum += row[std::min(x + radius + 1, plane.width - 1)] - row[std::max(x - radius, 0)];
            }
            std::copy_n(line.begin(), plane.width, row);
        }
        for (int x = 0; x < plane.width; x++) {
            float sum = 0;
            for (int y = -radius; y <= radius; y++) sum += plane.at(x, std::clamp(y, 0, plane.height - 1));
            for (int y = 0; y < plane.height; y++) {
                line[y] = sum / (2 * radius + 1);
                sum += plane.at(x, std::min(y + radius + 1, plane.height - 1)) - plane.at(x, std::max(y - radius, 0));
            }
            for (int y = 0; y < plane.height; y++) plane.at(x, y) = line[y];
        }
    }
}

/** The brightness of a photo, each number being the mean of [step] x [step] pixels. */
Plane small(const Photo &photo, int step) {
    Plane plane(std::max(photo.width / step, 1), std::max(photo.height / step, 1));
#pragma omp parallel for
    for (int y = 0; y < plane.height; y++) for (int x = 0; x < plane.width; x++) {
        float sum = 0;
        for (int v = 0; v < step; v++) {
            const __fp16 *p = photo.at(x * step, std::min(y * step + v, photo.height - 1));
            for (int u = 0; u < step; u++) sum += brightness(p + 3 * u);
        }
        plane.at(x, y) = sum / (step * step);
    }
    return plane;
}

/** The brightest colour of any pixel in each [step] x [step] pixels, where 1 is as much as the photo can hold. */
Plane peaks(const Photo &photo, int step) {
    Plane plane(std::max(photo.width / step, 1), std::max(photo.height / step, 1));
#pragma omp parallel for
    for (int y = 0; y < plane.height; y++) for (int x = 0; x < plane.width; x++) {
        float most = 0;
        for (int v = 0; v < step; v++) {
            const __fp16 *p = photo.at(x * step, std::min(y * step + v, photo.height - 1));
            for (int u = 0; u < 3 * step; u++) most = std::max(most, float(p[u]));
        }
        plane.at(x, y) = most / photo.white;
    }
    return plane;
}

// --- Places that can be found again in another photo ---

constexpr int DESCRIBED = 64;

struct Spot {
    /** In pixels of the full photo, where 0 is its left or upper edge. */
    float x, y;
    std::array<float, DESCRIBED> look;
};

constexpr int LOOKED_AT = 1100;

std::vector<Spot> spotsOf(const Photo &photo) {
    int step = std::max(1, (std::max(photo.width, photo.height) + LOOKED_AT / 2) / LOOKED_AT);
    Plane plane = small(photo, step);
    // Equal steps for equally much more light, so that dark and bright photos of the same place look alike.
    for (float &v : plane.values) v = std::log2(std::max(v, 0.f) + 0.004f);
    blur(plane, 1, 1);
    int w = plane.width, h = plane.height;
    Plane xx(w, h), yy(w, h), xy(w, h);
#pragma omp parallel for
    for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
        float dx = plane.at(x + 1, y) - plane.at(x - 1, y), dy = plane.at(x, y + 1) - plane.at(x, y - 1);
        xx.at(x, y) = dx * dx;
        yy.at(x, y) = dy * dy;
        xy.at(x, y) = dx * dy;
    }
    blur(xx, 1);
    blur(yy, 1);
    blur(xy, 1);
    Plane corner(w, h);
    for (size_t i = 0; i < corner.values.size(); i++) {
        float a = xx.values[i], b = yy.values[i], c = xy.values[i];
        // The weaker of the two directions: a line alone could slide.
        corner.values[i] = (a + b) / 2 - std::sqrt((a - b) * (a - b) / 4 + c * c);
    }
    Plane soft = plane;
    blur(soft, 1);
    // The best few of each cell, so that they come from all over the photo.
    constexpr int CELLS = 18, EACH = 6, RIM = 15;
    struct Found { float strength; int x, y; };
    std::vector<Spot> spots;
    for (int row = 0; row < CELLS; row++) for (int column = 0; column < CELLS; column++) {
        std::vector<Found> found;
        for (int y = std::max(RIM, h * row / CELLS); y < std::min(h - RIM, h * (row + 1) / CELLS); y++) {
            for (int x = std::max(RIM, w * column / CELLS); x < std::min(w - RIM, w * (column + 1) / CELLS); x++) {
                float v = corner.at(x, y);
                if (v < 2e-5f) continue;
                bool best = true;
                for (int j = -2; j <= 2 && best; j++) for (int i = -2; i <= 2; i++) {
                    if (corner.at(x + i, y + j) > v) { best = false; break; }
                }
                if (best) found.push_back({v, x, y});
            }
        }
        std::sort(found.begin(), found.end(), [](const Found &a, const Found &b) { return a.strength > b.strength; });
        if (found.size() > EACH) found.resize(EACH);
        for (const Found &f : found) {
            // Between the pixels, where a curve through the neighbours is highest.
            auto peak = [](float before, float here, float after) {
                float bend = before - 2 * here + after;
                return bend < 0 ? std::clamp((before - after) / (2 * bend), -0.5f, 0.5f) : 0.f;
            };
            float x = f.x + peak(corner.at(f.x - 1, f.y), f.strength, corner.at(f.x + 1, f.y));
            float y = f.y + peak(corner.at(f.x, f.y - 1), f.strength, corner.at(f.x, f.y + 1));
            Spot spot{(x + 0.5f) * step, (y + 0.5f) * step, {}};
            float mean = 0;
            for (int i = 0; i < DESCRIBED; i++) {
                spot.look[i] = soft.between(x + (i % 8 - 3.5f) * 3, y + (i / 8 - 3.5f) * 3);
                mean += spot.look[i] / DESCRIBED;
            }
            float size = 0;
            for (float &v : spot.look) { v -= mean; size += v * v; }
            if (size < 0.05f) continue;
            for (float &v : spot.look) v /= std::sqrt(size);
            spots.push_back(spot);
        }
    }
    return spots;
}

struct Pair { float ax, ay, bx, by; };

std::vector<Pair> pairsOf(const std::vector<Spot> &a, const std::vector<Spot> &b) {
    struct Best { int index = -1; float first = -2, second = -2; };
    std::vector<Best> forA(a.size()), forB(b.size());
    std::vector<float> alike(a.size() * b.size());
#pragma omp parallel for
    for (int i = 0; i < int(a.size()); i++) for (size_t j = 0; j < b.size(); j++) {
        float sum = 0;
        for (int k = 0; k < DESCRIBED; k++) sum += a[i].look[k] * b[j].look[k];
        alike[i * b.size() + j] = sum;
    }
    for (size_t i = 0; i < a.size(); i++) for (size_t j = 0; j < b.size(); j++) {
        float v = alike[i * b.size() + j];
        auto offer = [v](Best &best, int index) {
            if (v > best.first) { best.second = best.first; best.first = v; best.index = index; }
            else if (v > best.second) best.second = v;
        };
        offer(forA[i], int(j));
        offer(forB[j], int(i));
    }
    std::vector<Pair> pairs;
    for (size_t i = 0; i < a.size(); i++) {
        const Best &best = forA[i];
        if (best.index < 0 || forB[best.index].index != int(i) || best.first < 0.8f) continue;
        // Something that looks like this twice says nothing.
        if ((1 - best.first) > 0.7f * (1 - best.second)) continue;
        pairs.push_back({a[i].x, a[i].y, b[best.index].x, b[best.index].y});
    }
    return pairs;
}

/** The plane that takes a to b, going by the [chosen] pairs. */
bool planeThrough(const std::vector<Pair> &pairs, const std::vector<int> &chosen, double scale, Matrix &m) {
    std::vector<double> a(64), b(8);
    for (int index : chosen) {
        const Pair &p = pairs[index];
        double x = p.ax / scale, y = p.ay / scale, u = p.bx / scale, v = p.by / scale;
        double rows[2][9] = {{x, y, 1, 0, 0, 0, -u * x, -u * y, u}, {0, 0, 0, x, y, 1, -v * x, -v * y, v}};
        for (auto &row : rows) for (int i = 0; i < 8; i++) {
            for (int j = 0; j < 8; j++) a[i * 8 + j] += row[i] * row[j];
            b[i] += row[i] * row[8];
        }
    }
    if (!solve(a, b)) return false;
    m = {b[0], b[1], b[2] * scale, b[3], b[4], b[5] * scale, b[6] / scale, b[7] / scale, 1};
    return true;
}

double miss(const Matrix &m, const Pair &p) {
    Vector v = m * Vector{p.ax, p.ay, 1};
    if (v[2] < 1e-6) return 1e9;
    return std::hypot(v[0] / v[2] - p.bx, v[1] / v[2] - p.by);
}

/** Finds the plane that most pairs agree on, and leaves only those in [pairs]. */
bool agree(std::vector<Pair> &pairs, double scale, Matrix &best) {
    constexpr int ENOUGH = 14;
    if (pairs.size() < ENOUGH) return false;
    double near = scale * 0.004;
    std::mt19937 random(7);
    std::vector<int> most;
    for (int round = 0; round < 3000; round++) {
        std::vector<int> four(4);
        for (int &i : four) i = int(random() % pairs.size());
        if (four[0] == four[1] || four[0] == four[2] || four[0] == four[3] || four[1] == four[2] || four[1] == four[3] || four[2] == four[3]) continue;
        Matrix m;
        if (!planeThrough(pairs, four, scale, m)) continue;
        std::vector<int> in;
        for (size_t i = 0; i < pairs.size(); i++) if (miss(m, pairs[i]) < near) in.push_back(int(i));
        if (in.size() > most.size()) { most = in; best = m; }
    }
    if (most.size() < ENOUGH || most.size() < 6 + 0.2 * pairs.size()) return false;
    for (int round = 0; round < 4; round++) {
        if (!planeThrough(pairs, most, scale, best)) return false;
        double limit = round < 2 ? near : near * 0.5;
        most.clear();
        for (size_t i = 0; i < pairs.size(); i++) if (miss(best, pairs[i]) < limit) most.push_back(int(i));
        if (most.size() < 10) return false;
    }
    std::vector<Pair> kept;
    for (int i : most) kept.push_back(pairs[i]);
    pairs = kept;
    return true;
}

/** The light at a place between pixels, as sharp as it can be. False outside of the photo. */
bool sample(const Photo &photo, float x, float y, float *out) {
    x -= 0.5f;
    y -= 0.5f;
    if (!(x > -0.5f && y > -0.5f && x < photo.width - 0.5f && y < photo.height - 0.5f)) return false;
    int left = int(std::floor(x)), top = int(std::floor(y));
    auto weights = [](float t, float *w) {
        w[0] = t * (-0.5f + t * (1 - 0.5f * t));
        w[1] = 1 + t * t * (-2.5f + 1.5f * t);
        w[2] = t * (0.5f + t * (2 - 1.5f * t));
        w[3] = t * t * (-0.5f + 0.5f * t);
    };
    float across[4], down[4];
    weights(x - left, across);
    weights(y - top, down);
    float sum[3] = {0, 0, 0}, low[3] = {1e9f, 1e9f, 1e9f}, high[3] = {0, 0, 0};
    bool inside = left >= 1 && left < photo.width - 2;
    for (int j = 0; j < 4; j++) {
        const __fp16 *row = photo.at(0, std::clamp(top + j - 1, 0, photo.height - 1));
        float line[3] = {0, 0, 0};
        for (int i = 0; i < 4; i++) {
            const __fp16 *p = row + 3 * (inside ? left + i - 1 : std::clamp(left + i - 1, 0, photo.width - 1));
            for (int c = 0; c < 3; c++) {
                float v = float(p[c]);
                line[c] += across[i] * v;
                if (i == 1 || i == 2) if (j == 1 || j == 2) { low[c] = std::min(low[c], v); high[c] = std::max(high[c], v); }
            }
        }
        for (int c = 0; c < 3; c++) sum[c] += down[j] * line[c];
    }
    // Without rims around bright lights.
    for (int c = 0; c < 3; c++) out[c] = std::clamp(sum[c], low[c], high[c]);
    return true;
}

/** How a photo's brightness has to be multiplied to match another one, by how bright it is. */
struct Curve {
    static constexpr int STEPS = 48;
    std::array<float, STEPS> stops{};
    static float place(float light) { return std::clamp((std::log2(light + 1e-5f) + 11) * (STEPS - 1) / 15.f, 0.f, STEPS - 1.001f); }
    float operator()(float light) const {
        float at = place(light);
        int i = int(at);
        return std::exp2(stops[i] + (stops[i + 1] - stops[i]) * (at - i));
    }
};

/** A small copy of a photo. [peaks] tells where some of it was too bright. */
struct Sight {
    Plane light, peaks;
    float white;
};

/** What [seenB] has to become to look like [seenA], measured where both saw well. */
Curve compare(const Sight &seenA, const Sight &seenB, const Matrix &toB) {
    const Plane &a = seenA.light, &b = seenB.light;
    std::array<std::vector<float>, Curve::STEPS> found;
    std::array<size_t, Curve::STEPS> lost{};
    std::vector<float> all;
    for (int y = 0; y < a.height; y += 1) for (int x = 0; x < a.width; x += 1) {
        Vector v = toB * Vector{x + 0.5, y + 0.5, 1};
        float u = float(v[0] / v[2] - 0.5), w = float(v[1] / v[2] - 0.5);
        if (u < 0 || w < 0 || u > b.width - 1 || w > b.height - 1) continue;
        float one = a.at(x, y), two = b.between(u, w);
        if (one < 0.002f || two < 0.002f || two > seenB.white * 0.7f || seenB.peaks.between(u, w) > 0.9f) continue;
        if (one > seenA.white * 0.7f || seenA.peaks.at(x, y) > 0.9f) { lost[int(Curve::place(two))]++; continue; }
        float apart = std::log2(one / two);
        found[int(Curve::place(two))].push_back(apart);
        all.push_back(apart);
    }
    auto middle = [](std::vector<float> &v) {
        std::nth_element(v.begin(), v.begin() + v.size() / 2, v.end());
        return v[v.size() / 2];
    };
    Curve curve;
    float usual = all.size() > 50 ? middle(all) : 0;
    std::array<float, Curve::STEPS> known;
    int first = -1, last = -1;
    for (int i = 0; i < Curve::STEPS; i++) {
        known[i] = NAN;
        // Where many were too bright, the few that were not are the dimmer ones, and would make all highlights too dim.
        if (found[i].size() < 60 || lost[i] * 10 > found[i].size()) continue;
        known[i] = std::clamp(middle(found[i]), usual - 1.5f, usual + 1.5f);
        if (first < 0) first = i;
        last = i;
    }
    for (int i = 0; i < Curve::STEPS; i++) {
        if (first < 0) { curve.stops[i] = usual; continue; }
        if (i <= first) { curve.stops[i] = known[first]; continue; }
        if (i >= last) { curve.stops[i] = known[last]; continue; }
        if (!std::isnan(known[i])) { curve.stops[i] = known[i]; continue; }
        int l = i, r = i;
        while (std::isnan(known[l])) l--;
        while (std::isnan(known[r])) r++;
        curve.stops[i] = known[l] + (known[r] - known[l]) * (i - l) / (r - l);
    }
    for (int round = 0; round < 3; round++) {
        auto old = curve.stops;
        for (int i = 0; i < Curve::STEPS; i++) {
            curve.stops[i] = (old[std::max(i - 1, 0)] + 2 * old[i] + old[std::min(i + 1, Curve::STEPS - 1)]) / 4;
        }
    }
    return curve;
}

Matrix scaled(const Matrix &m, double from, double to) {
    // For pictures that are smaller by these factors.
    Matrix r = m;
    r[0] *= from / to; r[1] *= from / to; r[2] *= 1 / to;
    r[3] *= from / to; r[4] *= from / to; r[5] *= 1 / to;
    r[6] *= from; r[7] *= from;
    return r;
}

}  // namespace

bool Work::hdr(std::vector<Photo> &photos, bool aligns, int cleans, Result &result) {
    int count = int(photos.size());
    // The one in the middle decides how bright the result is and where everything stands.
    constexpr int STEP = 8;
    std::vector<Plane> planes;
    std::vector<Sight> sights;
    std::vector<float> middle(count);
    for (int i = 0; i < count; i++) {
        planes.push_back(small(photos[i], STEP));
        sights.push_back({planes[i], peaks(photos[i], STEP), photos[i].white});
        std::vector<float> all = planes[i].values;
        std::nth_element(all.begin(), all.begin() + all.size() / 2, all.end());
        middle[i] = all[all.size() / 2];
    }
    std::vector<int> order(count);
    std::iota(order.begin(), order.end(), 0);
    std::sort(order.begin(), order.end(), [&](int a, int b) { return middle[a] < middle[b]; });
    int main = order[count / 2];
    const Photo &base = photos[main];
    progress = 0.05f;

    std::vector<Matrix> places(count, SAME);
    std::vector<bool> fits(count, true);
    if (aligns) {
        std::vector<std::vector<Spot>> spots(count);
        for (int i = 0; i < count; i++) {
            if (stop()) return false;
            spots[i] = spotsOf(photos[i]);
            progress = 0.05f + 0.25f * (i + 1) / count;
        }
        // A photo that shares little with the middle one may share more with its neighbour in brightness.
        std::vector<bool> known(count, false);
        known[main] = true;
        for (int round = 0; round < count; round++) for (int at = 0; at < count; at++) {
            int i = order[at];
            if (known[i]) continue;
            for (int j : order) {
                if (!known[j] || (j != main && round == 0)) continue;
                auto pairs = pairsOf(spots[j], spots[i]);
                Matrix m;
                if (!agree(pairs, std::max(base.width, base.height), m)) continue;
                places[i] = m * places[j];
                known[i] = true;
                break;
            }
        }
        for (int i = 0; i < count; i++) {
            if (known[i]) continue;
            // Held still, there is nothing to find. Then both show the same at the same place.
            Curve curve = compare(sights[main], sights[i], SAME);
            double sum = 0;
            int seen = 0;
            for (size_t p = 0; p < planes[i].values.size() && p < planes[main].values.size(); p++) {
                float a = planes[main].values[p], b = planes[i].values[p];
                if (a > base.white * 0.7f || b > photos[i].white * 0.7f || a < 0.002f || b < 0.002f) continue;
                sum += std::abs(std::log2(a / (b * curve(b))));
                seen++;
            }
            fits[i] = photos[i].width == base.width && photos[i].height == base.height && seen > 100 && sum / seen < 0.25;
        }
    }
    int used = int(std::count(fits.begin(), fits.end(), true));
    if (used < 2) { problem = Problem::NO_MATCH; return false; }
    progress = 0.35f;
    if (stop()) return false;

    std::vector<Curve> curves(count);
    std::vector<Plane> trust(count);
    std::vector<float> longer(count, 1);
    for (int i = 0; i < count; i++) {
        if (!fits[i] || i == main) continue;
        Matrix here = scaled(places[i], STEP, STEP);
        curves[i] = compare(sights[main], sights[i], here);
        longer[i] = 1 / curves[i](0.1f);
        if (cleans == 0) continue;
        // Where it still differs from the middle one, something has moved.
        float most = cleans == 1 ? 1.1f : cleans == 2 ? 0.7f : 0.45f;
        Plane moved(planes[main].width, planes[main].height);
        for (int y = 0; y < moved.height; y++) for (int x = 0; x < moved.width; x++) {
            Vector v = here * Vector{x + 0.5, y + 0.5, 1};
            float two = planes[i].between(float(v[0] / v[2] - 0.5), float(v[1] / v[2] - 0.5));
            float one = planes[main].at(x, y);
            bool blind = two > photos[i].white * 0.85f;
            two *= curves[i](two);
            float apart;
            if (one > base.white * 0.85f) apart = blind ? 0 : std::max(0.f, std::log2(base.white * 0.7f / (two + 0.004f)));
            else if (blind) apart = std::max(0.f, std::log2(two / (one + 0.004f)) - 0.5f);
            else apart = std::abs(std::log2((two + 0.006f) / (one + 0.006f)));
            moved.at(x, y) = smooth(most * 0.5f, most, apart);
        }
        // Not single pixels, and a little more than what was seen.
        blur(moved, 1);
        for (float &v : moved.values) v = smooth(0.25f, 0.5f, v);
        blur(moved, 2);
        for (float &v : moved.values) v = 1 - std::min(1.f, v * 2.5f);
        trust[i] = std::move(moved);
    }
    progress = 0.45f;

    int darkest = main, brightest = main;
    for (int i = 0; i < count; i++) {
        if (!fits[i]) continue;
        if (longer[i] < longer[darkest]) darkest = i;
        if (longer[i] > longer[brightest]) brightest = i;
    }
    // Only what all photos show, or the rim would lack the light of some.
    int left = 0, top = 0, right = base.width, bottom = base.height;
    auto seenByAll = [&](double x, double y) {
        for (int i = 0; i < count; i++) {
            if (!fits[i] || i == main) continue;
            Vector v = places[i] * Vector{x, y, 1};
            double u = v[0] / v[2], w = v[1] / v[2];
            if (v[2] <= 0 || u < 0 || w < 0 || u > photos[i].width || w > photos[i].height) return false;
        }
        return true;
    };
    for (int round = 0; round < 400; round++) {
        // Each side moves in while anything along it is missing, but never far: then the photos do not belong together.
        int step = std::max(1, std::max(base.width, base.height) / 1000);
        auto missing = [&](double x1, double y1, double x2, double y2) {
            int lost = 0;
            for (int i = 0; i <= 16; i++) lost += !seenByAll(x1 + (x2 - x1) * i / 16, y1 + (y2 - y1) * i / 16);
            return lost;
        };
        int lost[4] = {missing(left, top, left, bottom), missing(right, top, right, bottom), missing(left, top, right, top), missing(left, bottom, right, bottom)};
        int worst = int(std::max_element(lost, lost + 4) - lost);
        if (lost[worst] == 0) break;
        if (worst == 0) left += step;
        if (worst == 1) right -= step;
        if (worst == 2) top += step;
        if (worst == 3) bottom -= step;
        if (right - left < base.width * 0.6 || bottom - top < base.height * 0.6) { problem = Problem::NO_MATCH; return false; }
    }
    Photo &made = result.photo;
    made.width = right - left;
    made.height = bottom - top;
    made.light.resize(size_t(made.width) * made.height * 3);
    std::atomic<int> rows{0};
#pragma omp parallel for schedule(dynamic, 16)
    for (int row = 0; row < made.height; row++) {
        if (stopped) continue;
        __fp16 *to = made.light.data() + size_t(row) * made.width * 3;
        int y = row + top;
        for (int x = left; x < right; x++, to += 3) {
            float sum[3] = {0, 0, 0}, whole = 0;
            const __fp16 *own = base.at(x, y);
            for (int i = 0; i < count; i++) {
                if (!fits[i]) continue;
                float p[3];
                if (i == main) {
                    for (int c = 0; c < 3; c++) p[c] = float(own[c]);
                } else {
                    const Matrix &m = places[i];
                    double u = x + 0.5, v = y + 0.5, z = m[6] * u + m[7] * v + m[8];
                    if (!sample(photos[i], float((m[0] * u + m[1] * v + m[2]) / z), float((m[3] * u + m[4] * v + m[5]) / z), p)) continue;
                }
                float high = std::max({p[0], p[1], p[2]}) / photos[i].white;
                // Longer exposures have less noise, until they are too bright.
                float weight = longer[i];
                if (i != darkest) weight *= 1 - smooth(0.6f, 0.92f, high);
                if (i != brightest) weight *= 0.02f + 0.98f * smooth(0.002f, 0.03f, high);
                if (i != main && trust[i].width) weight *= trust[i].between((x + 0.5f) / STEP - 0.5f, (y + 0.5f) / STEP - 0.5f);
                if (i == main) weight += 1e-4f;
                float gain = 1;
                if (i != main) {
                    float light = 0.2126f * p[0] + 0.7152f * p[1] + 0.0722f * p[2];
                    gain = curves[i](std::max(light, 0.f));
                }
                for (int c = 0; c < 3; c++) sum[c] += weight * gain * p[c];
                whole += weight;
            }
            for (int c = 0; c < 3; c++) to[c] = __fp16(sum[c] / whole);
        }
        progress = 0.45f + 0.5f * float(++rows) / made.height;
    }
    if (stop()) return false;

    // All but the very brightest points count.
    std::vector<int> often(512);
    for (size_t i = 0; i < made.light.size(); i += 3) {
        float high = std::max({float(made.light[i]), float(made.light[i + 1]), float(made.light[i + 2])});
        often[std::clamp(int((std::log2(std::max(high, 1e-4f)) + 1) * 64), 0, 511)]++;
    }
    size_t few = made.light.size() / 3 / 2000;
    int highest = 511;
    for (size_t seen = 0; highest > 0; highest--) if ((seen += often[highest]) > few) break;
    result.headroom = std::clamp(std::exp2((highest + 1) / 64.f - 1), 1.f, 32.f);
    result.used = used;
    progress = 1;
    return true;
}

// --- Wide photos ---

namespace {

struct Camera {
    double focal = 1;
    /** From the world to what this camera sees. */
    Matrix turn = SAME;
};

Matrix rotation(const Vector &r) {
    double angle = std::sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
    if (angle < 1e-12) return SAME;
    double x = r[0] / angle, y = r[1] / angle, z = r[2] / angle, c = std::cos(angle), s = std::sin(angle), d = 1 - c;
    return {c + x * x * d, x * y * d - z * s, x * z * d + y * s, y * x * d + z * s, c + y * y * d, y * z * d - x * s,
            z * x * d - y * s, z * y * d + x * s, c + z * z * d};
}

/** The nearest matrix that only turns. */
Matrix onlyTurn(Matrix m) {
    double size = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6]);
    double scale = std::cbrt(size);
    for (double &v : m) v /= scale;
    for (int round = 0; round < 30; round++) {
        Matrix other = turned(inverse(m));
        for (int i = 0; i < 9; i++) m[i] = (m[i] + other[i]) / 2;
    }
    return m;
}

struct Link { int a, b; std::vector<Pair> pairs; Matrix plane; };

Matrix lens(double focal, const Photo &photo) { return {focal, 0, photo.width / 2.0, 0, focal, photo.height / 2.0, 0, 0, 1}; }

/** Turns all cameras a little until the pairs fit best. */
void adjust(std::vector<Camera> &cameras, const std::vector<bool> &used, const std::vector<Photo> &photos,
            const std::vector<Link> &links, int fixed) {
    int count = int(cameras.size());
    std::vector<int> place(count, -1);
    int size = 1;
    for (int i = 0; i < count; i++) if (used[i] && i != fixed) { place[i] = size; size += 3; }
    struct Seen { int a, b; Pair pair; };
    std::vector<Seen> seen;
    for (const Link &link : links) {
        if (!used[link.a] || !used[link.b]) continue;
        size_t step = std::max<size_t>(1, link.pairs.size() / 80);
        for (size_t i = 0; i < link.pairs.size(); i += step) seen.push_back({link.a, link.b, link.pairs[i]});
    }
    double scale = std::max(photos[0].width, photos[0].height);
    auto misses = [&](const std::vector<Camera> &all, std::vector<double> &out) {
        out.resize(seen.size() * 2);
        double sum = 0;
        for (size_t i = 0; i < seen.size(); i++) {
            const Seen &s = seen[i];
            const Camera &a = all[s.a], &b = all[s.b];
            Vector ray{(s.pair.ax - photos[s.a].width / 2.0) / a.focal, (s.pair.ay - photos[s.a].height / 2.0) / a.focal, 1};
            Vector v = b.turn * (turned(a.turn) * ray);
            double z = std::max(v[2], 1e-3);
            double dx = (v[0] / z * b.focal + photos[s.b].width / 2.0 - s.pair.bx) / scale;
            double dy = (v[1] / z * b.focal + photos[s.b].height / 2.0 - s.pair.by) / scale;
            // Single pairs that are far off do not get to pull.
            double weight = 1 / std::sqrt(1 + (dx * dx + dy * dy) / (0.003 * 0.003));
            out[2 * i] = dx * weight;
            out[2 * i + 1] = dy * weight;
            sum += out[2 * i] * out[2 * i] + out[2 * i + 1] * out[2 * i + 1];
        }
        return sum;
    };
    auto moved = [&](const std::vector<double> &by) {
        std::vector<Camera> all = cameras;
        for (int i = 0; i < count; i++) {
            all[i].focal *= std::exp(by[0]);
            if (place[i] >= 0) all[i].turn = rotation({by[place[i]], by[place[i] + 1], by[place[i] + 2]}) * all[i].turn;
        }
        return all;
    };
    std::vector<double> now;
    double error = misses(cameras, now), damping = 1e-3;
    for (int round = 0; round < 40; round++) {
        std::vector<std::vector<double>> slopes(size);
        for (int k = 0; k < size; k++) {
            std::vector<double> by(size);
            by[k] = 1e-6;
            misses(moved(by), slopes[k]);
            for (size_t i = 0; i < now.size(); i++) slopes[k][i] = (slopes[k][i] - now[i]) / 1e-6;
        }
        std::vector<double> a(size * size), b(size);
        for (int i = 0; i < size; i++) {
            for (int j = i; j < size; j++) a[i * size + j] = a[j * size + i] = std::inner_product(slopes[i].begin(), slopes[i].end(), slopes[j].begin(), 0.0);
            b[i] = -std::inner_product(slopes[i].begin(), slopes[i].end(), now.begin(), 0.0);
        }
        // The focal length is known roughly, and a narrow view says little about it.
        a[0] += 1e-4 * seen.size();
        bool better = false;
        for (int attempt = 0; attempt < 6 && !better; attempt++) {
            auto left = a;
            auto right = b;
            for (int i = 0; i < size; i++) left[i * size + i] *= 1 + damping;
            if (!solve(left, right)) { damping *= 10; continue; }
            auto next = moved(right);
            std::vector<double> after;
            double sum = misses(next, after);
            if (sum < error) {
                better = true;
                bool done = error - sum < 1e-7 * error;
                cameras = next;
                now = after;
                error = sum;
                damping = std::max(damping / 10, 1e-9);
                if (done) return;
            } else {
                damping *= 10;
            }
        }
        if (!better) return;
    }
}

/** The way that is up in most photos, because people hold cameras level. */
void straighten(std::vector<Camera> &cameras, const std::vector<bool> &used) {
    Matrix sum{};
    Vector ahead{}, down{};
    for (size_t i = 0; i < cameras.size(); i++) {
        if (!used[i]) continue;
        const Matrix &m = cameras[i].turn;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) sum[r * 3 + c] += m[r] * m[c];
        for (int k = 0; k < 3; k++) { ahead[k] += m[6 + k]; down[k] += m[3 + k]; }
    }
    // The direction with the least of all sideways axes, by taking the inverse again and again.
    for (int i = 0; i < 3; i++) sum[i * 4] += 1e-6;
    Matrix back = inverse(sum);
    Vector up = down;
    for (int round = 0; round < 200; round++) {
        up = back * up;
        double size = std::sqrt(up[0] * up[0] + up[1] * up[1] + up[2] * up[2]);
        for (double &v : up) v /= size;
    }
    auto times = [](const Vector &a, const Vector &b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; };
    auto across = [](const Vector &a, const Vector &b) {
        return Vector{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    };
    auto unit = [&](Vector v) {
        double size = std::sqrt(times(v, v));
        for (double &x : v) x /= size;
        return v;
    };
    if (times(up, down) < 0) for (double &v : up) v = -v;
    Vector mean = unit(down);
    // One photo above the other leaves the sideways axes alike, and then this says nothing.
    if (times(up, mean) < 0.9) up = mean;
    Vector side = unit(across(up, ahead));
    Vector front = across(side, up);
    Matrix world{side[0], side[1], side[2], up[0], up[1], up[2], front[0], front[1], front[2]};
    for (Camera &camera : cameras) camera.turn = camera.turn * turned(world);
}

/** From a place on the paper to a direction in the world, and back. All in units of the focal length. */
struct Paper {
    Shape shape;
    Vector direction(double x, double y) const {
        switch (shape) {
            case Shape::ROUND: return {std::sin(x) * std::cos(y), std::sin(y), std::cos(x) * std::cos(y)};
            case Shape::CYLINDER: return {std::sin(x), y, std::cos(x)};
            default: return {x, y, 1};
        }
    }
    bool place(const Vector &d, double &x, double &y) const {
        if (shape == Shape::FLAT) {
            if (d[2] < 0.2 * std::sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])) return false;
            x = d[0] / d[2];
            y = d[1] / d[2];
            return true;
        }
        double flat = std::hypot(d[0], d[2]);
        x = std::atan2(d[0], d[2]);
        y = shape == Shape::ROUND ? std::atan2(d[1], flat) : d[1] / std::max(flat, 1e-3);
        return shape == Shape::ROUND || std::abs(y) < 3;
    }
};

/** The largest rectangle in which everything is [covered]. */
std::array<int, 4> insideOf(const std::vector<uint8_t> &covered, int width, int height) {
    std::array<int, 4> best{0, 0, 0, 0};
    std::vector<int> high(width + 1);
    int64_t most = 0;
    for (int y = 0; y < height; y++) {
        std::vector<int> open;
        for (int x = 0; x <= width; x++) {
            high[x] = x < width && covered[size_t(y) * width + x] ? high[x] + 1 : 0;
            while (!open.empty() && high[open.back()] >= high[x]) {
                int h = high[open.back()];
                open.pop_back();
                int from = open.empty() ? 0 : open.back() + 1;
                if (int64_t(h) * (x - from) > most) {
                    most = int64_t(h) * (x - from);
                    best = {from, y - h + 1, x, y + 1};
                }
            }
            open.push_back(x);
        }
    }
    return best;
}

float toRoot(float light) { return std::sqrt(std::max(light, 0.f)); }

}  // namespace

bool Work::panorama(std::vector<Photo> &photos, Shape shape, bool crops, int64_t mostPixels, Result &result) {
    int count = int(photos.size());
    std::vector<std::vector<Spot>> spots(count);
    for (int i = 0; i < count; i++) {
        if (stop()) return false;
        spots[i] = spotsOf(photos[i]);
        progress = 0.2f * (i + 1) / count;
    }
    std::vector<Link> links;
    double scale = std::max(photos[0].width, photos[0].height);
    for (int a = 0; a < count; a++) for (int b = a + 1; b < count; b++) {
        if (stop()) return false;
        Link link{a, b, pairsOf(spots[a], spots[b]), SAME};
        if (agree(link.pairs, scale, link.plane)) links.push_back(std::move(link));
        progress = 0.2f + 0.15f * (a * count + b) / (count * count);
    }
    if (links.empty()) { problem = Problem::NO_MATCH; return false; }

    // Grows from the photo with the most in common with others, along the strongest links.
    std::vector<double> shared(count);
    for (const Link &link : links) { shared[link.a] += double(link.pairs.size()); shared[link.b] += double(link.pairs.size()); }
    int first = int(std::max_element(shared.begin(), shared.end()) - shared.begin());
    std::vector<Camera> cameras(count);
    for (int i = 0; i < count; i++) {
        // A phone's usual lens, when nothing is known.
        cameras[i].focal = photos[i].focal > 0 ? photos[i].focal : 0.75 * std::max(photos[i].width, photos[i].height);
    }
    std::vector<bool> used(count, false);
    used[first] = true;
    for (;;) {
        const Link *best = nullptr;
        for (const Link &link : links) {
            if (used[link.a] != used[link.b] && (!best || link.pairs.size() > best->pairs.size())) best = &link;
        }
        if (!best) break;
        int from = used[best->a] ? best->a : best->b, to = used[best->a] ? best->b : best->a;
        Matrix plane = from == best->a ? best->plane : inverse(best->plane);
        Matrix turn = onlyTurn(inverse(lens(cameras[to].focal, photos[to])) * plane * lens(cameras[from].focal, photos[from]));
        cameras[to].turn = turn * cameras[from].turn;
        used[to] = true;
        adjust(cameras, used, photos, links, first);
        if (stop()) return false;
    }
    result.used = int(std::count(used.begin(), used.end(), true));
    straighten(cameras, used);
    progress = 0.4f;

    // How large the paper has to be.
    Paper paper{shape};
    double left = 1e9, top = 1e9, right = -1e9, bottom = -1e9, focal = 0;
    for (int i = 0; i < count; i++) {
        if (!used[i]) continue;
        focal = std::max(focal, cameras[i].focal);
        for (int row = 0; row <= 20; row++) for (int column = 0; column <= 20; column++) {
            Vector ray{(column / 20.0 - 0.5) * photos[i].width / cameras[i].focal, (row / 20.0 - 0.5) * photos[i].height / cameras[i].focal, 1};
            double x, y;
            if (!paper.place(turned(cameras[i].turn) * ray, x, y)) continue;
            left = std::min(left, x); right = std::max(right, x);
            top = std::min(top, y); bottom = std::max(bottom, y);
        }
    }
    double size = std::min(focal, std::sqrt(double(mostPixels) / std::max((right - left) * (bottom - top), 1e-6)));
    int width = std::max(1, int((right - left) * size)), height = std::max(1, int((bottom - top) * size));

    // First everything roughly: who shows what, how bright, and what lies between the photos.
    int step = std::max(4, (std::max(width, height) + 511) / 512);
    int w = (width + step - 1) / step, h = (height + step - 1) / step;
    struct Rough { std::array<Plane, 3> color; Plane inside; Plane hard; Plane soft; };
    std::vector<Rough> rough(count);
    auto find = [&](int i, double x, double y, float &u, float &v) {
        Vector d = cameras[i].turn * paper.direction(left + x / size, top + y / size);
        if (d[2] <= 1e-3) return false;
        u = float(d[0] / d[2] * cameras[i].focal + photos[i].width / 2.0);
        v = float(d[1] / d[2] * cameras[i].focal + photos[i].height / 2.0);
        return u > 0.5f && v > 0.5f && u < photos[i].width - 0.5f && v < photos[i].height - 0.5f;
    };
    for (int i = 0; i < count; i++) {
        if (!used[i]) continue;
        Rough &r = rough[i];
        for (Plane &p : r.color) p = Plane(w, h);
        r.inside = r.hard = Plane(w, h);
        // The mean of a small copy, or single pixels would decide.
        int shrink = std::max(1, int(step * cameras[i].focal / size));
        std::array<Plane, 3> small;
        for (Plane &p : small) p = Plane(std::max(1, photos[i].width / shrink), std::max(1, photos[i].height / shrink));
#pragma omp parallel for
        for (int y = 0; y < small[0].height; y++) for (int x = 0; x < small[0].width; x++) {
            float sum[3] = {0, 0, 0};
            for (int b = 0; b < shrink; b++) for (int a = 0; a < shrink; a++) {
                const __fp16 *p = photos[i].at(std::min(x * shrink + a, photos[i].width - 1), std::min(y * shrink + b, photos[i].height - 1));
                for (int c = 0; c < 3; c++) sum[c] += toRoot(float(p[c]));
            }
            for (int c = 0; c < 3; c++) small[c].at(x, y) = sum[c] / (shrink * shrink);
        }
#pragma omp parallel for
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            float u, v;
            bool in = find(i, (x + 0.5) * step, (y + 0.5) * step, u, v);
            // A little beyond the edge the colours go on, for soft edges.
            Vector d = cameras[i].turn * paper.direction(left + (x + 0.5) * step / size, top + (y + 0.5) * step / size);
            if (d[2] <= 1e-3) continue;
            for (int c = 0; c < 3; c++) r.color[c].at(x, y) = small[c].between(u / shrink - 0.5f, v / shrink - 0.5f);
            if (!in) continue;
            float a = u / photos[i].width, b = v / photos[i].height;
            r.inside.at(x, y) = std::min(a, 1 - a) * std::min(b, 1 - b) + 1e-6f;
        }
    }
    if (stop()) return false;
    progress = 0.5f;

    // Cameras choose a brightness for each photo. Gives each a factor that hides that.
    std::vector<double> a(count * count), b(count);
    for (int i = 0; i < count; i++) {
        a[i * count + i] = 1;
        for (int j = 0; j < count; j++) {
            if (i == j || !used[i] || !used[j]) continue;
            double sum = 0;
            int seen = 0;
            for (size_t p = 0; p < rough[i].inside.values.size(); p++) {
                if (rough[i].inside.values[p] <= 0 || rough[j].inside.values[p] <= 0) continue;
                float one = rough[i].color[1].values[p], two = rough[j].color[1].values[p];
                if (one < 0.05f || two < 0.05f || one > 0.95f * toRoot(photos[i].white) || two > 0.95f * toRoot(photos[j].white)) continue;
                sum += 2 * std::log(two / one);
                seen++;
            }
            if (seen < 20) continue;
            double weight = 20 * seen / (seen + 200.0);
            a[i * count + i] += weight;
            a[i * count + j] -= weight;
            b[i] += weight * sum / seen;
        }
    }
    solve(a, b);
    std::vector<float> gains(count, 1);
    for (int i = 0; i < count; i++) {
        gains[i] = float(std::exp(b[i]));
        if (used[i]) for (Plane &p : rough[i].color) for (float &v : p.values) v *= std::sqrt(gains[i]);
    }

    // Each place belongs to the photo that sees it nearest to its middle.
    for (size_t p = 0; p < size_t(w) * h; p++) {
        int best = -1;
        for (int i = 0; i < count; i++) {
            if (used[i] && rough[i].inside.values[p] > 0 && (best < 0 || rough[i].inside.values[p] > rough[best].inside.values[p])) best = i;
        }
        if (best >= 0) rough[best].hard.values[p] = 1;
    }
    for (int i = 0; i < count; i++) {
        if (!used[i]) continue;
        rough[i].soft = rough[i].hard;
        blur(rough[i].soft, std::max(2, std::min(w, h) / 40), 3);
        blur(rough[i].hard, 1, 1);
    }

    std::vector<uint8_t> covered(size_t(w) * h);
    for (size_t p = 0; p < covered.size(); p++) for (int i = 0; i < count; i++) if (used[i] && rough[i].inside.values[p] > 0) covered[p] = 1;
    std::array<int, 4> kept{0, 0, width, height};
    if (crops) {
        // Only cells whose neighbours are covered too are covered to their corners.
        std::vector<uint8_t> sure = covered;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
            int u = x + i, v = y + j;
            if (u < 0 || v < 0 || u >= w || v >= h || !covered[size_t(v) * w + u]) sure[size_t(y) * w + x] = 0;
        }
        auto inside = insideOf(sure, w, h);
        if (inside[2] > inside[0] && inside[3] > inside[1]) {
            kept = {inside[0] * step, inside[1] * step, std::min(inside[2] * step, width), std::min(inside[3] * step, height)};
        }
    }

    Photo &made = result.photo;
    made.width = kept[2] - kept[0];
    made.height = kept[3] - kept[1];
    made.light.resize(size_t(made.width) * made.height * 3);
    if (!crops) result.covered.assign(size_t(made.width) * made.height, 0);
    std::atomic<int> rows{0};
    std::atomic<float> brightest{1};
#pragma omp parallel for schedule(dynamic, 16)
    for (int y = 0; y < made.height; y++) {
        if (stopped) continue;
        __fp16 *to = made.light.data() + size_t(y) * made.width * 3;
        float high = 0;
        for (int x = 0; x < made.width; x++, to += 3) {
            float px = x + kept[0] + 0.5f, py = y + kept[1] + 0.5f;
            float rx = px / step - 0.5f, ry = py / step - 0.5f;
            float wide[3] = {0, 0, 0}, fine[3] = {0, 0, 0}, wideSum = 0, fineSum = 0;
            for (int i = 0; i < count; i++) {
                if (!used[i]) continue;
                float soft = rough[i].soft.between(rx, ry);
                if (soft <= 1e-5f) continue;
                float u, v, p[3];
                if (!find(i, px, py, u, v) || !sample(photos[i], u, v, p)) continue;
                float hard = rough[i].hard.between(rx, ry);
                // Fades out towards the edge of a photo, where it would end in a line.
                float edge = std::min({u, v, photos[i].width - u, photos[i].height - v}) / (3 * step);
                soft *= std::min(edge, 1.f) + 1e-4f;
                hard = smooth(0.3f, 0.7f, hard) + 1e-4f * soft;
                for (int c = 0; c < 3; c++) {
                    float low = rough[i].color[c].between(rx, ry);
                    wide[c] += soft * low;
                    fine[c] += hard * (toRoot(p[c] * gains[i]) - low);
                }
                wideSum += soft;
                fineSum += hard;
            }
            if (wideSum <= 0) {
                // White paper.
                for (int c = 0; c < 3; c++) to[c] = 1;
                continue;
            }
            if (!crops) result.covered[size_t(y) * made.width + x] = 1;
            for (int c = 0; c < 3; c++) {
                float root = std::max(0.f, wide[c] / wideSum + fine[c] / fineSum);
                to[c] = __fp16(root * root);
                high = std::max(high, root * root);
            }
        }
        for (float before = brightest; high > before && !brightest.compare_exchange_weak(before, high);) {}
        progress = 0.5f + 0.5f * float(++rows) / made.height;
    }
    if (stop()) return false;
    float white = 1;
    for (const Photo &photo : photos) white = std::max(white, photo.white);
    result.headroom = std::clamp(brightest.load(), 1.f, white * 1.5f);
    return true;
}

}  // namespace merge
