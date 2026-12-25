#!/usr/bin/env python3
"""Uses the APK people actually get the way a person does, with nothing but touches.

The device tests run on another build. Shrinking the code can break what is only used from native code, and only
this shows it. It also installs over an older release, because an update must not lose anything.

    journey.py new.apk [old.apk]

Android and the app are used in Korean and in English, in the light and in the dark mode.
"""
import base64
import io
import re
import struct
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from imageio_ffmpeg import get_ffmpeg_exe
from PIL import Image, ImageStat

APP = "io.github.lsk0522.gyeol"
PHOTO = "/sdcard/Pictures/gyeol-journey.jpg"
FILM = "/sdcard/Movies/gyeol-journey.mp4"
SIZE = (4000, 3000)
RAW = "/sdcard/Pictures/gyeol-journey-raw.dng"
RAW_SIZE = (1600, 1200)
ROOT = Path(__file__).resolve().parents[2]
SHOTS = ROOT / "app/build/outputs/device/journey"
IMAGES = "content://media/external/images/media"
FILMS = "content://media/external/video/media"
PERMISSIONS = ["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO",
               "ACCESS_MEDIA_LOCATION", "POST_NOTIFICATIONS"]


def run(*command, **options):
    return subprocess.run(command, capture_output=True, text=True, timeout=300, **options)


def adb(*command):
    return run("adb", "shell", *command).stdout


class Words:
    """The app's own words, as patterns, in one language."""

    def __init__(self, folder):
        tree = ET.parse(ROOT / f"app/src/main/res/{folder}/strings.xml")
        self.all = {s.get("name"): "".join(s.itertext()) for s in tree.getroot().iter("string")}
        # The form for many. The number in it fits any.
        for many in tree.getroot().iter("plurals"):
            self.all[many.get("name")] = "".join(many.find("item[@quantity='other']").itertext())

    def __getitem__(self, name):
        text = self.all[name].replace("\\n", "\n").replace("\\'", "'").replace("%%", "%")
        return ".*".join(re.escape(part) for part in re.split(r"%\d\$[a-z]", text))


