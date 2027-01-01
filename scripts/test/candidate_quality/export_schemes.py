"""把 Git 提交中的 Rime 方案导出为可叠加到 APK 的 assets 目录（仅标准库）。

用法::

    python -B scripts/test/candidate_quality/export_schemes.py REPO REVISION OUTPUT

REPO     方案仓库路径，允许工作区有未提交修改
REVISION 可解析为 commit 的任意 Git revision
OUTPUT   尚不存在的新目录

只通过 ``git archive`` 读取 REVISION 对应提交里的对象；工作区修改和未跟踪文件不会进入导出。

输出布局（assets/ 可直接与 APK 的 assets 合并）::

    OUTPUT/manifest.json
    OUTPUT/assets/default.custom.yaml
    OUTPUT/assets/gram/XimeGboard.gram
    OUTPUT/assets/grid_hint/grid_hint.lua
    OUTPUT/assets/grid_hint/grid_pinyin.lua
    OUTPUT/assets/rime/<根 *.schema.yaml、*.dict.yaml、default.yaml、symbols*.yaml>
    OUTPUT/assets/rime/{cn_dicts,en_dicts,lua,opencc,licenses}/...
    OUTPUT/assets/rime/pack.json
    OUTPUT/assets/rime/licenses/xg-LICENSE
    OUTPUT/assets/rime/licenses/xg-README.md

映射规则：方案根目录的 *.schema.yaml、*.dict.yaml、default.yaml、symbols*.yaml，
以及 cn_dicts/、en_dicts/、lua/、opencc/ 原路径放入 assets/rime；
根 default.custom.yaml 放入 assets/default.custom.yaml；
XimeGboard.gram 放入 assets/gram/XimeGboard.gram；
lua/grid_hint.lua、lua/grid_pinyin.lua 同时复制到 assets/grid_hint/；
licenses/* 放入 assets/rime/licenses/；
LICENSE、README.md 放入 assets/rime/licenses/xg-*，pack.json 放入 assets/rime/pack.json。
tests、docs、.git 不导出。

manifest.json 是给应用集成方的自包含清单（UTF-8 JSON）::

    {
      "repository": "<方案仓库根目录名>",
      "revision": "<完整 commit SHA，40 或 64 位小写十六进制>",
      "files": {
        "<相对 assets 的路径，使用 />": "<小写 sha256 十六进制>",
        ...
      }
    }

files 覆盖 assets 下全部文件（不含 manifest.json 自身），按 key 排序；
清单不含时间戳和绝对路径，因此同一仓库同一提交重复导出得到字节一致的 manifest.json。

所有校验先在 OUTPUT 同级的临时目录完成，成功后整体原子改名为 OUTPUT；
失败会清理临时目录，且不会创建 OUTPUT。校验包括：根 schema 至少 19 个、
XimeGboard.gram 与必需核心文件存在。归档路径拒绝穿越、符号链接和重复覆盖。
导出固定禁用 Git 的 eol 转换，因此清单只取决于提交内容，不随本机 core.autocrlf 变化。
"""

import argparse
import fnmatch
import hashlib
import json
import os
import re
import shutil
import subprocess
import tarfile
import tempfile
from pathlib import Path


MIN_SCHEMAS = 19
ROOT_SCHEMA = re.compile(r"^rime/[^/]+\.schema\.yaml$")
SHA256 = re.compile(r"^[0-9a-f]{64}$")
COMMIT = re.compile(r"^[0-9a-f]{40}(?:[0-9a-f]{24})?$")
WINDOWS_RESERVED = re.compile(r"^(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\..*)?$", re.IGNORECASE)

