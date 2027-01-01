"""叠加/校验固定提交导出的方案资产（仅标准库）。

用法:
    python -B apply_scheme_assets.py apply  EXPORT TARGET
    python -B apply_scheme_assets.py verify EXPORT APK

EXPORT 是 export_schemes.py 产出的目录；apply 的 TARGET 是 app/build 下的生成资产目录。
verify 不改文件，只读 APK zip，逐项核对清单、压缩资产与内嵌清单。
"""

import argparse
import hashlib
import json
import lzma
import re
import shutil
import stat
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
APP_BUILD = (ROOT / "app" / "build").resolve()
COMPRESSED = (
    "rime/cn_dicts/base.dict.yaml",
    "rime/cn_dicts/ext.dict.yaml",
    "rime/cn_dicts/tencent.dict.yaml",
    "gram/XimeGboard.gram",
)
EMBEDDED_MANIFEST = "xg-schemes-manifest.json"
SHA256 = re.compile(r"^[0-9a-f]{64}$")
COMMIT = re.compile(r"^[0-9a-f]{40}(?:[0-9a-f]{24})?$")
WINDOWS_RESERVED = re.compile(r"^(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\..*)?$", re.IGNORECASE)
RESERVED = tuple([EMBEDDED_MANIFEST] + [key + ".xz" for key in COMPRESSED])
CHUNK = 1024 * 1024


class Failure(Exception):
    pass


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def file_sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        while chunk := stream.read(CHUNK):
            digest.update(chunk)
    return digest.hexdigest()


def safe_parts(key):
    if (not isinstance(key, str) or not key or key.startswith("/") or "\\" in key
            or ":" in key or any(ord(ch) < 32 for ch in key)):
        raise Failure(f"unsafe manifest path: {key!r}")
    parts = key.split("/")
    if any(part in ("", ".", "..") or part.endswith((" ", "."))
           or WINDOWS_RESERVED.match(part) for part in parts):
        raise Failure(f"unsafe manifest path: {key!r}")
    return tuple(parts)


