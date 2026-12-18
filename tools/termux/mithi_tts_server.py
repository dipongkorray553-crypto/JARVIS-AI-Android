#!/usr/bin/env python3
"""Loopback-only Bengali neural TTS server for Termux (Mithi v2 Flash / Tiny).

API
  GET  /health  -> {"ok": true, "model": "...", "loaded": true, "voices": [...]}
  POST /tts     -> WAV audio   body: {"text": "...", "voice": "charvi", "lang": "bn"}

Security
  - Binds 127.0.0.1 only; never reachable from the network.
  - Optional bearer token: set JARVIS_TTS_TOKEN before starting.

Termux installation (one-time)
  pkg update && pkg install python git libsndfile espeak-ng
  pip install -U huggingface_hub
  hf download Oomni/mithi-v2-flash --local-dir ~/mithi-v2-flash
  cd ~/mithi-v2-flash
  pip install "torch>=2.4" "transformers>=5.0" "safetensors>=0.4" \
      "sentencepiece>=0.2" "numpy>=1.26" "soundfile>=0.12" \
      "misaki[en]>=0.9.4" "espeakng-loader>=0.2.4" "phonemizer-fork>=3.3.2" \
      "spacy>=3.8" "num2words>=0.5"
  python -m spacy download en_core_web_sm

Launch
  JARVIS_TTS_TOKEN=change-me python mithi_tts_server.py \
      --model-dir ~/mithi-v2-flash --port 3002 --threads 4

This script was reviewed but NOT executed in the development environment
(no torch / model weights there); run it in Termux and check /health first.
"""

import argparse
import json
import os
import tempfile
import threading
import traceback
import wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MODEL_LOCK = threading.Lock()
_TTS = None
_MODEL_NAME = "unknown"
_VOICES = []


def load_model(model_dir: str, device: str, threads: int) -> None:
    """Loads the model exactly once and keeps the weights in memory."""
    global _TTS, _MODEL_NAME, _VOICES
    import torch

    torch.set_num_threads(max(1, threads))
    os.chdir(model_dir)
    from run import Mithi  # provided by the downloaded model folder

    _TTS = Mithi(device=device)
    _MODEL_NAME = os.path.basename(model_dir.rstrip("/"))
    try:
        _VOICES = [str(v) for v in _TTS.voices]
    except Exception:
        _VOICES = []


def synthesize_wav(text: str, voice: str, lang: str) -> bytes:
    """Synthesizes one request and returns real WAV bytes (24 kHz mono)."""
    if _TTS is None:
        raise RuntimeError("model not loaded")
    with MODEL_LOCK:  # one synthesis at a time: protects RAM and the model
        audio = _TTS.synthesize(text, lang=lang, voice=voice)
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as handle:
            path = handle.name
        try:
            _TTS.save(audio, path)
            with open(path, "rb") as handle:
                data = handle.read()
        finally:
            try:
                os.unlink(path)
            except OSError:
                pass
    if not data.startswith(b"RIFF"):
        raise RuntimeError("model output is not WAV")
    return data


class Handler(BaseHTTPRequestHandler):
    server_version = "JarvisTts/1.0"

    def log_message(self, fmt, *args):  # keep Termux logs short
        if self.server.verbose:
            super().log_message(fmt, *args)

    def _authorized(self) -> bool:
        token = self.server.token
        if not token:
            return True
        return self.headers.get("Authorization", "") == f"Bearer {token}"

    def _json(self, code: int, payload: dict) -> None:
        body = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):  # noqa: N802 - http.server API
        if self.path.rstrip("/") != "/health":
            self._json(404, {"error": "not found"})
            return
        self._json(200, {
            "ok": True,
            "model": _MODEL_NAME,
            "loaded": _TTS is not None,
            "voices": _VOICES,
        })

    def do_POST(self):  # noqa: N802 - http.server API
        if self.path.rstrip("/") != "/tts":
            self._json(404, {"error": "not found"})
            return
        if not self._authorized():
            self._json(401, {"error": "unauthorized"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length <= 0 or length > 20_000:
                self._json(400, {"error": "invalid body size"})
                return
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
            text = str(payload.get("text", "")).strip()
            voice = str(payload.get("voice", "charvi")).strip() or "charvi"
            lang = str(payload.get("lang", "bn")).strip() or "bn"
            if not text:
                self._json(400, {"error": "text is required"})
                return
        except (ValueError, json.JSONDecodeError):
            self._json(400, {"error": "invalid JSON"})
            return

        if _TTS is None:
            self._json(503, {"error": "model not loaded"})
            return
        try:
            audio = synthesize_wav(text, voice, lang)
        except MemoryError:
            self._json(503, {"error": "out of memory"})
            return
        except Exception as err:  # synthesis failures are reported, not hidden
            traceback.print_exc()
            self._json(500, {"error": str(err)[:200]})
            return

        self.send_response(200)
        self.send_header("Content-Type", "audio/wav")
        self.send_header("Content-Length", str(len(audio)))
        self.end_headers()
        self.wfile.write(audio)


def main() -> None:
    parser = argparse.ArgumentParser(description="Loopback Mithi TTS server for Termux")
    parser.add_argument("--model-dir", required=True, help="folder downloaded from Hugging Face")
    parser.add_argument("--port", type=int, default=3002)
    parser.add_argument("--threads", type=int, default=4)
    parser.add_argument("--device", default="cpu", choices=["cpu", "cuda"])
    parser.add_argument("--verbose", action="store_true")
    args = parser.parse_args()

    print(f"Loading model from {args.model_dir} ...", flush=True)
    load_model(args.model_dir, args.device, args.threads)
    print(f"Model loaded. Voices: {_VOICES or 'model default'}", flush=True)

    server = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)  # loopback only
    server.daemon_threads = True
    server.token = os.environ.get("JARVIS_TTS_TOKEN", "")
    server.verbose = args.verbose
    print(f"Listening on http://127.0.0.1:{args.port} (token {'set' if server.token else 'not set'})", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("Stopping.", flush=True)
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
