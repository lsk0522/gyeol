"""Draws the pictures of the introduction. Nothing in them comes from anyone else's photo.

    pip install numpy scipy pillow
    python3 tools/intro/make.py

The sunset is one scene, once as a phone might take it and three times corrected. The introduction puts these on
top of each other, so they have to stay the same size and show the same part of the scene.
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import gaussian_filter

RES = Path(__file__).resolve().parents[2] / "app/src/main/res"
OUT = RES / "drawable-nodpi"


def noise(height, width, falloff, seed, across=1.0, down=1.0):
    """Random clouds with a spread of 1. The larger [falloff], the softer. [across] and [down] stretch them."""
    spectrum = np.fft.rfft2(np.random.default_rng(seed).standard_normal((height, width)).astype("f4"))
    y = np.fft.fftfreq(height)[:, None] * height * down
    x = np.fft.rfftfreq(width)[None] * width * across
    size = np.hypot(x, y)
    size[0, 0] = 1
    strength = size ** (-falloff / 2)
    strength[0, 0] = 0
    field = np.fft.irfft2(spectrum * strength, s=(height, width))
    return (field / field.std()).astype("f4")


def smooth(start, end, x):
    t = np.clip((x - start) / (end - start), 0, 1)
    return t * t * (3 - 2 * t)


def ramp(x, stops):
    places = [place for place, _ in stops]
    return np.stack([np.interp(x, places, [color[i] for _, color in stops]) for i in range(3)], -1).astype("f4")


def save(pixels, name):
    OUT.mkdir(exist_ok=True)
    picture = Image.fromarray(np.clip(pixels, 0, 255).astype("u1"))
    picture.save(OUT / f"{name}.webp", quality=80, method=6)
    print(name, picture.size)


# --- The sunset. Lengths are in units of which the scene is 1760 wide. The horizon is at 470, the bottom at 1000.
SCALE = 1.5
WIDTH, BOTTOM, HORIZON, SUN = 1760, 1000, 470, 1190
SKY_ABOVE = 782  # What the last page shows more of.
LEFT, RIGHT = 778, 1602  # The part that is kept.


def sky(height):
    """From the horizon at 0 to the top at 1."""
    return ramp(height, [
        (0, (255, 196, 138)), (.10, (250, 170, 128)), (.26, (218, 142, 138)),
        (.48, (140, 122, 154)), (.75, (72, 92, 140)), (1, (38, 62, 108)),
    ])


def sunset():
    h, w = round((BOTTOM + SKY_ABOVE) * SCALE), round(WIDTH * SCALE)
    y, x = np.mgrid[0:h, 0:w].astype("f4")
    y, x = y / SCALE - SKY_ABOVE, x / SCALE
    sun = HORIZON - 62
    height = np.clip((HORIZON - y) / HORIZON, 0, 1)
    c = sky(height)

    # Streaks of high cloud, finer toward the horizon and lit from below.
    near = 1 / (height + .22)
    u, v = (x - SUN) * near / 900, near * 2.2
    large = noise(h, w, 3.4, 3, 2.6, .55)
    small = gaussian_filter(noise(h, w, 2.5, 5, 3.2, .5), SCALE)
    cloud = smooth(.1, 1.9, large + .35 * small + .35 * np.sin(v * 3 + u))
    cloud = (.70 * cloud * smooth(1.05, .7, height) * smooth(.02, .16, height))[..., None]
    lit = ramp(height, [(0, (255, 214, 160)), (.3, (255, 176, 140)), (.6, (206, 150, 164)), (1, (126, 126, 164))])
    c = c * (1 - cloud) + cloud * lit * (.86 + .14 * smooth(-1, 1.5, small))[..., None]

    glow = np.hypot((x - SUN) / 1.5, y - sun)
    c += (np.exp(-(glow / 300) ** 1.1) * .55)[..., None] * np.array([150, 96, 30])
    away = np.hypot(x - SUN, y - sun)
    c += np.exp(-(away / 62) ** 1.3)[..., None] * np.array([90, 95, 95])
    disc = smooth(31, 23, away)[..., None]
    c = c * (1 - disc) + disc * np.array([262, 258, 246])

    # Hills at the horizon.
    across, r = np.arange(WIDTH), np.random.default_rng(6)
    for middle, spread, top, color, haze in (
        (330, 560, 120, (168, 118, 128), .55), (1720, 400, 62, (150, 106, 122), .5), (60, 420, 78, (84, 70, 92), .35),
    ):
        n = np.fft.irfft(np.fft.rfft(r.standard_normal(WIDTH)) * np.r_[0, np.arange(1, WIDTH // 2 + 1) ** -1.7])
        ridge = top * np.exp(-np.abs((across - middle) / spread) ** 1.7 * 2.2) * (1 + .34 * n / n.std()) - 6
        a = smooth(-.9, .9, y - np.interp(x[0], across, HORIZON - ridge)[None])[..., None]
        f = (np.clip(1 - (HORIZON - y) / top, 0, 1) * haze)[..., None]
        c = c * (1 - a) + a * (np.array(color) * (1 - f) + np.array([252, 178, 134]) * f)

    # The sea: many ripples in perspective, each side of which mirrors the sky it faces.
    depth = np.clip((y - HORIZON) / (BOTTOM - HORIZON), 1e-4, 1)
    far = 1 / (depth * .93 + .07)
    u, v = (x - WIDTH / 2) * far * .62, 900 * far
    nx, ny = np.zeros((h, w), "f4"), np.zeros((h, w), "f4")
    r = np.random.default_rng(14)
    for k in range(54):
        length = 9 * 1.135 ** (k % 27) * 1.5
        angle = r.normal(np.pi / 2 + .12, .5)
        kx, ky = np.cos(angle) / length, np.sin(angle) / length
        size = .040 * (length / 60) ** .12 * np.clip(length / (4.2 * far), 0, 1)
        bend = r.uniform(0, 6.28) + .7 * np.sin(u / 230 + k) + .5 * np.sin(v / 150 + 2 * k)
        wave = size * np.cos(u * kx + v * ky * 1.7 + bend)
        nx += wave * np.cos(angle)
        ny += wave * np.sin(angle)
    seen = np.clip(np.clip(.10 + .42 * depth + 1.9 * ny, 0, 1.15), 0, 1)
    sea = sky(seen) * (.93 - .50 * seen)[..., None]
    through = np.clip(.20 + .62 * depth - 1.4 * ny, 0, 1)[..., None] * .62
    sea = (sea * (1 - through) + np.array([16, 40, 62]) * through) * np.array([1.03, .93, .95])
    glitter = np.exp(-((x - SUN) / (70 + 430 * depth) + 2.2 * nx) ** 2) * smooth(.02, .17, ny + .05 * (1 - depth))
    sea += glitter[..., None] * np.array([240, 170, 96])
    sea += (np.exp(-((x - SUN) / (180 + 500 * depth)) ** 2) * .16)[..., None] * np.array([255, 150, 80])
    m = smooth(HORIZON - 1, HORIZON + 1, y)[..., None]
    c = c * (1 - m) + sea * m
    mist = (np.exp(-((y - HORIZON) / 9) ** 2) * .45)[..., None]
    return np.clip(c * (1 - mist) + np.array([255, 196, 150]) * mist, 0, 255).astype("f4")


def saturated(c, by):
    grey = (c @ np.array([.2126, .7152, .0722]))[..., None]
    return grey + (c - grey) * by


def draw_sunset():
    scene = sunset()[:, round(LEFT * SCALE):round(RIGHT * SCALE)]
    grain = np.random.default_rng(2).normal(0, 1, (*scene.shape[:2], 1))
    natural = saturated(scene, 1.0) * .98 + grain * 1.2
    save(natural, "intro_sunset_natural")
    below = round(SKY_ABOVE * SCALE)
    scene, grain = scene[below:], grain[below:]
    # Dim, flat and cold: what a hazy sunset looks like on many phones.
    dull = np.clip(saturated(255 * (scene / 255) ** 1.55, .42) * .62 + np.array([20, 25, 28]), 0, 255)
    save(dull + grain * 3.4, "intro_sunset_dull")
    vivid = (128 + (saturated(scene, 1.28) - 128) * 1.20) * np.array([1.0, 1.0, 1.03])
    save(vivid + grain * 1.2, "intro_sunset_vivid")
    mood = (118 + (saturated(scene, .70) - 118) * .86) * np.array([.99, .98, .93]) + np.array([14, 8, 10])
    save(mood + grain * 2.5, "intro_sunset_mood")


# --- The name, woven into dark silk.
def draw_silk():
    width, height, fine = 1000, 1800, 2
    w, h = width * fine, height * fine
    middle = h * .40

    def word(text, font, size, up):
        mask = Image.new("L", (w, h))
        letters = ImageFont.truetype(str(RES / f"font/pretendard_{font}.otf"), size * fine)
        ImageDraw.Draw(mask).text((w / 2, middle - up * fine), text, font=letters, fill=255, anchor="mm")
        return np.asarray(mask)

    py, px = np.mgrid[0:h, 0:w].astype("f4")
    x, y = px / fine, py / fine
    thread = 3.6
    v = y + 9 * np.sin(x / 260 + y / 210) + 5 * np.sin(x / 119 - y / 160 + 1) + 2.5 * noise(h, w, 4, 3, 3, 1)
    row = np.floor(v / thread)
    inside = v / thread - row - .5
    r = np.random.default_rng(1)
    index = (row - row.min()).astype("i4")
    gain = (.80 + .40 * r.random(index.max() + 1))[index]
    shift = r.normal(0, .9, index.max() + 1)[index]
    # Every thread takes one colour along its whole thickness, so the letters get woven edges.
    at = (np.clip(py - inside * thread * fine, 0, h - 1).astype("i4"), np.clip(px + shift * fine, 0, w - 1).astype("i4"))
    fibre = np.clip(np.cos(np.pi * inside), 0, 1) ** .9 * gain * (1 + .10 * noise(h, w, .6, 9, 1, .05))
    fold = smooth(0, 1, .5 + .5 * np.sin(
        x / 150 - y / 330 + 1.3 * np.sin(y / 290 + x / 520) + .5 * noise(h, w, 4.5, 21)))

    def shrink(a):
        return a.reshape(height, fine, width, fine).mean((1, 3))

    down, right = np.mgrid[0:height, 0:width]
    edge = 1 - .45 * ((right / width - .5) ** 2 * 2.2 + (down / height - .5) ** 2 * 2)
    for name, mask, color in (
        ("gyeol", word("Gyeol", "semibold", 262, 16), (226, 231, 238)),
        ("grain", word("결", "semibold", 540, 6), (255, 226, 188)),
    ):
        letters = mask[at] / 255.
        cloth = shrink(fibre * (.30 + .95 * fold) * (1 - .16 * letters)) * edge
        woven = shrink(fibre * letters * (.62 + .38 * fold))
        save(cloth[..., None] * np.array([44, 47, 53]) + np.array([9, 10, 12]) + woven[..., None] * np.array(color), f"intro_silk_{name}")


draw_silk()
draw_sunset()
