"""Build the two x86_64 probes using the headers from the Android Debug build."""
import argparse
import json
from pathlib import Path
import shlex
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("stage", type=Path, help="directory produced by stage.py")
args = parser.parse_args()
db = ROOT / "app/.cxx/tools/debug/x86_64/compile_commands.json"
row = next(r for r in json.loads(db.read_text(encoding="utf8"))
           if r["file"].endswith("t9_filter.cc"))
command = shlex.split(row["command"].replace("\\", "/"))
compiler = command[0]
flags = [s for s in command[1:] if s.startswith(("-I", "--sysroot=", "--target=", "-DGLOG_", "-DBOOST_"))]
for src, name in (("probe.c", "probe"), ("native_checks.cc", "native_checks")):
    lang = ["-x", "c", "-std=c11", "-D_POSIX_C_SOURCE=200809L"] if name == "probe" else ["-std=c++17"]
    subprocess.run([compiler, *flags, "-I" + str(ROOT / "app/src/main/jni/librime-t9/src"),
                    *lang, str(HERE / src), "-static-libstdc++",
                    "-L" + str(args.stage.resolve()), "-lrime_jni", "-o", str(args.stage.resolve() / name)],
                   cwd=row["directory"], check=True)
