#!/usr/bin/env python3
"""Makes app/src/main/assets/scene/subjects.bin, the part that tells the eight subjects apart.

It learns from what the image model in the app sees in about 6,800 photos of Open Images V7, whose labels people checked.
Nothing but the resulting numbers goes into the app.

    pip install ai-edge-litert numpy pillow scikit-learn
    python train.py work-folder

The work folder ends up with about 1 GB of labels and small copies of the photos.
"""
import collections
import concurrent.futures as futures
import csv
import io
import random
import sys
import urllib.request
from pathlib import Path

import numpy as np
from ai_edge_litert.interpreter import Interpreter
from PIL import Image, ImageOps
from sklearn.linear_model import LogisticRegression

SCENE = Path(__file__).resolve().parents[2] / "app/src/main/assets/scene"
LABELS = "https://storage.googleapis.com/openimages/v7"
PHOTOS = "https://open-images-dataset.s3.amazonaws.com"

# The order of Subject in the app.
SUBJECTS = ["portrait", "landscape", "night", "food", "animal", "indoor", "document", "other"]
MOST_PER_SUBJECT = 900
EDGE = 224


def words(text):
    return set(text.split(","))


PEOPLE = words("Person,Man,Woman,Girl,Boy,Human face,Human body,Human head,Human hair,Human,Clothing")
FACE_PARTS = words("Human nose,Human eye,Human mouth,Human head")
ANIMAL = words("Dog,Cat,Bird,Wildlife,Insect,Horse,Fish,Reptile,Animal")
FOOD = words("Food,Dish,Dessert,Meal,Cuisine,Cocktail,Breakfast,Baked goods")
NIGHT = words("Night,Midnight,Fireworks,Moonlight,Milky way,Starry night,Astronomy,Skyline at night,Christmas lights")
LAND = words(
    "Landscape,Mountain,Beach,Sea,Forest,Lake,Field,Sunset,Waterfall,Coast,Desert,Meadow,Hill,Cityscape,Skyline,"
    "Rural area,Wilderness"
)
ROOM = words("Room,Interior design,Living room,Kitchen,Bedroom,Lobby,Classroom,Office")
DOCUMENT = words("Document,Handwriting,Receipt,Newspaper,Whiteboard,Menu,Identity document,Ticket")
VEHICLE = words("Car,Vehicle,Land vehicle,Aviation,Train,Aircraft")
OTHER = words(
    "Car,Flower,Toy,Electronics,Machine,Musical instrument,Shoe,Tool,Building,Bicycle,Motorcycle,Aircraft,Train,Boat,"
    "Sculpture,Glass,Textile,Furniture"
)


def subject_of(labels):
    """The one subject that fits, or None for photos that would only confuse."""
    if labels & NIGHT and not labels & (FOOD | DOCUMENT | ANIMAL):
        return "night"
    if labels & {"Portrait", "Selfie"} or "Human face" in labels and labels & FACE_PARTS:
        return None if labels & (FOOD | DOCUMENT | ANIMAL) else "portrait"
    if labels & PEOPLE:
        return None
    groups = {"food": FOOD, "animal": ANIMAL, "document": DOCUMENT, "indoor": ROOM, "landscape": LAND}
    fitting = [name for name, group in groups.items() if labels & group]
    if len(fitting) == 1:
        return None if fitting[0] == "landscape" and labels & VEHICLE else fitting[0]
    if fitting:
        return None
    if labels & OTHER and not labels & words("Sky,Plant,Tree,Water") or labels & words("Car,Flower,Building"):
        return "other"
    return None


def download(url, file):
    if not file.exists():
        urllib.request.urlretrieve(url, file)
    return file


def choose(work):
    names = dict(csv.reader(open(download(f"{LABELS}/oidv7-class-descriptions.csv", work / "names.csv"))))
    labels, parts = collections.defaultdict(set), {}
    for part, short in (("validation", "val"), ("test", "test")):
        file = download(f"{LABELS}/oidv7-{short}-annotations-human-imagelabels.csv", work / f"{part}.csv")
        for row in csv.DictReader(open(file)):
            if float(row["Confidence"]) == 1:
                labels[row["ImageID"]].add(names.get(row["LabelName"]))
                parts[row["ImageID"]] = part
    groups = collections.defaultdict(list)
    for image, its_labels in labels.items():
        if subject := subject_of(its_labels):
            groups[subject].append(image)
    chosen = []
    for subject, images in groups.items():
        random.shuffle(images)
        chosen += [(image, parts[image], subject) for image in images[:MOST_PER_SUBJECT]]
    random.shuffle(chosen)
    return chosen


def fetch(work, image, part):
    file = work / "photos" / f"{image}.jpg"
    if not file.exists():
        try:
            data = urllib.request.urlopen(f"{PHOTOS}/{part}/{image}.jpg", timeout=30).read()
            photo = ImageOps.exif_transpose(Image.open(io.BytesIO(data))).convert("RGB")
        except (OSError, ValueError):
            return None  # Some have been taken down.
        photo.thumbnail((512, 512), Image.BILINEAR)
        photo.save(file, quality=90)
    return file


def see(files):
    """What the image model makes of each photo: 1024 numbers."""
    model = Interpreter(str(SCENE / "mobilenet_v3_small.tflite"), num_threads=4)
    model.allocate_tensors()
    taken, given = model.get_input_details()[0]["index"], model.get_output_details()[0]["index"]
    seen = []
    for file in files:
        photo = Image.open(file).convert("RGB").resize((EDGE, EDGE), Image.BILINEAR)
        model.set_tensor(taken, np.asarray(photo, np.float32)[None] / 255)
        model.invoke()
        seen.append(model.get_tensor(given)[0].copy())
    return np.array(seen)


def fit(seen, subjects):
    middle, spread = seen.mean(0), seen.std(0) + 1e-3
    head = LogisticRegression(C=0.003, max_iter=400, class_weight="balanced")
    head.fit((seen - middle) / spread, subjects)
    # Folded into the weights, so the app does not have to do it.
    weights = head.coef_ / spread
    return weights, head.intercept_ - weights @ middle


def main():
    work = Path(sys.argv[1])
    (work / "photos").mkdir(parents=True, exist_ok=True)
    random.seed(1)
    chosen = choose(work)
    with futures.ThreadPoolExecutor(32) as pool:
        files = list(pool.map(lambda c: fetch(work, c[0], c[1]), chosen))
    pairs = [(file, SUBJECTS.index(c[2])) for file, c in zip(files, chosen) if file]
    seen = see([file for file, _ in pairs])
    subjects = np.array([subject for _, subject in pairs])

    held_out = np.arange(len(subjects)) % 4 == 0
    weights, add = fit(seen[~held_out], subjects[~held_out])
    right = (seen[held_out] @ weights.T + add).argmax(1) == subjects[held_out]
    print(f"{right.mean():.1%} of {held_out.sum()} photos it had not seen")

    weights, add = fit(seen, subjects)
    np.concatenate([weights, add[:, None]], 1).astype("<f4").tofile(SCENE / "subjects.bin")


if __name__ == "__main__":
    main()
