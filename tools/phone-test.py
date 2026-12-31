"""Installs the APK on an emulated phone, uses it like a person would, and saves screenshots.

Usage: python3 tools/phone-test.py app.apk report-folder
"""
import os, pathlib, re, subprocess, sys, time
import xml.etree.ElementTree as ET

apk, out = sys.argv[1], pathlib.Path(sys.argv[2]); out.mkdir(exist_ok=True)
sdk = pathlib.Path(os.environ["ANDROID_HOME"]); APP = "com.periovoice.ai"
os.environ["ANDROID_AVD_HOME"] = str(pathlib.Path.home() / ".android/avd"); pathlib.Path(os.environ["ANDROID_AVD_HOME"]).mkdir(parents=True, exist_ok=True)
log = open(out / "steps.txt", "w")
failed = []
def note(*a): print(*a, flush=True); print(*a, file=log, flush=True)
def run(*a, **k): return subprocess.run([str(x) for x in a], capture_output=True, text=True, errors="replace", **k)
def adb(*a, **k): return run(sdk / "platform-tools/adb", *a, **k)
def sh(c): return adb("shell", c).stdout.strip()

tools = sdk / "cmdline-tools/latest/bin"; image = "system-images;android-34;default;x86_64"
r = run(tools / "sdkmanager", "emulator", "platform-tools", image, input="y\n" * 20); note("sdk", r.returncode, r.stderr[-300:])
r = run(tools / "avdmanager", "create", "avd", "-f", "-n", "t", "-k", image, "-d", "pixel_5", input="no\n"); note("avd", r.returncode, r.stderr[-300:])
emu = subprocess.Popen([str(sdk / "emulator/emulator"), "-avd", "t", "-no-window", "-gpu", "swiftshader_indirect", "-no-snapshot", "-no-boot-anim", "-memory", "4096"], stdout=open(out / "emulator.txt", "w"), stderr=subprocess.STDOUT)
adb("wait-for-device", timeout=300)
for _ in range(150):
    if sh("getprop sys.boot_completed") == "1": break
    time.sleep(2)
time.sleep(8); adb("root"); time.sleep(3); adb("wait-for-device")
r = adb("install", "-g", apk); note("install", r.stdout.strip(), r.stderr.strip()[-300:])

def nodes():
    for _ in range(4):
        sh("uiautomator dump /sdcard/w.xml"); x = sh("cat /sdcard/w.xml")
        try: return list(ET.fromstring(x[x.index("<?xml"):]).iter("node"))
        except Exception: time.sleep(1)
    return []
def tap(text, last=False):
    for turn in range(8):
        seen = nodes()
        hit = [n for n in seen if text in (n.get("text"), n.get("content-desc"))] or [n for n in seen if len(text) > 2 and (n.get("text") or "").startswith(text)]
        if hit:
            a, b, c, d = map(int, re.findall(r"\d+", (hit[-1] if last else hit[0]).get("bounds"))); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(0.8); return True
        if turn > 1: sh("input swipe 540 1800 540 900 250")
        time.sleep(0.7)
    note("!! not found:", text); failed.append(text); return False
def words(): return " | ".join(n.get("text") for n in nodes() if n.get("text"))
def shot(name):
    time.sleep(0.8); p = subprocess.run([str(sdk / "platform-tools/adb"), "exec-out", "screencap", "-p"], capture_output=True); (out / f"{name}.png").write_bytes(p.stdout)
def start(): sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(4)

start(); note("first screen:", words())
# Screenshots are blocked by default to protect patients; allow them for this test only.
sh("am force-stop " + APP); uid = sh(f"stat -c %u /data/data/{APP}")
sh(f"""mkdir -p /data/data/{APP}/shared_prefs; echo '<?xml version="1.0" encoding="utf-8"?><map><boolean name="secure" value="false"/></map>' > /data/data/{APP}/shared_prefs/settings.xml; chown -R {uid}:{uid} /data/data/{APP}/shared_prefs; restorecon -R /data/data/{APP}""")
start(); shot("1-patients")
tap("Add a sample patient"); time.sleep(1); shot("2-sample"); tap("2 Dec"); time.sleep(1.5); shot("3-chart")
for k in "324": tap(k)
note("keypad:", words()); shot("4-keypad"); tap("Undo")
tap("Start listening"); 
for _ in range(20):
    w = words()
    if "Listening on this phone" in w or "could not" in w or "stopped" in w: break
    time.sleep(1.5)
note("mic:", w); shot("5-mic"); tap("Stop listening")
tap("Tooth details"); shot("6-tooth"); tap("CANCEL")
tap("Diagnosis"); time.sleep(1); note("diagnosis:", words()); shot("7-diagnosis")
tap("Share PDF"); time.sleep(4); shot("8-share"); adb("pull", f"/data/data/{APP}/cache/share", out / "share"); sh("input keyevent 4"); time.sleep(1)
tap("Settings"); shot("9-settings"); tap("My own colour theme"); time.sleep(1); shot("9b-own-colour"); tap("Light"); tap("Tinted"); time.sleep(1); tap("Chart"); time.sleep(1); shot("9c-light")
tap("Settings"); tap("Patients"); shot("9d-credit"); tap("Settings"); tap("In colour"); tap("White"); sh("input swipe 540 900 540 1900 200"); time.sleep(1); tap("Mint theme"); time.sleep(1); tap("Chart"); time.sleep(1); shot("10-mint")
sh("am force-stop " + APP); start(); note("after restart:", words()); shot("11-restart")
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); shot("12-landscape")
head = sh(f"head -c 15 /data/data/{APP}/no_backup/charts.db | od -An -c"); note("database starts with:", head); note("plain SQLite header:", "S   Q   L   i   t   e" in head)
crash = adb("logcat", "-d", "-b", "crash").stdout; (out / "crash.txt").write_text(crash); note("crashes:", crash.count("FATAL EXCEPTION") + crash.count("*** ***"))
(out / "logcat.txt").write_text("\n".join(l for l in adb("logcat", "-d").stdout.splitlines() if "HirojPerio" in l or "vosk" in l.lower() or "AndroidRuntime" in l or "VoskAPI" in l)[-60000:])
emu.terminate()
note("missing:", failed)
sys.exit(1 if APP in crash or failed else 0)
