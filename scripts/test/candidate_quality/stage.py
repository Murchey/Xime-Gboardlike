"""Prepare an isolated Rime tree from an Xime Debug APK. No device data is read."""
import argparse
import lzma
from pathlib import Path
import re
from zipfile import ZipFile

from analyze import cases

GRAM = """  grammar/language: XimeGboard
  grammar/collocation_max_length: 5
  grammar/collocation_min_length: 2
  grammar/collocation_penalty: -12
  grammar/non_collocation_penalty: -12
  grammar/weak_collocation_penalty: -24
  grammar/rear_penalty: -18
  translator/contextual_suggestions: true
"""


def stage(apk, output, gram, abi="x86_64"):
    data = output / "data"
    data.mkdir(parents=True, exist_ok=False)
    with ZipFile(apk) as z:
        for name in z.namelist():
            if not name.startswith("assets/rime/") or name.endswith("/"):
                continue
            rel = name.removeprefix("assets/rime/")
            path = data / rel.removesuffix(".xz")
            if not path.resolve().is_relative_to(data.resolve()):
                raise ValueError(name)
            path.parent.mkdir(parents=True, exist_ok=True)
            raw = z.read(name)
            path.write_bytes(lzma.decompress(raw) if name.endswith(".xz") else raw)
        default = z.read("assets/default.custom.yaml").decode("utf-8-sig")
        for lua in ("grid_hint.lua", "grid_pinyin.lua"):
            (data / "lua" / lua).write_bytes(z.read("assets/grid_hint/" + lua))
        if gram:
            (data / "XimeGboard.gram").write_bytes(lzma.decompress(z.read("assets/gram/XimeGboard.gram.xz")))
        (output / "librime_jni.so").write_bytes(z.read(f"lib/{abi}/librime_jni.so"))
    default, changed = re.subn(r"(?ms)^  schema_list:.*?^  # Menu",
                               "  schema_list:\n    - schema: rime_ice\n    - schema: t9_pinyin\n  # Menu", default)
    if changed != 1 or not re.search(r"page_size:\s*20\b", default):
        raise ValueError("Unexpected default.custom.yaml, expected a 20-item page")
    (data / "default.custom.yaml").write_text(default, encoding="utf8", newline="\n")
    for schema in ("rime_ice", "t9_pinyin"):
        patch = GRAM if gram else ""
        if schema == "rime_ice":
            patch += "  translator/enable_correction: true\n"
        if patch:
            (data / (schema + ".custom.yaml")).write_text("patch:\n" + patch, encoding="utf8", newline="\n")
    with (output / "input.tsv").open("w", encoding="utf8", newline="\n") as f:
        for _, schema, code, target in cases():
            print(schema, code, target, sep="\t", file=f)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("output", type=Path, help="new, unused directory")
    parser.add_argument("--no-gram", action="store_true")
    parser.add_argument("--abi", choices=("x86_64", "arm64-v8a"), default="x86_64")
    args = parser.parse_args()
    stage(args.apk, args.output, not args.no_gram, args.abi)
