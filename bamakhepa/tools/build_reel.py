"""Build the hooked reel in one ffmpeg pass:  [hook segment] + [full video from 0:00].

usage:
  python3 tools/build_reel.py                      # hook = rank 1 in hooks.json
  python3 tools/build_reel.py --rank 2             # hook = rank 2
  python3 tools/build_reel.py --hook 1:23.4-1:30.1 # override with your own timestamps (s or m:ss)
  python3 tools/build_reel.py --captions           # also write reel_hooked_captioned.mp4
"""
import argparse, json, os, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(ROOT, "INPUT.mp4")
WORDS = os.path.join(ROOT, "INPUT.words.en.json")
HOOKS = os.path.join(ROOT, "hooks.json")
BUILD = os.path.join(ROOT, "build")
FONT = "Noto Sans Bengali"

# The source is 418x742 (portrait via rotation metadata). The grade below crops 720x1280 out of a
# 1.12x zoom, so it needs a ~720x1280 frame going in: NORMALIZE brings the source up to that first.
NORMALIZE = "scale=720:1280:flags=lanczos,setsar=1"
GRADE = ("scale=round(iw*1.12/2)*2:round(ih*1.12/2)*2,crop=720:1280:(in_w-720)/2:(in_h-1280)*0.42,"
         "eq=contrast=1.06:brightness=-0.008:saturation=0.90:gamma=0.98,"
         "colorbalance=rs=0.03:bs=-0.04:rm=0.02:bm=-0.03:rh=0.03:bh=-0.05,"
         "vignette=PI/4.6,unsharp=5:5:0.4")
AUDIO = "highpass=f=80,acompressor=threshold=-18dB:ratio=3:attack=10:release=200,loudnorm=I=-16:TP=-1.5:LRA=11"

HOOK_BN = "'সাধক বামাক্ষ্যাপা' নিয়ে একটা কথা বলব,\\Nযেটা কেউ বলছে না।"
HOOK_EN = "One thing about this film no one is talking about."

