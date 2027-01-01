"""Validate distributable native overlay hashes without modifying submodules."""
import hashlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
JNI = ROOT / "app/src/main/jni"
for line in (JNI / "librime-overlay/manifest.sha256").read_text().splitlines():
    if not line.strip() or line.startswith("#"):
        continue
    path, before, after, *_ = line.split()
    actual = hashlib.sha256((JNI / "librime-overlay/src" / path).read_bytes().replace(b"\r\n", b"\n")).hexdigest()
    assert actual == after, (path, after, actual)
print("PASS overlay hashes")
