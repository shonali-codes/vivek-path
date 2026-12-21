"""Talking-head reels from the Sadhak Bamakhyapa review clips.

    python3 SBK/make_reels.py              # build every reel in reels.json -> SBK/out/
    python3 SBK/make_reels.py R03 R07      # only these
    python3 SBK/make_reels.py R03 --still 2 10   # review frames -> SBK/build/stills/

Inputs:  SBK/src/<clip>.mp4 (raw phone clips, not committed),
         SBK/transcripts/<clip>.json (faster-whisper "small", word timestamps).
Each reel is a list of [clip, start, end] source ranges, played in order. Inside each range,
pauses longer than MAX_PAUSE are jump-cut out (detected from the audio, not the transcript),
and every other jump alternates a gentle punch-in. Captions are word-by-word from the
transcript, with the spelling fixes in reels.json applied.
Output: 1080x1920, 30 fps, H.264, AAC 192k, -14 LUFS.
"""
import json, os, re, subprocess, sys, wave
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
W, H, FPS = 1080, 1920, 30
MAX_PAUSE = 0.32      # silences longer than this are cut
PAD = 0.09            # breath kept either side of a cut
MIN_CLIP = 0.30
ZOOM = 1.13           # punch-in factor on alternate cuts
FACE_Y = 0.36         # vertical anchor of the punch-in (face sits ~1/3 down)
HOOK_T = 3.6
CTA_T = 3.0
GOLD = "&H3AC8FF&"    # ASS is BGR: #FFC83A
FONT = "Inter Display"
PROPER = {"God", "Bengal", "Bengali", "Bengalis", "Maa", "Ma", "Kali", "Tara", "Sadhak", "Satyajit", "Avengers",
          "Ramayana", "Bhagawan", "Bamacharan", "Sabyasachi", "Tarapith", "Prasad", "Ramprasadi", "Oh", "Siddha", "Purush", "Shri", "Mataji", "Ramakrishna"}

CFG = json.load(open(os.path.join(HERE, "reels.json")))
P = lambda *a: os.path.join(HERE, *a)

