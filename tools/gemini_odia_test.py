"""
Feasibility test: can Gemini (1) understand spoken Odia and (2) speak Odia?

Uses only the Python standard library. Reads the key from the GEMINI_API_KEY
environment variable and never prints it.

Usage:
    py -3.12 tools/gemini_odia_test.py                    # TTS test, then round-trip
    py -3.12 tools/gemini_odia_test.py my_odia_clip.wav   # also test YOUR recording

Outputs go to tools/out/ (git-ignored).
"""
import base64
import json
import os
import struct
import sys
import urllib.error
import urllib.request

API_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
API_REVISION = "2026-05-20"          # from the current audio docs
TTS_MODEL = os.environ.get("TTS_MODEL", "gemini-3.8-flash-tts")
CHAT_MODEL = os.environ.get("CHAT_MODEL", "gemini-4-hydrogen")
VOICE = os.environ.get("VOICE", "Kore")

# "Hello, I am Aaryna. How are you today? The weather in Bhubaneswar is very nice."
ODIA_SENTENCE = "ନମସ୍କାର, ମୁଁ ଆର୍ଯ୍ୟନା। ଆପଣ ଆଜି କେମିତି ଅଛନ୍ତି? ଭୁବନେଶ୍ୱରରେ ପାଣିପାଗ ବହୁତ ଭଲ।"

OUT_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "out")
MIME_BY_EXT = {".wav": "audio/wav", ".mp3": "audio/mp3", ".m4a": "audio/m4a",
               ".ogg": "audio/ogg", ".flac": "audio/flac", ".aac": "audio/aac",
               ".webm": "audio/webm", ".opus": "audio/opus"}


def call_api(body: dict, name: str) -> dict:
    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        sys.exit("Set the GEMINI_API_KEY environment variable first.")
    req = urllib.request.Request(
        API_URL,
        data=json.dumps(body).encode("utf-8"),
        headers={"Content-Type": "application/json",
                 "x-goog-api-key": key,
                 "Api-Revision": API_REVISION},
        method="POST")
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            data = json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        sys.exit(f"[{name}] HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:2000]}")
    # Save raw response (minus big base64 blobs) for debugging.
    with open(os.path.join(OUT_DIR, f"{name}_response.json"), "w", encoding="utf-8") as f:
        json.dump(strip_blobs(data), f, ensure_ascii=False, indent=2)
    return data


def strip_blobs(obj):
    if isinstance(obj, dict):
        return {k: ("<base64 omitted>" if k == "data" and isinstance(v, str) and len(v) > 200
                    else strip_blobs(v)) for k, v in obj.items()}
    if isinstance(obj, list):
        return [strip_blobs(x) for x in obj]
    return obj


def find_content(obj, wanted_type):
    """Walk the response and yield every content item of the given type."""
    if isinstance(obj, dict):
        if obj.get("type") == wanted_type:
            yield obj
        for v in obj.values():
            yield from find_content(v, wanted_type)
    elif isinstance(obj, list):
        for x in obj:
            yield from find_content(x, wanted_type)


def response_text(data: dict) -> str:
    if isinstance(data.get("output_text"), str):
        return data["output_text"]
    return "\n".join(c.get("text", "") for c in find_content(data.get("steps", data), "text"))


def pcm_to_wav(pcm: bytes, rate=24000) -> bytes:
    header = b"RIFF" + struct.pack("<I", 36 + len(pcm)) + b"WAVEfmt " + struct.pack(
        "<IHHIIHH", 16, 1, 1, rate, rate * 2, 2, 16) + b"data" + struct.pack("<I", len(pcm))
    return header + pcm


def test_tts() -> str:
    print(f"\n=== TEST 2: Gemini TTS in Odia ({TTS_MODEL}, voice {VOICE}) ===")
    body = {
        "model": TTS_MODEL,
        "input": [{"type": "user_input",
                   "content": [{"type": "text", "text": ODIA_SENTENCE}]}],
        "response_format": {"type": "audio"},
        "generation_config": {"speech_config": [{"voice": VOICE}]},
    }
    data = call_api(body, "tts")
    audio = next(find_content(data, "audio"), None)
    if not audio or not audio.get("data"):
        sys.exit("No audio in TTS response; see tools/out/tts_response.json")
    raw = base64.b64decode(audio["data"])
    if not raw.startswith(b"RIFF"):          # headerless PCM -> add a WAV header
        raw = pcm_to_wav(raw)
    path = os.path.join(OUT_DIR, "odia_tts.wav")
    with open(path, "wb") as f:
        f.write(raw)
    print(f"Saved {path} ({len(raw)//1024} KB). Listen to it and judge whether it is clear Odia.")
    return path


def test_understanding(path: str, label: str):
    print(f"\n=== TEST 1: Gemini understands spoken Odia ({CHAT_MODEL}) - {label} ===")
    ext = os.path.splitext(path)[1].lower()
    with open(path, "rb") as f:
        b64 = base64.b64encode(f.read()).decode("ascii")
    prompt = ("Listen to this audio. Reply in exactly three labelled lines:\n"
              "LANGUAGE: the spoken language\n"
              "TRANSCRIPT: a verbatim transcript in the original script\n"
              "ENGLISH: an English translation\n"
              "Then add a fourth line REPLY: a short friendly answer in Odia script.")
    body = {"model": CHAT_MODEL,
            "input": [{"type": "text", "text": prompt},
                      {"type": "audio", "data": b64,
                       "mime_type": MIME_BY_EXT.get(ext, "audio/wav")}]}
    data = call_api(body, f"understand_{label}")
    print(response_text(data) or "(no text found; see tools/out/)")


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    sys.stdout.reconfigure(encoding="utf-8")
    tts_path = test_tts()
    print(f"Reference text: {ODIA_SENTENCE}")
    test_understanding(tts_path, "tts_roundtrip")
    if len(sys.argv) > 1:
        test_understanding(sys.argv[1], "my_recording")
    else:
        print("\nTip: pass a recording of YOUR OWN Odia speech for the real test 1.")


if __name__ == "__main__":
    main()