# 应用端必需的核心文件；其余方案/词典/资源按映射规则整体导出。
REQUIRED_ASSETS = frozenset({
    "default.custom.yaml",
    "gram/XimeGboard.gram",
    "grid_hint/grid_hint.lua",
    "grid_hint/grid_pinyin.lua",
    "rime/cn_dicts/base.dict.yaml",
    "rime/default.yaml",
    "rime/en_dicts/en.dict.yaml",
    "rime/licenses/xg-LICENSE",
    "rime/licenses/xg-README.md",
    "rime/lua/grid_hint.lua",
    "rime/lua/grid_pinyin.lua",
    "rime/opencc/s2t.json",
    "rime/pack.json",
    "rime/rime_ice.dict.yaml",
    "rime/rime_ice.schema.yaml",
    "rime/symbols.yaml",
    "rime/symbols_caps_v.yaml",
    "rime/symbols_v.yaml",
    "rime/t9_pinyin.schema.yaml",
    "rime/wubi86.dict.yaml",
    "rime/wubi86.schema.yaml",
})


class ExportError(Exception):
    pass


def _safe_parts(name: str):
    """Reject absolute, traversal, Windows-ambiguous and device archive names."""
    raw = name[:-1] if name.endswith("/") else name
    if not raw or raw.startswith("/") or "\\" in raw or "\x00" in raw:
        raise ExportError(f"unsafe archive path: {name!r}")
    parts = tuple(raw.split("/"))
    for part in parts:
        if (part in ("", ".", "..") or ":" in part or part.endswith((" ", "."))
                or any(ord(ch) < 32 for ch in part) or WINDOWS_RESERVED.match(part)):
            raise ExportError(f"unsafe archive path: {name!r}")
    return parts


def _map_source(path: str):
    """Map a committed repository path to asset-relative output keys (empty: skip)."""
    if path == "default.custom.yaml":
        return ["default.custom.yaml"]
    if path == "XimeGboard.gram":
        return ["gram/XimeGboard.gram"]
    if path in ("LICENSE", "README.md"):
        return ["rime/licenses/xg-" + path]
    if path == "pack.json":
        return ["rime/pack.json"]
    if path.startswith(("licenses/", "cn_dicts/", "en_dicts/", "opencc/")):
        return ["rime/" + path]
    if path.startswith("lua/"):
        keys = ["rime/" + path]
        if path in ("lua/grid_hint.lua", "lua/grid_pinyin.lua"):
            keys.append("grid_hint/" + path.removeprefix("lua/"))
        return keys
    if "/" not in path and (path == "default.yaml"
                            or fnmatch.fnmatchcase(path, "*.schema.yaml")
                            or fnmatch.fnmatchcase(path, "*.dict.yaml")
                            or fnmatch.fnmatchcase(path, "symbols*.yaml")):
        return ["rime/" + path]
    return []


def _git(root: Path, *args: str) -> bytes:
    proc = subprocess.run(["git", "-C", str(root), *args], capture_output=True)
    if proc.returncode:
        detail = proc.stderr.decode("utf-8", "replace").strip()
        raise ExportError(f"git {' '.join(args[:2])} failed: {detail or proc.returncode}")
    return proc.stdout


