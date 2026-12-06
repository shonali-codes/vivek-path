"""Word-level Bengali transcription with faster-whisper.
usage: python3 transcribe.py INPUT.mp4 OUT.json [model] [language|auto]"""
import json, subprocess, sys
import numpy as np
from faster_whisper import WhisperModel

src, out = sys.argv[1], sys.argv[2]
model_name = sys.argv[3] if len(sys.argv) > 3 else "large-v3"
lang = sys.argv[4] if len(sys.argv) > 4 else "bn"
lang = None if lang == "auto" else lang
model = WhisperModel(model_name, device="cpu", compute_type="int8", cpu_threads=4)
pcm = subprocess.run(["ffmpeg","-v","error","-i",src,"-ac","1","-ar","16000","-f","s16le","-"],
                     check=True, capture_output=True).stdout
audio = np.frombuffer(pcm, np.int16).astype(np.float32) / 32768.0
segs, info = model.transcribe(audio, language=lang, word_timestamps=True, beam_size=5,
                              vad_filter=True, condition_on_previous_text=False)
data = {"source": src, "model": model_name, "language": info.language,
        "duration": info.duration, "segments": []}
for s in segs:
    data["segments"].append({
        "start": round(s.start, 2), "end": round(s.end, 2), "text": s.text.strip(),
        "words": [{"start": round(w.start, 2), "end": round(w.end, 2),
                   "word": w.word.strip(), "prob": round(w.probability, 3)} for w in s.words]})
    print(f"[{s.start:7.2f}-{s.end:7.2f}] {s.text.strip()}", flush=True)
json.dump(data, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