ASS_HEAD = """[Script Info]
ScriptType: v4.00+
PlayResX: 720
PlayResY: 1280
WrapStyle: 0
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: HookBN,{font},44,&H00FFFFFF,&H00FFFFFF,&H00101010,&H90000000,-1,0,0,0,100,100,0,0,1,5,2,8,24,24,118,1
Style: HookEN,Noto Sans,30,&H00FFFFFF,&H00FFFFFF,&H00101010,&H90000000,-1,0,0,0,100,100,0,0,1,4,2,8,24,24,232,1
Style: Cap,Noto Sans,58,&H00FFFFFF,&H00FFFFFF,&H00101010,&H90000000,-1,0,0,0,100,100,0,0,1,5,2,2,60,60,300,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
FIXES = {"shadug": "Sadhak", "shadok": "Sadhak", "khyapa": "Khepa"}
SAFFRON = "&H003399FF&"   # #FF9933 in ASS BGR


def ts(t):
    t = max(0.0, t)
    h, r = divmod(t, 3600); m, s = divmod(r, 60)
    return f"{int(h)}:{int(m):02d}:{s:05.2f}"


def parse_t(s):
    s = s.strip()
    if ":" in s:
        m, sec = s.split(":"); return int(m) * 60 + float(sec)
    return float(s)


def esc_path(p):  # for use inside an ffmpeg filter argument
    return p.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\\'")


def all_words():
    d = json.load(open(WORDS, encoding="utf-8"))
    ws = [dict(w) for s in d["segments"] for w in s["words"] if w["word"]]
    for w in ws:  # Whisper's spellings of the film's title
        core = w["word"].strip(".,?!").lower()
        tail = w["word"][len(w["word"].rstrip(".,?!")):]
        if core in FIXES:
            w["word"] = FIXES[core] + tail
    return ws


def hook_ass(dur):
    a = ASS_HEAD.format(font=FONT)
    fade = "{\\fad(180,220)\\q2}"
    a += f"Dialogue: 1,{ts(0)},{ts(dur)},HookBN,,0,0,0,,{fade}{HOOK_BN}\n"
    a += f"Dialogue: 1,{ts(0)},{ts(dur)},HookEN,,0,0,0,,{fade}{HOOK_EN}\n"
    return a


def caption_events(words, offset, t0, t1):
    """2-3 word chunks for words inside [t0, t1) of the source, shifted to reel time by offset.
    The word being spoken is saffron, the others white."""
    ws = [w for w in words if w["start"] >= t0 - 0.05 and w["end"] <= t1 + 0.05]
    chunks, cur = [], []
    for w in ws:
        # break on a pause, after punctuation, or at 3 words
        if cur and (w["start"] - cur[-1]["end"] > 0.6 or len(cur) == 3):
            chunks.append(cur); cur = []
        cur.append(w)
        if w["word"][-1] in "।,?!.;:" and len(cur) >= 2:
            chunks.append(cur); cur = []
    if cur:
        chunks.append(cur)
    out = []
    for ci, ch in enumerate(chunks):
        nxt = chunks[ci + 1][0]["start"] if ci + 1 < len(chunks) else ch[-1]["end"] + 0.4
        chunk_end = min(ch[-1]["end"] + 0.4, nxt)
        for i, w in enumerate(ch):
            st = w["start"] if i else ch[0]["start"]
            en = ch[i + 1]["start"] if i + 1 < len(ch) else chunk_end
            if en <= st:
                continue
            txt = " ".join(("{\\c" + SAFFRON + "}" + x["word"] + "{\\c&H00FFFFFF&}") if j == i else x["word"]
                           for j, x in enumerate(ch))
            out.append(f"Dialogue: 0,{ts(st - t0 + offset)},{ts(en - t0 + offset)},Cap,,0,0,0,,{txt}\n")
    return out


def run(cmd):
    print(" ".join(cmd) if len(" ".join(cmd)) < 400 else cmd[:6], flush=True)
    subprocess.run(cmd, check=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--hook", help="start-end, e.g. 83.4-90.1 or 1:23.4-1:30.1")
    ap.add_argument("--rank", type=int, default=1)
    ap.add_argument("--captions", action="store_true")
    ap.add_argument("--out", default=os.path.join(ROOT, "reel_hooked.mp4"))
    a = ap.parse_args()

    if a.hook:
        h0, h1 = (parse_t(x) for x in a.hook.split("-"))
    else:
        h = next(x for x in json.load(open(HOOKS, encoding="utf-8")) if x["rank"] == a.rank)
        h0, h1 = h["start"], h["end"]
    dur = h1 - h0
    if not 4.5 <= dur <= 9.0:
        print(f"warning: hook is {dur:.2f}s (target 5-8s)", file=sys.stderr)
    print(f"hook: {h0:.2f}-{h1:.2f} ({dur:.2f}s)")

    os.makedirs(BUILD, exist_ok=True)
    ass = os.path.join(BUILD, "hook_text.ass")
    open(ass, "w", encoding="utf-8").write(hook_ass(dur))

    # Input 0 = hook (accurate seek), input 1 = full video. Two inputs instead of split/trim, so
    # ffmpeg never has to buffer minutes of frames while it waits for the hook.
    fc = (f"[0:v]{NORMALIZE},fps=30,setpts=PTS-STARTPTS[hv];"
          f"[1:v]{NORMALIZE},fps=30,setpts=PTS-STARTPTS[mv];"
          f"[0:a]aresample=48000,asetpts=PTS-STARTPTS,afade=t=out:st={dur - 0.04:.3f}:d=0.04[ha];"
          f"[1:a]aresample=48000,asetpts=PTS-STARTPTS,afade=t=in:d=0.04[ma];"
          f"[hv][ha][mv][ma]concat=n=2:v=1:a=1[cv][ca];"
          f"[cv]{GRADE},ass='{esc_path(ass)}':shaping=complex,format=yuv420p[vout];"
          f"[ca]{AUDIO},aresample=48000[aout]")
    enc = ["-c:v", "libx264", "-preset", "medium", "-crf", "20", "-pix_fmt", "yuv420p",
           "-profile:v", "high", "-c:a", "aac", "-b:a", "160k", "-ar", "48000", "-movflags", "+faststart"]
    run(["ffmpeg", "-y", "-hide_banner", "-loglevel", "warning", "-stats",
         "-ss", f"{h0:.3f}", "-t", f"{dur:.3f}", "-i", SRC, "-i", SRC,
         "-filter_complex", fc, "-map", "[vout]", "-map", "[aout]", *enc, a.out])
    json.dump({"hook_start": h0, "hook_end": h1, "hook_dur": dur},
              open(os.path.join(BUILD, "reel_meta.json"), "w"), indent=1)

    if a.captions:
        words = all_words()
        src_dur = float(subprocess.check_output(["ffprobe", "-v", "error", "-show_entries", "format=duration",
                                                 "-of", "csv=p=0", SRC]).decode())
        ev = caption_events(words, 0.0, h0, h1) + caption_events(words, dur, 0.0, src_dur + 1)
        cass = os.path.join(BUILD, "captions.ass")
        open(cass, "w", encoding="utf-8").write(ASS_HEAD.format(font=FONT) + "".join(ev))
        cap_out = os.path.splitext(a.out)[0] + "_captioned.mp4"
        run(["ffmpeg", "-y", "-hide_banner", "-loglevel", "warning", "-stats", "-i", a.out,
             "-vf", f"ass='{esc_path(cass)}':shaping=complex,format=yuv420p", "-c:a", "copy", *enc[:8],
             "-movflags", "+faststart", cap_out])


if __name__ == "__main__":
    main()