def run(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode:
        sys.exit(f"command failed: {' '.join(cmd)}\n{r.stderr[-3000:]}")
    return r

# ---------------------------------------------------------------- audio analysis
_env = {}
def envelope(clip):
    """dBFS per 10 ms frame of the clip's audio."""
    if clip not in _env:
        wav = P("build", f"{clip}.wav")
        if not os.path.exists(wav):
            os.makedirs(P("build"), exist_ok=True)
            run(["ffmpeg", "-v", "error", "-y", "-i", P("src", f"{clip}.mp4"), "-ac", "1", "-ar", "16000", wav])
        r = wave.open(wav); a = np.frombuffer(r.readframes(r.getnframes()), np.int16).astype(np.float32) / 32768
        n = len(a) // 160; fr = a[: n * 160].reshape(n, 160)
        db = 20 * np.log10(np.sqrt((fr ** 2).mean(1)) + 1e-9)
        # smooth over 50 ms so plosive gaps inside words don't count as pauses
        db = np.convolve(db, np.ones(5) / 5, mode="same")
        floor = np.percentile(db, 12); speech = np.percentile(db, 80)
        thr = max(floor + 0.35 * (speech - floor), -50)
        _env[clip] = (db, thr)
    return _env[clip]

def voiced_ranges(clip, a, b):
    """Split [a,b] into sub-ranges with long pauses removed."""
    db, thr = envelope(clip)
    i0, i1 = int(a * 100), int(b * 100)
    on = db[i0:i1] > thr
    out, cur = [], a
    i = 0
    while i < len(on):
        if not on[i]:
            j = i
            while j < len(on) and not on[j]: j += 1
            s, e = a + i / 100, a + j / 100
            if e - s > MAX_PAUSE and i > 0 and j < len(on):
                out.append([cur, s + PAD]); cur = e - PAD
            i = j
        else:
            i += 1
    out.append([cur, b + 0.12])
    return [r for r in out if r[1] - r[0] >= MIN_CLIP]

# ---------------------------------------------------------------- captions
def words(clip):
    d = json.load(open(P("transcripts", f"{clip}.json")))
    return [(w[0], w[1], w[2].strip(), k == 0) for s in d["segs"] for k, w in enumerate(s["w"])]

def norm(t): return re.sub(r"[^\w']", "", t.lower())

def apply_fixes(ws):
    fixes = [(f[0].split(), f[1]) for f in CFG["fixes"]]
    fixes.sort(key=lambda f: -len(f[0]))
    out, i = [], 0
    while i < len(ws):
        for pat, rep in fixes:
            n = len(pat)
            if [norm(w[2]) for w in ws[i:i + n]] == pat:
                trail = re.sub(r"^.*?([^\w']*)$", r"\1", ws[i + n - 1][2])
                out.append((ws[i][0], ws[i + n - 1][1], rep + trail, ws[i][3])); i += n; break
        else:
            out.append(ws[i]); i += 1
    return out

def chunk(ws):
    """Group words into caption lines of up to 3 words / ~16 chars."""
    chunks, cur = [], []
    for k, w in enumerate(ws):
        cur.append(w)
        nxt = ws[k + 1] if k + 1 < len(ws) else None
        chars = sum(len(x[2]) + 1 for x in cur)
        if (nxt is None or len(cur) >= 3 or chars + len(nxt[2]) > 17
                or re.search(r"[.,?!]$", w[2]) or nxt[0] - w[1] > 0.35 or nxt[3]):
            chunks.append(cur); cur = []
    return chunks

def ts(t):
    t = max(t, 0); cs = int(round(t * 100))
    return f"{cs // 360000}:{cs // 6000 % 60:02d}:{cs // 100 % 60:02d}.{cs % 100:02d}"

def esc(t): return t.replace("{", "(").replace("}", ")")

def hook_text(s):
    s = esc(s).replace("\n", "\\N")
    return re.sub(r"\*(.+?)\*", lambda m: "{\\c" + GOLD + "}" + m.group(1) + "{\\c&HFFFFFF&}", s)

def ass(reel, caps, dur):
    head = f"""[Script Info]
ScriptType: v4.00+
PlayResX: {W}
PlayResY: {H}
WrapStyle: 2
ScaledBorderAndShadow: yes

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: Cap,{FONT} Black,84,&H00FFFFFF,&H00FFFFFF,&H00000000,&H90000000,0,0,0,0,100,100,0,0,1,7,3,5,60,60,0,1
Style: Hook,{FONT} Black,74,&H00FFFFFF,&H00FFFFFF,&H28000000,&H00000000,0,0,0,0,100,100,0,0,3,26,0,8,70,70,330,1
Style: Tag,{FONT} SemiBold,30,&H40FFFFFF,&H00FFFFFF,&H80000000,&H00000000,0,0,0,0,100,100,4,0,1,2,0,8,60,60,250,1
Style: Cta,{FONT} ExtraBold,62,&H00FFFFFF,&H00FFFFFF,&H28000000,&H00000000,0,0,0,0,100,100,0,0,3,24,0,8,70,70,420,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
"""
    ev = []
    ev.append(f"Dialogue: 0,{ts(HOOK_T)},{ts(reel.get('_tag_end', dur))},Tag,,0,0,0,,{{\\fad(400,0)}}{CFG['tag']}")
    ev.append(f"Dialogue: 2,{ts(0)},{ts(HOOK_T)},Hook,,0,0,0,,"
              f"{{\\fad(0,250)\\fscx86\\fscy86\\t(0,160,\\fscx100\\fscy100)}}{hook_text(reel['hook'])}")
    cpos = f"\\an5\\pos(540,{reel['cta_y']})" if reel.get("cta_y") else ""
    ev.append(f"Dialogue: 2,{ts(dur - CTA_T)},{ts(dur)},Cta,,0,0,0,,"
              f"{{{cpos}\\fad(250,0)\\fscx86\\fscy86\\t(0,160,\\fscx100\\fscy100)}}{hook_text(reel['cta'])}")
    for c in caps:
        for k, w in enumerate(c):
            s = w[0]; e = c[k + 1][0] if k + 1 < len(c) else w[3]
            parts = []
            for j, x in enumerate(c):
                t = esc(re.sub(r"[,.;:]+$", "", x[2]))
                if j == k:
                    t = "{\\c" + GOLD + "\\fscx108\\fscy108}" + t + "{\\c&HFFFFFF&\\fscx100\\fscy100}"
                parts.append(t)
            pop = "\\fscx94\\fscy94\\t(0,90,\\fscx100\\fscy100)" if k == 0 else ""
            ev.append(f"Dialogue: 1,{ts(s)},{ts(e)},Cap,,0,0,0,,{{\\pos(540,1390){pop}}}{' '.join(parts)}")
    return head + "\n".join(ev) + "\n"

# ---------------------------------------------------------------- build
def plan(reel):
    """-> list of sub-clips (clip, a, b, zoom, out_start) and caption chunks in output time."""
    subs, t, n = [], 0.0, 0
    for clip, a, b in reel["segs"]:
        for ra, rb in voiced_ranges(clip, a, b):
            subs.append(dict(clip=clip, a=ra, b=rb, zoom=ZOOM if n % 2 else 1.0, t=t))
            t += rb - ra; n += 1
    dur = t
    ws = []
    for clip, a, b in reel["segs"]:
        mine = [s for s in subs if s["clip"] == clip and a - 0.2 <= s["a"] and s["b"] <= b + 0.3]
        def m(x, start):
            for s in mine:
                if s["a"] <= x <= s["b"]: return s["t"] + x - s["a"]
            if start:
                nxt = [s for s in mine if s["a"] > x]
                return nxt[0]["t"] if nxt else None
            prv = [s for s in mine if s["b"] < x]
            return prv[-1]["t"] + prv[-1]["b"] - prv[-1]["a"] if prv else None
        first = True
        for ws0, we0, txt, new in words(clip):
            if ws0 >= a - 0.05 and we0 <= b + 0.3 and ws0 < b:
                s0, e0 = m(ws0, True), m(min(we0, b), False)
                if s0 is None or e0 is None: continue
                ws.append((s0, max(e0, s0 + 0.12), txt, new or first)); first = False
    ws = apply_fixes(ws)
    for k in range(1, len(ws)):            # whisper capitalises segment starts mid-sentence
        t = ws[k][2]
        if (t[:1].isupper() and t[1:] == t[1:].lower() and not re.search(r"[.?!]$", ws[k - 1][2])
                and re.sub(r"[^\w]", "", t.split("'")[0]) not in PROPER and not t.startswith("I'") and t.rstrip(",.") != "I"):
            ws[k] = (ws[k][0], ws[k][1], t.lower(), ws[k][3])
    if ws: ws[0] = (ws[0][0], ws[0][1], ws[0][2][:1].upper() + ws[0][2][1:], ws[0][3])
    caps = []
    for c in chunk(ws):
        end = c[-1][1] + 0.25
        caps.append([(w[0], w[1], w[2], end) for w in c])
    for i in range(len(caps) - 1):          # never overlap the next line
        nxt = caps[i + 1][0][0]
        caps[i] = [(w[0], w[1], w[2], min(w[3], nxt)) for w in caps[i]]
    return subs, caps, dur

def vf_for(zoom):
    f = f"scale={W}:{H}:force_original_aspect_ratio=increase:flags=lanczos,crop={W}:{H}"
    if zoom != 1.0:
        cw, ch = int(W / zoom) // 2 * 2, int(H / zoom) // 2 * 2
        f += f",crop={cw}:{ch}:{(W - cw) // 2}:{int((H - ch) * FACE_Y)},scale={W}:{H}:flags=lanczos"
    return f + f",setsar=1,fps={FPS},eq=contrast=1.05:saturation=1.10:gamma=1.02,unsharp=5:5:0.55"

def cutaway_times(reel, caps, dur, total):
    """reel["cutaways"]: [{"img", "from": phrase, "to": phrase | "end", "dur": s}] -> [(img, start, end)] in output time."""
    flat = [(w[0], w[1], norm(x)) for c in caps for w in c for x in w[2].split()]
    def find(phrase, after):
        ph = [norm(x) for x in phrase.split()]
        for i, w in enumerate(flat):
            if w[0] >= after and [x[2] for x in flat[i:i + len(ph)]] == ph:
                return flat[i][0], flat[i + len(ph) - 1][1]
        sys.exit(f"{reel['id']}: cutaway phrase not found: {phrase!r}")
    out, after = [], 0.0
    for c in reel.get("cutaways", []):
        a, _ = find(c["from"], after)
        if c.get("to") == "end": b = total
        elif "to" in c: b = find(c["to"], a)[1] + 0.15
        else: b = a + c.get("dur", 2.5)
        out.append((c["img"], max(a - 0.05, 0), min(b, total))); after = a
    return out

def build(reel, stills=None):
    rid = reel["id"]; bd = P("build", rid); os.makedirs(bd, exist_ok=True)
    subs, caps, dur = plan(reel)
    open(os.path.join(bd, "captions.ass"), "w").write(ass(reel, caps, dur))
    open(os.path.join(bd, "captions.txt"), "w").write(
        "\n".join(f"{c[0][0]:6.2f}  " + " ".join(w[2] for w in c) for c in caps) + "\n")
    lst = []
    for k, s in enumerate(subs):
        out = os.path.join(bd, f"part{k:03d}.mkv"); lst.append(out)
        d = s["b"] - s["a"]
        run(["ffmpeg", "-v", "error", "-y", "-ss", f"{s['a']:.3f}", "-t", f"{d:.3f}", "-i", P("src", f"{s['clip']}.mp4"),
             "-vf", vf_for(s["zoom"]),
             "-af", f"aresample=48000,afade=t=in:d=0.015,afade=t=out:st={max(d - 0.03, 0):.3f}:d=0.03",
             "-c:v", "libx264", "-preset", "veryfast", "-crf", "14", "-pix_fmt", "yuv420p",
             "-c:a", "pcm_s16le", "-ar", "48000", "-ac", "1", out])
    with open(os.path.join(bd, "parts.txt"), "w") as f:
        f.writelines(f"file '{x}'\n" for x in lst)
    cat = os.path.join(bd, "cut.mkv")
    run(["ffmpeg", "-v", "error", "-y", "-f", "concat", "-safe", "0", "-i", os.path.join(bd, "parts.txt"), "-c", "copy", cat])
    dur = float(run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", cat]).stdout)
    open(os.path.join(bd, "captions.ass"), "w").write(ass(reel, caps, dur))

    hold = reel.get("hold", 0.0)
    total = dur + hold
    cuts = cutaway_times(reel, caps, dur, total)
    ends = [a for (_, a, b) in cuts if b >= total - 0.05]
    if ends: reel["_tag_end"] = ends[0]
    open(os.path.join(bd, "captions.ass"), "w").write(ass(reel, caps, total))

    pre = "highpass=f=80,afftdn=nf=-32,acompressor=threshold=-22dB:ratio=3:attack=5:release=90:makeup=2"
    meas = run(["ffmpeg", "-hide_banner", "-i", cat, "-vn", "-af", pre + ",loudnorm=I=-14:TP=-1.5:LRA=9:print_format=json",
                "-f", "null", "-"]).stderr
    m = json.loads(meas[meas.rfind("{"):meas.rfind("}") + 1])
    ln = (f"loudnorm=I=-14:TP=-1.5:LRA=9:measured_I={m['input_i']}:measured_TP={m['input_tp']}:"
          f"measured_LRA={m['input_lra']}:measured_thresh={m['input_thresh']}:offset={m['target_offset']}:linear=true")
    assp = os.path.join(bd, "captions.ass").replace(":", r"\:")
    inputs = ["-i", cat]
    vf = [f"[0:v]tpad=stop_mode=clone:stop_duration={hold:.3f}[b0]" if hold else "[0:v]null[b0]"]
    for k, (img, a, b) in enumerate(cuts, 1):
        inputs += ["-loop", "1", "-framerate", str(FPS), "-t", f"{total:.3f}", "-i", P(img)]
        fade = f"fade=t=in:st={a:.3f}:d=0.25:alpha=1" + (f",fade=t=out:st={b - 0.25:.3f}:d=0.25:alpha=1" if b < total - 0.05 else "")
        vf.append(f"[{k}:v]scale=w='{W}*(1+0.05*max(t-{a:.3f},0)/{max(b - a, 0.1):.3f})':h=-2:eval=frame,"
                  f"crop={W}:{H},setsar=1,format=yuva420p,{fade}[c{k}];"
                  f"[b{k-1}][c{k}]overlay=enable='between(t,{a:.3f},{b:.3f})':shortest=1[b{k}]")
    n = len(cuts)
    fc = (";".join(vf) + f";[b{n}]ass='{assp}'[v];color=c=0xFFC83A:s={W}x10:r={FPS}[bar];"
          f"[v][bar]overlay=x='-w+w*t/{total:.3f}':y=0:shortest=1[vo];"
          f"[0:a]{pre},{ln},aresample=48000" + (f",apad=pad_dur={hold:.3f}" if hold else "") + "[ao]")
    os.makedirs(P("out"), exist_ok=True)
    if stills:
        sd = P("build", "stills"); os.makedirs(sd, exist_ok=True)
        for t in stills:
            run(["ffmpeg", "-v", "error", "-y", *inputs, "-filter_complex", fc.split(";[0:a]")[0], "-map", "[vo]",
                 "-ss", str(t), "-frames:v", "1", os.path.join(sd, f"{rid}_{t}.jpg")])
        return
    out = P("out", f"SBK-{rid}_{reel['slug']}.mp4")
    run(["ffmpeg", "-v", "error", "-y", *inputs, "-filter_complex", fc, "-map", "[vo]", "-map", "[ao]",
         "-c:v", "libx264", "-preset", "slow", "-crf", "19", "-maxrate", "8M", "-bufsize", "16M",
         "-profile:v", "high", "-pix_fmt", "yuv420p", "-r", str(FPS), "-t", f"{total:.3f}",
         "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-movflags", "+faststart", out])
    dur = total
    for x in lst: os.remove(x)
    print(f"{rid}  {dur:5.1f}s  {len(subs)} cuts  -> {os.path.relpath(out, os.getcwd())}", flush=True)

if __name__ == "__main__":
    args = sys.argv[1:]; stills = None
    if "--still" in args:
        i = args.index("--still"); stills = args[i + 1:]; args = args[:i]
    ids = set(args)
    for r in CFG["reels"]:
        if not ids or r["id"] in ids:
            build(r, stills)
