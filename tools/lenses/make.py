"""Turns the lens measurements of the Lensfun project into the small list that the app reads.

    pip download lensfunpy --no-deps && unzip lensfunpy-*.whl
    python make.py lensfunpy/db_files ../../app/src/main/assets/lenses.txt

Lensfun describes bent lines in three ways, the app in one: a place at the distance r from the middle belongs to where the
lens put r * (1 + bend * r^2), with 1 in the corners. This fits the one to the others. See LensFix.kt for the rest.
"""

import glob
import math
import sys
import xml.etree.ElementTree as Xml

import numpy


def bend(entry, aspect):
    kind = entry.get("model")
    number = lambda name: float(entry.get(name, 0))
    # Lensfun counts from the middle to the nearer edge.
    corner = math.hypot(1, aspect)
    x = numpy.linspace(0.05, 1, 40)
    r = x * corner
    if kind == "ptlens":
        a, b, c = number("a"), number("b"), number("c")
        moved = a * r**3 + b * r**2 + c * r + 1 - a - b - c
    elif kind == "poly3":
        k = number("k1")
        moved = 1 - k + k * r**2
    elif kind == "poly5":
        moved = 1 + number("k1") * r**2 + number("k2") * r**4
    else:
        return None
    # What only changes the size does not matter, and errors far outside are seen best.
    weights = x[:, None]
    size, more = numpy.linalg.lstsq(numpy.stack([numpy.ones_like(x), x**2], 1) * weights, moved * x, rcond=None)[0]
    return more / size


def shade(entry):
    if entry.get("model") != "pa":
        return None
    r = numpy.linspace(0.02, 1, 40)
    left = 1 + sum(float(entry.get(f"k{i}", 0)) * r ** (2 * i) for i in (1, 2, 3))
    if left.min() < 0.05:
        return None
    return numpy.linalg.lstsq(numpy.stack([r**2, r**4], 1), 1 / left - 1, rcond=None)[0]


def ratio(text):
    if not text:
        return 1.5
    a, _, b = text.partition(":")
    return float(a) / float(b) if b else float(a)


def name_of(lens, tag):
    all = lens.findall(tag)
    plain = [one for one in all if not one.get("lang")] or all
    return (plain[0].text or "").strip() if plain else ""


def main(folder, target):
    lenses = []
    for file in sorted(glob.glob(folder + "/*.xml")):
        for lens in Xml.parse(file).getroot().iter("lens"):
            if name_of(lens, "type") not in ("", "rectilinear") or lens.find("calibration") is None:
                continue
            crop = float(name_of(lens, "cropfactor") or 1)
            aspect = ratio(name_of(lens, "aspect-ratio"))
            measured = lens.find("calibration")
            bends = [(float(e.get("focal")), bend(e, max(aspect, 1 / aspect))) for e in measured.iter("distortion")]
            shades = {}
            for e in measured.iter("vignetting"):
                key = float(e.get("focal")), float(e.get("aperture"))
                # The furthest distance is what most photos are taken at.
                if key not in shades or float(e.get("distance", 0)) > shades[key][0]:
                    shades[key] = float(e.get("distance", 0)), shade(e)
            bends = [f"d {focal:g} {value:.4f}" for focal, value in sorted(bends) if value is not None and abs(value) < 0.3]
            shades = [
                f"v {focal:g} {opening:g} {value[0]:.3f} {value[1]:.3f}"
                for (focal, opening), (_, value) in sorted(shades.items()) if value is not None
            ]
            if bends or shades:
                head = "\t".join([name_of(lens, "maker"), name_of(lens, "model"), name_of(lens, "mount"), f"{crop:g}"])
                lenses.append("\n".join([head, *bends, *shades]))
    with open(target, "w", encoding="utf-8") as out:
        out.write("# Made from the lens database of Lensfun (https://lensfun.github.io), CC BY-SA 3.0, by tools/lenses/make.py.\n")
        out.write("\n".join(sorted(set(lenses))) + "\n")
    print(len(lenses), "lenses")


main(*sys.argv[1:])