class Phone:
    def __init__(self, name):
        self.name = name
        self.shots = 0

    def nodes(self, named=lambda node: node.get("text") or node.get("content-desc") or ""):
        """What is on screen, as names and bounds."""
        adb("rm", "-f", "/sdcard/ui.xml")
        adb("uiautomator", "dump", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(run("adb", "exec-out", "cat", "/sdcard/ui.xml").stdout)
        except ET.ParseError:
            return []
        found = []
        for node in root.iter("node"):
            left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
            if right > left and bottom > top:
                found.append((named(node), (left, top, right, bottom)))
        return found

    def find(self, pattern, seconds=60, last=False):
        """The bounds of what has this name, once it is there."""
        end = time.time() + seconds
        seen = []
        while time.time() < end:
            seen = self.nodes()
            matches = [bounds for name, bounds in seen if re.fullmatch(pattern, name, re.DOTALL)]
            if matches:
                return matches[-1 if last else 0]
            self.dismiss_system_dialog(seen)
            time.sleep(0.5)
        self.shoot("missing")
        print(run("adb", "logcat", "-d", "-t", "200").stdout)
        print("Crashes:")
        print(run("adb", "logcat", "-d", "-b", "crash").stdout[-6000:])
        print("\n".join(line for line in run("adb", "logcat", "-d", "-b", "all").stdout.splitlines()
                        if re.search(rf"lowmemorykiller|am_proc_died|am_kill|has died|Gyeol|OutOfMemory|Process: {APP}", line))[-6000:])
        print("What the app noticed:")
        print(run("adb", "logcat", "-d", "-s", "Gyeol:W").stdout[-6000:])
        sys.exit(f"{self.name}: {pattern!r} did not appear. On screen: {[name for name, _ in seen if name]}")

    def wait_until_saved(self, pattern, still=240):
        """Waits while the shown part grows. A slow emulator takes many minutes for one film, one that hangs shows the same part."""
        part, since = None, time.time()
        while time.time() - since < still:
            seen = self.nodes()
            if any(re.fullmatch(pattern, name, re.DOTALL) for name, _ in seen):
                break
            self.dismiss_system_dialog(seen)
            now = next((name.partition("%")[0] for name, _ in seen if re.match(r"\d+%", name)), part)
            if now != part:
                part, since = now, time.time()
            time.sleep(2)
        # Tells what was on the screen when it is not there.
        return self.find(pattern, seconds=10)

    def dismiss_system_dialog(self, seen):
        """A slow emulator says that its own parts do not answer. That is not about this app."""
        names = [name for name, _ in seen]
        if any("Gyeol" not in name and re.search("isn't responding|has stopped|응답하지|중지", name) for name in names):
            for name, (left, top, right, bottom) in seen:
                if name in ("Wait", "대기", "OK", "확인"):
                    adb("input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                    return

    def has(self, pattern):
        return any(re.fullmatch(pattern, name, re.DOTALL) for name, _ in self.nodes())

    def wait_for_work(self, *patterns, seconds=180):
        """Until the photo has shown none of these for a while. A busy old phone misses parts of a swipe."""
        end, calm = time.time() + seconds, 0
        while calm < 3:
            if time.time() > end:
                self.shoot("still_working")
                sys.exit(f"{self.name}: still showing one of {patterns} after {seconds} seconds")
            calm = 0 if any(self.has(pattern) for pattern in patterns) else calm + 1
            time.sleep(1)

    def tap(self, pattern, seconds=60, last=False):
        left, top, right, bottom = self.find(pattern, seconds, last)
        print(f"{self.name}: tap {pattern}")
        adb("input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    def allow_until(self, pattern):
        """Says yes to each of Android's questions about permissions, until the app goes on."""
        yes, answered = r".*:id/permission_allow(_all|_foreground_only)?_button", 0
        for _ in range(60):
            if self.has(pattern):
                print(f"{self.name}: allowed {answered} times")
                return answered
            asked = [bounds for name, bounds in self.nodes(lambda node: node.get("resource-id") or "") if re.fullmatch(yes, name)]
            if asked:
                left, top, right, bottom = asked[0]
                self.shoot("question")
                adb("input", "tap", str((left + right) // 2), str((top + bottom) // 2))
                answered += 1
            time.sleep(1)
        print("On screen:", self.nodes(lambda node: f"{node.get('resource-id')} {node.get('text')}"))
        self.find(pattern, 5)

    def scroll_to(self, pattern):
        for _ in range(6):
            if self.has(pattern):
                return
            width, height = self.screen
            adb("input", "swipe", str(width // 2), str(height * 7 // 10), str(width // 2), str(height * 4 // 10), "300")
        self.find(pattern, 5)

    def scroll_across(self, pattern, row):
        """Moves the row that [row] is in to the left until something shows up."""
        _, top, _, bottom = self.find(row)
        for _ in range(4):
            if self.has(pattern):
                return
            width, middle = self.screen[0], str((top + bottom) // 2)
            # Not from the right end, where "Reset" is.
            adb("input", "swipe", str(width * 6 // 10), middle, str(width // 10), middle, "300")
        self.find(pattern, 5)

    def told(self, name):
        """What a list says about an edit, such as "Exposure +0.35"."""
        return next((text for text, _ in self.nodes() if re.match(name, text)), None)

    @property
    def screen(self):
        return tuple(map(int, re.findall(r"(\d+)x(\d+)", adb("wm", "size"))[-1]))

    def slide(self, name, to):
        """Drags a slider's knob from its middle to a part of its width."""
        left, top, right, bottom = max(
            (bounds for text, bounds in self.nodes() if re.fullmatch(name, text)), key=lambda b: b[2] - b[0],
        )
        middle = str((top + bottom) // 2)
        adb("input", "swipe", str((left + right) // 2), middle, str(int(left + (right - left) * to)), middle, "600")

    def hold(self, name):
        """Keeps a finger on the name of a slider."""
        left, top, right, bottom = self.find(name)
        at = [str(int(left + (right - left) * 0.05)), str((top + bottom) // 2)]
        adb("input", "swipe", *at, *at, "1200")

    def shoot(self, what):
        SHOTS.mkdir(parents=True, exist_ok=True)
        self.shots += 1
        file = SHOTS / f"{self.name}_{self.shots:02}_{what}.png"
        file.write_bytes(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

    def back(self):
        adb("input", "keyevent", "BACK")
        time.sleep(1)

    def open(self):
        adb("am", "start", "-W", "-n", f"{APP}/.MainActivity")

    def check_health(self):
        """Nothing crashed or gave up on the way, even if the screen looks fine."""
        crashes = run("adb", "logcat", "-d", "-b", "crash").stdout
        noticed = run("adb", "logcat", "-d", "-s", "Gyeol:W").stdout
        if APP in crashes:
            sys.exit(crashes)
        if "do not work here" in noticed or "Could not draw" in noticed:
            sys.exit(noticed)
        adb("logcat", "-c")


def make_photo():
    """A dull evening by the sea, as large as what a phone's camera makes."""
    small = Image.new("RGB", (400, 300))
    small.putdata([
        (90 + y // 5, 96 + y // 6, 110 - y // 8) if y < 160 else (34 + (x * 7 + y * 13) % 9, 44 + (x * 3 + y) % 11, 58)
        for y in range(300) for x in range(400)
    ])
    file = Path("journey.jpg")
    small.resize(SIZE, Image.Resampling.BICUBIC).save(file, quality=92)
    give(file, PHOTO, IMAGES)


def make_film(size):
    """Three dark seconds and three bright ones in another place, with a tone. Takes the place of the one before."""
    file = Path("journey.mp4")
    adb("content", "delete", "--uri", FILMS)
    adb("rm", "-f", FILM)
    picture = f"testsrc2=size={size}:rate=30:duration=3,format=yuv420p"
    run(get_ffmpeg_exe(), "-y", "-f", "lavfi", "-i", f"{picture},eq=brightness=-0.35:saturation=0.4",
        "-f", "lavfi", "-i", f"{picture},hflip,negate,eq=brightness=0.2:saturation=0.5",
        "-f", "lavfi", "-i", "sine=frequency=440:duration=6", "-filter_complex", "[0:v][1:v]concat[v]",
        "-map", "[v]", "-map", "2:a", "-c:v", "libx264", "-profile:v", "main", "-pix_fmt", "yuv420p", "-c:a", "aac", str(file), check=True)
    give(file, FILM, FILMS)


def give(file, path, uri):
    """Puts [file] on the phone, where the gallery finds it."""
    # Right after the start the storage may not be there yet, and Android may not be listening.
    end = time.time() + 180
    folder = str(Path(path).parent)
    while Path(path).name not in adb("content", "query", "--uri", uri, "--projection", "_data"):
        if time.time() > end:
            sys.exit(f"Android does not see {path}. {adb('ls', '-l', folder)} {adb('dumpsys', 'mount')[-3000:]}")
        if adb("stat", "-c", "%s", path).strip() != str(file.stat().st_size):
            adb("mkdir", "-p", folder)
            print("Copying:", run("adb", "push", str(file), path).stdout.strip())
        adb("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file://{path}")
        adb("content", "call", "--uri", "content://media/", "--method", "scan_volume", "--arg", "external_primary")
        time.sleep(5)
    file.unlink()


def make_raw():
    """A photo as the sensor of a phone saw it: a grid of red, green and blue, with a bright sky over dark ground."""
    width, height = RAW_SIZE
    rows = []
    for y in range(height):
        lights = [(3800 - y * 2 if y < height // 2 else 200 + (x // 40 * 37 + y // 40 * 53) % 160) for x in range(0, width, 2)]
        # This sensor sees green twice as well as red and blue.
        rows.append(b"".join(struct.pack("<HH", *((v // 2, v) if y % 2 == 0 else (v, v // 2))) for v in lights))
    pixels = b"".join(rows)
    entries, extra = [], b""

    def tag(number, kind, *values):
        nonlocal extra
        size = {1: "B", 2: "B", 3: "H", 4: "I", 5: "I", 10: "i"}[kind]
        data = struct.pack(f"<{len(values)}{size}", *values)
        count = len(values) // (2 if kind in (5, 10) else 1)
        entries.append((number, kind, count, data))

    tag(254, 4, 0), tag(256, 4, width), tag(257, 4, height), tag(258, 3, 16), tag(259, 3, 1), tag(262, 3, 32803)
    tag(271, 2, *b"Test\0"), tag(272, 2, *b"Test phone\0"), tag(273, 4, 8), tag(274, 3, 1), tag(277, 3, 1)
    tag(278, 4, height), tag(279, 4, len(pixels)), tag(33421, 3, 2, 2), tag(33422, 1, 0, 1, 1, 2)
    tag(50706, 1, 1, 4, 0, 0), tag(50708, 2, *b"Test phone\0"), tag(50717, 4, 4095)
    from_light = [32406, -15372, -4986, -9689, 18758, 415, 557, -2040, 10570]
    tag(50721, 10, *(number for part in from_light for number in (part, 10000)))
    tag(50728, 5, 1, 2, 1, 1, 1, 2), tag(50778, 3, 21)
    start = 8 + len(pixels)
    after = start + 2 + 12 * len(entries) + 4
    table = b""
    for number, kind, count, data in entries:
        if len(data) > 4:
            place = struct.pack("<I", after + len(extra))
            extra += data + b"\0" * (len(data) % 2)
            data = place
        table += struct.pack("<HHI", number, kind, count) + data.ljust(4, b"\0")
    header = b"II*\0" + struct.pack("<I", start)
    Path("journey.dng").write_bytes(header + pixels + struct.pack("<H", len(entries)) + table + b"\0" * 4 + extra)


def develop_raw(phone, words):
    """Opens a raw photo, takes its noise out with the image model, and saves it."""
    make_raw()
    run("adb", "push", "journey.dng", RAW)
    Path("journey.dng").unlink()
    end = time.time() + 120
    while not (found := re.search(rf"_id=(\d+), _data=\S*{Path(RAW).name}",
                                  adb("content", "query", "--uri", IMAGES, "--projection", "_id:_data"))):
        if time.time() > end:
            sys.exit("Android does not see the raw photo")
        adb("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file://{RAW}")
        adb("content", "call", "--uri", "content://media/", "--method", "scan_volume", "--arg", "external_primary")
        time.sleep(3)
    adb("am", "force-stop", APP)
    adb("am", "start", "-W", "-a", "android.intent.action.EDIT", "-t", "image/x-adobe-dng",
        "-d", f"{IMAGES}/{found.group(1)}", "-n", f"{APP}/.MainActivity")
    phone.find("RAW", seconds=120)
    phone.slide(words["adjust_exposure"], 0.35)
    time.sleep(3)
    phone.shoot("raw")
    phone.tap(words["group_detail"], last=True)
    phone.tap(words["panel_restore"])
    phone.slide(words["adjust_ai_noise"], 0.9)
    phone.scroll_to(f"{words['restore_working']}|{words['restore_done']}")
    phone.find(words["restore_done"], seconds=400)
    phone.shoot("raw_restored")
    before = saved()
    phone.tap(words["edit_save"])
    phone.scroll_to(words["save_to_gallery"])
    phone.shoot("raw_save")
    phone.tap(words["save_to_gallery"])
    phone.find(words["save_done"], seconds=300)
    result = picture(wait_for_new(before))
    if result.size != RAW_SIZE:
        sys.exit(f"The raw photo was saved as {result.size}")
    sky, ground = light(result.crop((0, 0, 1600, 500))), light(result.crop((0, 700, 1600, 1200)))
    if not (sky > ground + 60 and ground > 5):
        sys.exit(f"The raw photo came out with a sky of {sky:.0f} over ground of {ground:.0f}")
    print(f"{phone.name}: a raw photo was developed and saved, sky {sky:.0f}, ground {ground:.0f}")
    phone.check_health()
    for key in {found.group(1), *(saved().keys() - before.keys())}:
        adb("content", "delete", "--uri", f"{IMAGES}/{key}")


def saved(uri=IMAGES):
    """What this app has put into the gallery."""
    rows = adb("content", "query", "--uri", uri, "--projection", "_id:_data")
    return dict(re.findall(r"_id=(\d+), _data=(.*_Gyeol.*)", rows))  # Android may add " (1)" to a name.


def wait_for_new(before, count=1, uri=IMAGES):
    """The places of [count] photos that were not there before, or of the only one."""
    end = time.time() + 90 * count
    while time.time() < end:
        new = [path for key, path in saved(uri).items() if key not in before]
        if len(new) >= count:
            return new if count > 1 else new[0]
        time.sleep(1)
    sys.exit(f"Less than {count} new ones came into the gallery")


def picture(path):
    data = subprocess.run(["adb", "exec-out", f"cat '{path}'"], capture_output=True).stdout
    image = Image.open(io.BytesIO(data)).convert("RGB")
    image.load()
    return image


def light(image):
    small = image.resize((32, 24)).convert("L")
    return sum(small.tobytes()) / (32 * 24)


def grant():
    for name in PERMISSIONS:
        adb("pm", "grant", APP, f"android.permission.{name}")  # Each exists only on some versions.


def install(apk, *options):
    # On the old Android, sending a large file sometimes never ends. Then the connection has to start over.
    for _ in range(7):
        try:
            result = subprocess.run(
                ["adb", "install", "--no-streaming", *options, apk], capture_output=True, text=True, timeout=120,
            )
            break
        except subprocess.TimeoutExpired:
            print(f"Sending {apk} did not end, trying again")
            run("adb", "reconnect")
            run("adb", "wait-for-device")
    else:
        sys.exit(f"Could not send {apk}")
    if "Success" not in result.stdout:
        sys.exit(f"Could not install {apk}: {result.stdout}{result.stderr}")


def version():
    return re.search(r"versionName=(\S+)", adb("dumpsys", "package", APP)).group(1)


def update(old, new):
    """What was set and edited in an older version is still there in the new one."""
    phone, words = Phone("update"), Words("values")
    run("adb", "uninstall", APP)
    install(old)
    grant()
    before = version()
    phone.open()
    phone.tap(words["welcome_later"])
    phone.tap(words["tab_settings"], last=True)
    phone.scroll_to(words["settings_theme"])
    phone.tap(words["settings_theme"])
    phone.tap(words["theme_dark"])
    phone.tap(words["tab_photo"], last=True)
    phone.tap(words["photo_taken"])
    phone.tap(words["viewer_manual"])
    phone.find(words["edit_histogram"])
    phone.slide(words["adjust_exposure"], 0.7)
    time.sleep(3)
    phone.shoot("old_editor")
    phone.back()
    phone.back()
    phone.tap(words["tab_expert"], last=True)
    phone.find(words["expert_continue"])
    phone.shoot("old_expert")
    edit = phone.told(words["adjust_exposure"])
    adb("input", "keyevent", "HOME")
    time.sleep(2)

    install(new, "-r")
    print(f"Updated from {before} to {version()}")
    adb("logcat", "-c")
    phone.open()
    phone.tap(words["tab_expert"], last=True)
    phone.find(words["expert_continue"])
    phone.shoot("new_expert")
    if not edit or phone.told(words["adjust_exposure"]) != edit:
        sys.exit(f"The update made {edit} into {phone.told(words['adjust_exposure'])}")
    if light(screen()) > 128:
        sys.exit("The update forgot the dark mode")
    phone.tap(f".*{words['adjust_exposure']}.*")
    phone.find(words["edit_histogram"])
    time.sleep(2)
    phone.shoot("new_editor")
    phone.check_health()


def screen():
    data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout
    return Image.open(io.BytesIO(data)).convert("RGB")


def preview():
    """Where the editor shows the photo."""
    shot = screen()
    return shot.crop((0, shot.height * 15 // 100, shot.width, shot.height * 40 // 100))


def speak(language):
    if int(adb("getprop", "ro.build.version.sdk")) >= 33:
        adb("cmd", "locale", "set-app-locales", APP, "--user", "0", "--locales", language)
        return
    if adb("getprop", "persist.sys.locale").strip() == language:
        return
    run("adb", "root")
    run("adb", "wait-for-device")
    adb("setprop", "persist.sys.locale", language)
    adb("stop")
    adb("setprop", "sys.boot_completed", "0")
    adb("start")
    end = time.time() + 240
    while adb("getprop", "sys.boot_completed").strip() != "1":
        if time.time() > end:
            sys.exit("Android did not start again")
        time.sleep(2)
    time.sleep(15)
    adb("input", "keyevent", "82")


def change_places(phone, words):
    """Makes the sky brighter with a mask, erases something, and blurs the background."""
    def drag(*places):
        left, top, right, bottom = phone.find(words["edit_photo"])
        at = [str(int(a + (b - a) * place)) for place, a, b in zip(places, (left, top) * 2, (right, bottom) * 2)]
        adb("input", "swipe", *at, "500")

    phone.tap(words["group_mask"], last=True)
    phone.tap(words["mask_sky"])
    phone.find(words["mask_add"], seconds=120)
    time.sleep(3)
    phone.shoot("mask_sky")
    before = light(preview())
    phone.tap(words["group_light"])
    phone.slide(words["adjust_exposure"], 0.7)
    time.sleep(3)
    phone.shoot("mask_brighter")
    print(f"{phone.name}: the sky went from {before:.0f} to {light(preview()):.0f}")

    phone.tap(words["group_erase"], last=True)
    drag(0.4, 0.6, 0.6, 0.6)
    phone.shoot("erase_painted")
    phone.tap(words["erase_go"])
    phone.find(words["erase_place"], seconds=120)
    phone.wait_for_work(words["erase_working"])
    phone.shoot("erased")

    phone.tap(words["group_effect"], last=True)
    phone.scroll_across(words["panel_lens_blur"], row=words["panel_texture"])
    phone.tap(words["panel_lens_blur"])
    phone.slide(words["blur_amount"], 0.6)
    phone.wait_for_work(words["mask_looking"], words["erase_working"])
    phone.shoot("blurred")
    # How much is left for saving, which is tight on old phones.
    print("\n".join(line for line in adb("dumpsys", "meminfo", APP).splitlines() if re.search("Heap|TOTAL", line)))


def see_introduction(phone, words, allows):
    """Reads all of it and allows what Android asks for, or skips it and allows nothing."""
    phone.find(words["intro_skip"])
    phone.shoot("intro_name")
    phone.find(words["intro_name_answer"])
    time.sleep(2)
    phone.shoot("intro_grain")
    if not allows:
        phone.tap(words["intro_skip"])
        phone.find(words["intro_allow"])
        phone.shoot("intro_allow")
        phone.tap(words["welcome_later"])
        phone.find(words["intro_ready_none"])
        phone.shoot("intro_start")
        phone.tap(words["intro_start"])
        phone.find(words["library_denied"])
        return
    phone.tap(words["intro_next"])
    phone.find(words["intro_photo"])
    phone.shoot("intro_photo")
    phone.tap(words["intro_next"])
    phone.tap(words["style_mood"])
    phone.shoot("intro_choose")
    phone.tap(words["intro_next"])
    phone.find(words["intro_adjust"])
    phone.shoot("intro_adjust")
    phone.tap(words["intro_next"])
    phone.find(words["intro_allow"])
    phone.shoot("intro_allow")
    phone.tap(words["intro_ask"])
    answered = phone.allow_until(words["intro_start"])
    # Photos and videos, and since Android 13 notifications.
    expected = 2 if int(adb("getprop", "ro.build.version.sdk")) >= 33 else 1
    if answered != expected:
        sys.exit(f"Android asked {answered} questions instead of {expected}")
    phone.find(words["intro_ready_all"])
    phone.shoot("intro_start")
    phone.tap(words["intro_start"])


def open_recent(phone, words):
    adb("am", "force-stop", APP)
    phone.open()
    phone.tap(words["tab_menu"], last=True)
    phone.scroll_to(words["tab_recent"])
    phone.tap(words["tab_recent"])


def forget_edits(phone, words):
    """Deletes every kept edit from the list. They stay away, and no photo goes with them."""
    before = saved()
    open_recent(phone, words)
    phone.find(words["recent_delete_named"])
    phone.shoot("recent_delete")
    deleted = 0
    while not phone.has(words["recent_empty"]):
        if deleted == 20:
            sys.exit(f"{phone.name}: the list does not become empty")
        phone.tap(words["recent_delete_named"])
        phone.find(words["recent_delete"])
        time.sleep(1)
        if deleted == 0:
            phone.shoot("recent_delete_ask")
        phone.tap(words["recent_delete"])
        deleted += 1
        time.sleep(2)
    open_recent(phone, words)
    phone.find(words["recent_empty"])
    if saved() != before:
        sys.exit(f"{phone.name}: photos changed with the deleted edits: {before} became {saved()}")
    print(f"{phone.name}: deleted {deleted} edits from the list")


def journey(language, folder, dark):
    """From the first start through automatic correction and the editor to saved photos, and back to them."""
    phone, words = Phone(f"{language}_{'dark' if dark else 'light'}"), Words(folder)
    adb("pm", "clear", APP)  # Android asks for permissions again after this.
    speak(language)
    adb("logcat", "-c")
    phone.open()
    see_introduction(phone, words, allows=not dark)
    grant()
    adb("input", "keyevent", "HOME")
    time.sleep(2)
    phone.open()
    phone.tap(words["tab_settings"], last=True)
    phone.shoot("settings")
    phone.scroll_to(words["settings_theme"])
    phone.tap(words["settings_theme"])
    phone.tap(words["theme_dark" if dark else "theme_light"])
    time.sleep(1)
    if (light(screen()) < 100) != dark:
        phone.shoot("wrong_mode")
        sys.exit("The mode did not change")

    # Automatic correction, saved.
    phone.tap(words["tab_photo"], last=True)
    phone.find(words["photo_taken"])
    phone.shoot("gallery")
    phone.tap(words["photo_taken"])
    phone.tap(words["viewer_auto"], last=True)
    phone.find(words["auto_compare"], seconds=120)
    phone.tap(words["style_vivid"])
    time.sleep(3)
    phone.shoot("auto")
    before = saved()
    phone.tap(words["auto_save"])
    phone.find(words["save_done"], seconds=180)
    phone.shoot("auto_saved")
    result = picture(wait_for_new(before))
    if result.size != SIZE:
        sys.exit(f"The photo was saved as {result.size}")
    print(f"{phone.name}: automatic correction saved {result.size}, light {light(result):.0f}")
    phone.scroll_to(words["auto_undo_save"])
    phone.shoot("auto_saved_end")
    phone.tap(words["auto_saved_done"])

    # By hand, through every group of tools, leaving the app in the middle.
    phone.tap(words["photo_taken"])
    phone.tap(words["viewer_manual"])
    phone.find(words["edit_histogram"], seconds=120)
    for group in ["group_collection", "group_color", "group_effect", "group_detail", "group_crop", "group_light"]:
        phone.tap(words[group], last=True)
        time.sleep(1)
        phone.shoot(group)

    # Finds a tool by what is wrong with the photo, and lets it do the usual thing.
    phone.tap(words["find_tool"])
    phone.tap(words["find_hazy"])
    phone.shoot("found")
    phone.tap(words["find_apply"])
    phone.find(words["panel_texture"])
    phone.shoot("dehazed")

    # Its name explains it. The pictures only stay when the graphics chip made them look different.
    phone.hold(words["adjust_dehaze"])
    phone.find(words["help_dehaze"])
    time.sleep(8)
    phone.find(words["explain_examples"], seconds=5)
    phone.shoot("explained")
    phone.tap(words["edit_done"])
    phone.tap(words["group_light"], last=True)

    change_places(phone, words)
    phone.tap(words["group_light"], last=True)

    phone.slide(words["adjust_exposure"], 0.2)
    time.sleep(2)
    phone.shoot("darker")
    shown = light(preview())
    adb("input", "keyevent", "HOME")
    time.sleep(2)
    adb("am", "kill", APP)
    phone.open()
    phone.find(words["edit_histogram"], seconds=120)
    phone.wait_for_work(words["mask_looking"], words["erase_working"])
    phone.shoot("reopened")
    if abs(light(preview()) - shown) > 4:
        sys.exit(f"Android closed the app, and the photo went from {shown:.0f} to {light(preview()):.0f}")
    before = saved()
    phone.tap(words["edit_save"])
    phone.scroll_to(words["save_to_gallery"])
    phone.shoot("save")
    phone.tap(words["save_to_gallery"])
    phone.find(words["save_done"], seconds=120)
    darker = picture(wait_for_new(before))
    if light(darker) > light(result) - 5:
        sys.exit(f"The photo was made darker but went from {light(result)} to {light(darker)}")
    print(f"{phone.name}: the editor saved {darker.size}, light {light(darker):.0f}")
    phone.scroll_to(words["save_finish"])
    phone.tap(words["save_finish"])

    # The saved photo can be opened again, also after a new start.
    adb("am", "force-stop", APP)
    phone.open()
    phone.tap(words["tab_menu"], last=True)
    phone.shoot("menu")
    phone.scroll_to(words["tab_recent"])
    phone.tap(words["tab_recent"])
    phone.find(words["recent_saved"])
    phone.shoot("recent")
    phone.tap(f".*{words['adjust_exposure']}.*")
    phone.find(words["edit_histogram"], seconds=120)
    phone.shoot("opened_again")

    # On its side.
    adb("settings", "put", "system", "accelerometer_rotation", "0")
    adb("settings", "put", "system", "user_rotation", "1")
    time.sleep(4)
    phone.find(words["edit_histogram"], seconds=120)
    phone.shoot("sideways")
    adb("settings", "put", "system", "user_rotation", "0")
    time.sleep(3)
    phone.find(words["edit_histogram"], seconds=120)

    # Sent here with another app's share button.
    row = adb("content", "query", "--uri", IMAGES, "--projection", "_id:_data")
    sent = re.search(rf"_id=(\d+), _data=\S*{Path(PHOTO).name}", row).group(1)
    adb("am", "start", "-W", "-a", "android.intent.action.SEND", "-t", "image/jpeg",
        "--eu", "android.intent.extra.STREAM", f"{IMAGES}/{sent}", "-n", f"{APP}/.MainActivity")
    phone.find(words["auto_compare"], seconds=120)
    phone.shoot("shared")

    develop_raw(phone, words)

    # The same filter for every photo at once.
    adb("am", "force-stop", APP)
    phone.open()
    phone.tap(words["tab_photo"], last=True)
    phone.tap(words["select"])
    phone.tap(words["select_all"])
    phone.shoot("selected")
    before = saved()
    phone.tap(words["select_go"])
    phone.find(words["batch_save"], seconds=180)
    phone.tap(words["batch_same"])
    phone.scroll_to(words["filter_strong_mono"])
    phone.tap(words["filter_strong_mono"])
    time.sleep(6)
    phone.shoot("same_for_all")
    phone.tap(words["batch_save"])
    phone.find(words["batch_saved"], seconds=300)
    phone.shoot("all_saved")
    all_gray = [picture(path) for path in wait_for_new(before, count=len(before) + 1)]
    for gray in all_gray:
        red, green, blue = ImageStat.Stat(gray).mean
        if gray.size != SIZE or max(red, green, blue) - min(red, green, blue) > 3:
            sys.exit(f"A black and white photo came out with {gray.size} and {red:.0f}, {green:.0f}, {blue:.0f}")
    print(f"{phone.name}: the same filter on {len(all_gray)} photos")
    forget_edits(phone, words)
    phone.check_health()
    for key in saved():
        adb("content", "delete", "--uri", f"{IMAGES}/{key}")


def film(path):
    """How long the picture and the sound of a film are, in seconds. Every frame is decoded for it."""
    file = Path("made.mp4")
    run("adb", "pull", path, str(file))
    lengths = []
    for stream in "va":
        told = run(get_ffmpeg_exe(), "-v", "error", "-stats", "-xerror", "-i", str(file), "-map", f"0:{stream}:0", "-f", "null", "-")
        times = re.findall(r"time=(\d+):(\d+):([\d.]+)", told.stderr)
        if told.returncode or not times:
            sys.exit(f"The film at {path} is damaged: {told.stderr}")
        hours, minutes, seconds = map(float, times[-1])
        lengths.append(hours * 3600 + minutes * 60 + seconds)
    file.unlink()
    return lengths


def films(language, folder, dark):
    """Cuts a film by hand and lets another one be corrected scene by scene. Follows a [journey]."""
    phone, words = Phone(f"film_{language}_{'dark' if dark else 'light'}"), Words(folder)
    adb("logcat", "-c")
    adb("am", "force-stop", APP)
    phone.open()
    phone.tap(words["tab_video"], last=True)
    phone.tap(words["video_taken"])
    phone.tap(words["viewer_manual"])
    left, top, right, bottom = phone.find(words["video_timeline"], seconds=120)
    time.sleep(3)
    phone.shoot("editor")
    middle = str((top + bottom) // 2)
    adb("input", "swipe", str(right * 3 // 4), middle, str(right // 4), middle, "1500")
    time.sleep(2)
    phone.tap(words["video_split"])
    time.sleep(1)
    phone.shoot("split")
    # The part behind the cut is chosen now. What is left ends where the line stood.
    phone.tap(words["video_remove"])
    time.sleep(2)
    phone.shoot("cut")
    for group in ["group_collection", "group_light", "group_color", "group_crop", "group_sound", "group_time"]:
        phone.tap(words[group], last=True)
        time.sleep(1)
        phone.shoot(group)
    for panel in ["panel_speed", "panel_order"]:
        phone.tap(words[panel])
        time.sleep(1)
        phone.shoot(panel)
    before = saved(FILMS)
    phone.tap(words["edit_save"])
    phone.find(words["save_quality"])
    phone.shoot("save")
    phone.scroll_to(words["save_to_gallery"])
    phone.tap(words["save_to_gallery"])
    phone.find(words["video_saving"])
    phone.shoot("saving")
    phone.wait_until_saved(words["video_saved"])
    phone.shoot("saved")
    lengths = film(wait_for_new(before, uri=FILMS))
    print(f"{phone.name}: the cut film has {lengths[0]} s of picture and {lengths[1]} s of sound")
    if not 0.4 < lengths[0] < 5 or abs(lengths[0] - lengths[1]) > 0.3:
        sys.exit("The film was not cut as shown")
    phone.tap(words["auto_saved_done"])

    # The one that was just made would come first in the gallery.
    for key in saved(FILMS):
        adb("content", "delete", "--uri", f"{FILMS}/{key}")
    time.sleep(3)
    phone.tap(words["video_taken"])
    phone.tap(words["viewer_auto"], last=True)
    phone.find(f"{words['video_scene_plain']}.*".replace(".*", "2.*", 1), seconds=240)
    time.sleep(3)
    phone.shoot("auto")
    before = saved(FILMS)
    phone.scroll_to(words["auto_save"])
    phone.shoot("auto_end")
    phone.tap(words["auto_save"])
    phone.wait_until_saved(words["video_saved"])
    phone.shoot("auto_saved")
    lengths = film(wait_for_new(before, uri=FILMS))
    print(f"{phone.name}: the corrected film has {lengths[0]} s of picture and {lengths[1]} s of sound")
    if any(abs(length - 6) > 0.3 for length in lengths):
        sys.exit("The corrected film is not as long as the original")
    phone.check_health()
    for key in saved(FILMS):
        adb("content", "delete", "--uri", f"{FILMS}/{key}")


def show_overview():
    """Puts all screens, small, into the log, for those who can read it but not download the pictures."""
    shots = []
    for file in sorted(SHOTS.glob("*.png"), key=lambda f: f.stat().st_mtime):
        try:
            shot = Image.open(file).convert("RGB")
        except OSError:
            continue
        shot.thumbnail((216, 400))
        shots.append((file.stem, shot))
    print("Screens, from left to right:", " ".join(name for name, _ in shots))
    columns = 9
    for start in range(0, len(shots), columns):
        row = [shot for _, shot in shots[start:start + columns]]
        sheet = Image.new("RGB", (sum(s.width + 6 for s in row), max(s.height for s in row)), "red")
        left = 0
        for shot in row:
            sheet.paste(shot, (left, 0))
            left += shot.width + 6
        data = io.BytesIO()
        sheet.save(data, "JPEG", quality=55)
        text = base64.b64encode(data.getvalue()).decode()
        print(f"SHEET {start // columns}")
        for part in range(0, len(text), 4000):
            print("SHEET=" + text[part:part + 4000])


def main():
    new = sys.argv[1]
    old = sys.argv[2] if len(sys.argv) > 2 else None
    adb("settings", "put", "global", "heads_up_notifications_enabled", "0")
    print("Memory for one app:", adb("getprop", "dalvik.vm.heapgrowthlimit").strip(), "usually,", adb("getprop", "dalvik.vm.heapsize").strip(), "at most")
    make_photo()
    # New phones make films in 4K. Here that takes minutes, so it is done once.
    is_new = int(adb("getprop", "ro.build.version.sdk")) >= 33
    make_film("3840x2160" if is_new else "1920x1080")
    if old:
        update(old, new)
    else:
        print("No older release to update from")
        run("adb", "uninstall", APP)
        install(new)
    for how in [("ko-KR", "values-ko", False), ("en-US", "values", True)]:
        journey(*how)
        films(*how)
        if is_new:
            make_film("1920x1080")
            is_new = False
    print("The app people get works from the first start to saved photos and videos")


try:
    main()
finally:
    show_overview()
