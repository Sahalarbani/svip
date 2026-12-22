#!/usr/bin/env python3
import os, subprocess

tag = os.environ.get("TAG_NAME", "")
msg = os.environ.get("COMMIT_MSG", "")
try:
    log = subprocess.run(
        ["git", "log", "--pretty=- %s", "-15"],
        capture_output=True, text=True, timeout=30).stdout.strip()
except Exception:
    log = ""
lines = [f"SVIP {tag}", ""]
if msg:
    lines += [msg.splitlines()[0], ""]
lines += ["Perubahan terakhir:", log or "- Rilis SVIP", "",
          "Catatan: SVIP (Gecko) asset per ABI arm64-v8a/armeabi-v7a; SVIP Lite WebView universal.",
          "Adblock, background play, dan PiP perlu diuji di perangkat."]
open("release-notes.md", "w").write("\n".join(lines) + "\n")
print("release-notes.md ditulis")
