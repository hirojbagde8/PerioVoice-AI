"""Speaks the voice commands with synthetic voices and checks that the packed speech model and the
command engine understand them.

Uses CMU Flite voices built from Indian English and other speakers (festvox.org). Synthetic speech in a
quiet file is easier than a clinic, so treat the score as a check that nothing broke, not as clinical accuracy.
"""
import json, pathlib, random, subprocess, sys, urllib.request, wave, zipfile
import vosk

root = pathlib.Path(__file__).resolve().parent.parent
work = pathlib.Path("/tmp/voice-check"); work.mkdir(exist_ok=True)
vosk.SetLogLevel(-1); random.seed(3)
grammar = json.loads((root / "app/src/main/assets/speech-grammar.json").read_text())
name = "vosk-model-small-en-us-0.15"
zipfile.ZipFile(root / ".models" / f"{name}.zip").extractall(work); model = vosk.Model(str(work / name))
unknown = {w for p in grammar for w in p.split() if w != "[unk]" and model.vosk_model_find_word(w) < 0}
if unknown: sys.exit(f"Words the speech model does not know: {unknown}")

DIGITS = "one two three four five six seven".split()
SAY = ["one two three", "three two four"] + [" ".join(random.choices(DIGITS, k=3)) for _ in range(10)] + """tooth one six;tooth two seven five three six;number four six;recession two one two;recession minus one zero one
bleeding;bleeding mesial;bleeding mesial distal;buccal;palatal;lingual;pus distal;suppuration mesial;plaque all;clear bleeding;furcation two;furcation mesial one;mobility one;width four
missing;implant;correction distal five;correction mesial four;next;back;skip;undo;repeat;yes;no;stop;eleven two three""".replace("\n", ";").split(";")
# Flite guesses these words from spelling, so spell them the way they are said.
SOUND = {"mesial": "meezial", "buccal": "buckle", "palatal": "palla tul", "lingual": "ling gwul", "furcation": "fur cation", "plaque": "plack"}

def speech(text, voice):
    for a, b in SOUND.items(): text = text.replace(a, b)
    subprocess.run(["flite", "-voice", voice, "--setf", "duration_stretch=1.05", "-t", text, "-o", str(work / "a.wav")], check=True, capture_output=True)
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(work / "a.wav"), "-af", "adelay=300,apad=pad_dur=0.6", "-ar", "16000", "-ac", "1", str(work / "b.wav")], check=True)
    with wave.open(str(work / "b.wav")) as w: return w.readframes(w.getnframes())

ENGINE = r"""const m={exports:{}},fs=require('fs');new Function('module',fs.readFileSync('web/index.html','utf8').match(/<script id="core">([\s\S]*?)<\/script>/)[1])(m);
const P=m.exports,s=new P.Session(P.newExam('a','b','c'),{}),t=x=>{try{return s.tokens(x).join(' ')}catch(e){return'!'+e.message}};console.log(JSON.stringify(JSON.parse(fs.readFileSync(0,'utf8')).map(p=>p.map(t))))"""

voices = [("slt", "US"), ("rms", "US")]
for v in ("axb", "aup", "gka", "ksp"):
    f = work / f"{v}.flitevox"
    try:
        if not f.exists(): urllib.request.urlretrieve(f"http://www.festvox.org/flite/packed/flite-2.0/voices/cmu_us_{v}.flitevox", f)
        voices.append((str(f), "Indian"))
    except Exception as e: print("Voice not available:", v, e)
total = good = 0
for voice, kind in voices:
    pairs = []
    for text in SAY:
        r = vosk.KaldiRecognizer(model, 16000, json.dumps(grammar)); r.AcceptWaveform(speech(text, voice))
        pairs.append([text, json.loads(r.FinalResult())["text"]])
    out = json.loads(subprocess.run(["node", "-e", ENGINE], cwd=root, input=json.dumps(pairs), capture_output=True, text=True, check=True).stdout)
    ok = sum(a == b for a, b in out); total += len(SAY); good += ok
    print(f"{kind} voice {pathlib.Path(voice).stem}: {ok} of {len(SAY)}", [f"{t} -> {g}" for (t, g), (a, b) in zip(pairs, out) if a != b])
print(f"Understood {good} of {total} ({good * 100 // total}%)")
sys.exit(0 if good >= total * 0.85 else "Voice understanding dropped below 85%")
