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

    def nodes(self):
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
                found.append((node.get("text") or node.get("content-desc") or "", (left, top, right, bottom)))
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
        print(run("adb", "logcat", "-d", "-b", "crash").stdout[-8000:])
        print("What the app noticed:")
        print(run("adb", "logcat", "-d", "-s", "Gyeol:W").stdout[-6000:])
        sys.exit(f"{self.name}: {pattern!r} did not appear. On screen: {[name for name, _ in seen if name]}")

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

    def tap(self, pattern, seconds=60, last=False):
        left, top, right, bottom = self.find(pattern, seconds, last)
        print(f"{self.name}: tap {pattern}")
        adb("input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    def scroll_to(self, pattern):
        for _ in range(6):
            if self.has(pattern):
                return
            width, height = self.screen
            adb("input", "swipe", str(width // 2), str(height * 7 // 10), str(width // 2), str(height * 4 // 10), "300")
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
    for _ in range(3):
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


def journey(language, folder, dark):
    """From the first start through automatic correction and the editor to saved photos, and back to them."""
    phone, words = Phone(f"{language}_{'dark' if dark else 'light'}"), Words(folder)
    adb("pm", "clear", APP)
    speak(language)
    grant()
    adb("logcat", "-c")
    phone.open()
    phone.find(words["welcome_title"])
    phone.shoot("welcome")
    phone.tap(words["welcome_later"])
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

    phone.slide(words["adjust_exposure"], 0.2)
    time.sleep(2)
    phone.shoot("darker")
    shown = light(preview())
    adb("input", "keyevent", "HOME")
    time.sleep(2)
    adb("am", "kill", APP)
    phone.open()
    phone.find(words["edit_histogram"], seconds=120)
    time.sleep(2)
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
    phone.find(words["video_saved"], seconds=900)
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
    phone.find(words["video_saved"], seconds=900)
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