def export_schemes(repo_arg, revision: str, output_arg):
    repo = Path(repo_arg)
    if not repo.is_dir():
        raise ExportError(f"repository is not a directory: {repo}")
    root = Path(_git(repo.resolve(), "rev-parse", "--show-toplevel").decode("utf-8").strip()).resolve()
    full = _git(root, "rev-parse", "--verify", "--end-of-options", f"{revision}^{{commit}}").decode("ascii", "replace").strip()
    if not COMMIT.match(full):
        raise ExportError(f"revision does not resolve to a commit: {revision!r}")

    raw_output = Path(output_arg)
    if os.path.lexists(raw_output):
        raise ExportError(f"output already exists: {raw_output}")
    output = raw_output.resolve()
    if os.path.lexists(output):
        raise ExportError(f"output already exists: {output}")
    output.parent.mkdir(parents=True, exist_ok=True)
    stage = Path(tempfile.mkdtemp(prefix=f".{output.name}.tmp-", dir=output.parent))
    try:
        archive = stage / "source.tar"
        _git(root, "-c", "core.autocrlf=false", "-c", "core.eol=lf",
             "archive", "--format=tar", f"--output={archive}", full)
        assets = stage / "assets"
        assets.mkdir()
        targets: dict[str, str] = {}
        selected = []

        with tarfile.open(archive, mode="r:") as tar:
            for member in tar.getmembers():
                parts = _safe_parts(member.name)
                if member.isdir():
                    continue
                keys = _map_source("/".join(parts))
                if not keys:
                    continue
                if not member.isreg():
                    raise ExportError(f"archive entry is not a regular file: {member.name!r}")
                for key in keys:
                    _safe_parts(key)
                    if key in targets:
                        raise ExportError(f"archive entry would overwrite asset {key!r}: {member.name!r}")
                    targets[key] = member.name
                selected.append((member, keys))

            for key in targets:
                parts = key.split("/")
                for end in range(1, len(parts)):
                    prefix = "/".join(parts[:end])
                    if prefix in targets:
                        raise ExportError(f"asset file collides with directory: {prefix!r} / {key!r}")

            schemas = sorted(k for k in targets if ROOT_SCHEMA.match(k))
            if "gram/XimeGboard.gram" not in targets:
                raise ExportError("missing grammar: XimeGboard.gram")
            if len(schemas) < MIN_SCHEMAS:
                raise ExportError(f"expected at least {MIN_SCHEMAS} root schemas, found {len(schemas)}")
            missing = sorted(REQUIRED_ASSETS - targets.keys())
            if missing:
                raise ExportError("missing required assets: " + ", ".join(missing))

            hashes: dict[str, str] = {}
            for member, keys in selected:
                source = tar.extractfile(member)
                if source is None:
                    raise ExportError(f"cannot read archive entry: {member.name!r}")
                first = assets.joinpath(*_safe_parts(keys[0]))
                first.parent.mkdir(parents=True, exist_ok=True)
                digest = hashlib.sha256()
                with source, first.open("xb") as destination:
                    while chunk := source.read(1024 * 1024):
                        digest.update(chunk)
                        destination.write(chunk)
                for key in keys[1:]:
                    target = assets.joinpath(*_safe_parts(key))
                    target.parent.mkdir(parents=True, exist_ok=True)
                    with first.open("rb") as src_file, target.open("xb") as dst_file:
                        shutil.copyfileobj(src_file, dst_file)
                for key in keys:
                    hashes[key] = digest.hexdigest()

        archive.unlink()

        manifest = {
            "repository": root.name or root.as_posix(),
            "revision": full,
            "files": {key: hashes[key] for key in sorted(hashes)},
        }
        actual = {path.relative_to(assets).as_posix() for path in assets.rglob("*") if path.is_file()}
        if actual != set(hashes) or any(not SHA256.match(value) for value in hashes.values()):
            raise ExportError("exported assets do not match the manifest")
        (stage / "manifest.json").write_text(
            json.dumps(manifest, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8", newline="\n",
        )
        if os.path.lexists(output):
            raise ExportError(f"output already exists: {output}")
        os.rename(stage, output)
    except BaseException:
        shutil.rmtree(stage, ignore_errors=True)
        raise
    return manifest


def main(argv=None):
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("repo", type=Path, help="scheme Git repository (worktree may be dirty)")
    parser.add_argument("revision", help="Git revision that resolves to a commit")
    parser.add_argument("output", type=Path, help="new output directory; must not exist")
    args = parser.parse_args(argv)
    try:
        manifest = export_schemes(args.repo, args.revision, args.output)
    except (ExportError, OSError) as exc:
        parser.exit(1, f"{parser.prog}: error: {exc}\n")
    print(f"exported {len(manifest['files'])} files at {manifest['revision']} to {args.output.resolve()}")


if __name__ == "__main__":
    main()