def no_duplicate_keys(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise Failure(f"duplicate manifest key: {key!r}")
        result[key] = value
    return result


def load_export(export):
    export = export.resolve()
    manifest_path = export / "manifest.json"
    assets = export / "assets"
    if not export.is_dir() or export.is_symlink():
        raise Failure(f"export is not a directory: {export}")
    if manifest_path.is_symlink() or not manifest_path.is_file():
        raise Failure("export is missing manifest.json")
    if assets.is_symlink() or not assets.is_dir():
        raise Failure("export is missing assets/")
    unexpected_top = sorted(path.name for path in export.iterdir()
                            if path.name not in ("manifest.json", "assets"))
    if unexpected_top:
        raise Failure(f"unexpected files in export root: {unexpected_top[:5]}")
    raw = manifest_path.read_bytes()
    try:
        manifest = json.loads(raw.decode("utf-8"), object_pairs_hook=no_duplicate_keys)
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise Failure(f"invalid manifest.json: {exc}") from exc
    if not isinstance(manifest, dict) or not isinstance(manifest.get("revision"), str):
        raise Failure("manifest has no revision")
    if not COMMIT.fullmatch(manifest["revision"]):
        raise Failure("manifest revision is not a full lowercase commit SHA")
    files = manifest.get("files")
    if not isinstance(files, dict) or not files:
        raise Failure("manifest files must be a non-empty object")
    folded = set()
    for key, expected in files.items():
        safe_parts(key)
        if not isinstance(expected, str) or not SHA256.fullmatch(expected):
            raise Failure(f"invalid full sha256 for {key!r}")
        if key.casefold() in folded:
            raise Failure(f"duplicate manifest path: {key!r}")
        folded.add(key.casefold())
        if any(key.casefold() == item.casefold() or key.casefold().startswith(item.casefold() + "/")
               for item in RESERVED):
            raise Failure(f"manifest path conflicts with generated file: {key!r}")

    actual = set()
    for path in assets.rglob("*"):
        if path.is_symlink():
            raise Failure(f"export contains symlink: {path}")
        if stat.S_ISDIR(path.lstat().st_mode):
            continue
        if not stat.S_ISREG(path.lstat().st_mode):
            raise Failure(f"export contains non-regular file: {path}")
        actual.add(path.relative_to(assets).as_posix())
    expected_keys = set(files)
    if actual != expected_keys:
        missing = sorted(expected_keys - actual)
        unexpected = sorted(actual - expected_keys)
        raise Failure(f"export file set differs from manifest; missing={missing[:5]} unexpected={unexpected[:5]}")
    for key, expected in files.items():
        source = assets.joinpath(*safe_parts(key))
        if file_sha256(source) != expected:
            raise Failure(f"export sha256 mismatch: {key}")
    return manifest, raw, assets


def confined_target(raw_target):
    target = Path(raw_target).resolve()
    try:
        relative = target.relative_to(APP_BUILD)
    except ValueError as exc:
        raise Failure(f"target must resolve under {APP_BUILD}: {target}") from exc
    if not relative.parts or not target.is_dir():
        raise Failure(f"target must be an existing directory below {APP_BUILD}: {target}")
    return target


def target_path(target, key):
    destination = target.joinpath(*safe_parts(key))
    if destination.is_symlink():
        raise Failure(f"target path must not be a symlink: {key}")
    try:
        destination.resolve().relative_to(target)
    except ValueError as exc:
        raise Failure(f"target path escapes generated assets: {key!r}") from exc
    if destination.exists() and not destination.is_file():
        raise Failure(f"target destination is not a regular file: {key}")
    return destination


def overlaps(path, other):
    try:
        path.relative_to(other)
        return True
    except ValueError:
        return False


def apply(export, raw_target):
    manifest, raw, assets = load_export(export)
    target = confined_target(raw_target)
    if overlaps(target, export.resolve()) or overlaps(export.resolve(), target):
        raise Failure("export directory and target must not overlap")
    files = manifest["files"]
    missing_compressed = [key for key in COMPRESSED if key not in files]
    if missing_compressed:
        raise Failure(f"manifest is missing compressible assets: {missing_compressed}")
    planned = {key: target_path(target, key) for key in sorted(files)}
    compressed = {key: (planned[key], target_path(target, key + ".xz")) for key in COMPRESSED}
    embedded = target_path(target, EMBEDDED_MANIFEST)

    for key, destination in planned.items():
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(assets.joinpath(*safe_parts(key)), destination)
    for raw_path, xz_path in compressed.values():
        with raw_path.open("rb") as src, lzma.open(
                xz_path, "wb", format=lzma.FORMAT_XZ, preset=6) as dst:
            shutil.copyfileobj(src, dst, CHUNK)
        raw_path.unlink()
    embedded.write_bytes(raw)
    print(f"applied {len(files)} assets from {manifest['revision']} to {target}")


def verify(export, raw_apk):
    manifest, raw, _ = load_export(export)
    apk = Path(raw_apk)
    if apk.is_symlink() or not apk.is_file():
        raise Failure(f"APK is not a regular file: {apk}")
    with zipfile.ZipFile(apk) as archive:
        names = set(archive.namelist())
        embedded = "assets/" + EMBEDDED_MANIFEST
        if embedded not in names or archive.read(embedded) != raw:
            raise Failure("embedded manifest differs from export manifest.json")
        for key, expected in manifest["files"].items():
            entry = "assets/" + key
            if key in COMPRESSED:
                if entry in names:
                    raise Failure(f"raw asset must not be packaged: {entry}")
                entry += ".xz"
                if entry not in names:
                    raise Failure(f"missing compressed asset: {entry}")
                try:
                    data = lzma.decompress(archive.read(entry))
                except lzma.LZMAError as exc:
                    raise Failure(f"invalid xz asset {entry}: {exc}") from exc
            else:
                if entry not in names:
                    raise Failure(f"missing asset: {entry}")
                data = archive.read(entry)
            if sha256(data) != expected:
                raise Failure(f"APK asset sha256 mismatch: {entry}")
    print(f"verified {len(manifest['files'])} assets and embedded manifest in {apk}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("apply", "verify"))
    parser.add_argument("export", type=Path, help="export_schemes.py output directory")
    parser.add_argument("target", type=Path, help="generated assets directory (apply) or APK (verify)")
    args = parser.parse_args(argv)
    try:
        if args.command == "apply":
            apply(args.export, args.target)
        else:
            verify(args.export, args.target)
    except (Failure, OSError, lzma.LZMAError, zipfile.BadZipFile) as exc:
        parser.exit(1, f"{parser.prog}: error: {exc}\n")


if __name__ == "__main__":
    main()
