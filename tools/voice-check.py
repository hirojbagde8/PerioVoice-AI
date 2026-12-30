"""Checks the packed speech models against the dental vocabulary.

1. Which of our words each model knows. Every meaning needs at least one known word.
2. Whether synthetic speech is recognised with the constrained grammar.
Synthetic voices are not dentists in a noisy clinic, so this finds broken words, not real-world accuracy.
"""
import json, pathlib, subprocess, sys, wave, zipfile
import vosk

root = pathlib.Path(__file__).resolve().parent.parent
vosk.SetLogLevel(-1)
js = r"""const h=require('fs').readFileSync('web/index.html','utf8');const m={exports:{}};
const src=h.match(/<script id="core">([\s\S]*?)<\/script>/)[1].replace('return{UPPER','return{SPOKEN,WORDS,UPPER');
new Function('module',src)(m);console.log(JSON.stringify({spoken:m.exports.SPOKEN,hints:m.exports.HINTS,words:[...m.exports.WORDS]}))"""
v = json.loads(subprocess.run(["node", "-e", js], cwd=root, capture_output=True, text=True, check=True).stdout)
meaning = dict(v["words"])
kotlin = (root / "app/src/main/java/com/periovoice/core/Voice.kt").read_text()
for w in v["hints"]:
    assert f'"{w}"' in kotlin, f"{w} is missing from Voice.kt"
grammar = v["hints"] + ["twenty", "thirty", "forty"]

SAY = ["three two four", "tooth one six", "tooth two seven five three six", "tooth four six", "six three seven", "recession two one two", "recession minus one zero one",
       "bleeding", "bleeding mesial distal", "buccal", "palatal", "lingual", "pus distal", "suppuration", "plaque all", "clear bleeding", "furcation two", "furcation mesial one",
       "mobility one", "width four", "missing", "implant", "correction distal five", "next", "previous", "skip", "undo", "repeat", "yes", "no", "stop", "five four five",
       "eight three nine", "one two one", "seven six eight", "cheek", "tongue", "palate", "fork two", "front three", "rear four", "ten four six"]
VOICES = {"model-en-in": ["en-gb-x-rp", "en-us"], "model-en-us": ["en-us", "en-gb-x-rp"]}

def speech(text, voice):
    subprocess.run(["espeak-ng", "-v", voice, "-s", "135", "-w", "/tmp/a.wav", text], check=True)
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", "/tmp/a.wav", "-af", "adelay=300,apad=pad_dur=0.6", "-ar", "16000", "-ac", "1", "/tmp/b.wav"], check=True)
    with wave.open("/tmp/b.wav") as w:
        return w.readframes(w.getnframes())

def means(t):
    return [m for m in (meaning.get(w, w) for w in t.split()) if m != "FILL"]

bad = False
for folder, zipname in (("model-en-in", "vosk-model-small-en-in-0.4"), ("model-en-us", "vosk-model-small-en-us-0.15")):
    zipfile.ZipFile(root / ".models" / f"{zipname}.zip").extractall("/tmp/models")
    model = vosk.Model(f"/tmp/models/{zipname}")
    unknown = [w for w in grammar if model.vosk_model_find_word(w) < 0]
    print(f"== {folder}\nNot in this model's dictionary: {', '.join(unknown) or 'none'}")
    for k, words in v["spoken"].items():
        if all(w in unknown for w in words.split()):
            print(f"!! No word left for {k}"); bad = True
    for voice in VOICES[folder]:
        ok = 0; misses = []
        for text in SAY:
            r = vosk.KaldiRecognizer(model, 16000, json.dumps(grammar + ["[unk]"])); r.SetWords(True)
            r.AcceptWaveform(speech(text, voice)); got = json.loads(r.FinalResult())["text"]
            if means(got) == means(text): ok += 1
            else: misses.append(f"{text} -> {got or '(nothing)'}")
        print(f"Voice {voice}: {ok} of {len(SAY)} phrases understood")
        for m in misses: print("   ", m)
sys.exit(1 if bad else 0)
