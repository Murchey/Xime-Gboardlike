"""Prepare disposable scheme fixtures and compare scheme_probe output, ignoring timings."""
import argparse
from collections import defaultdict
from pathlib import Path

from analyze import cases


def rows(wubi, mode):
    if mode == "default":
        yield from cases()
    seen = set()
    for line in wubi.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        group, schema, keys, target = row = tuple(line.split("\t"))
        if schema not in ("wubi86", "wubi98") or not keys.isascii() or not keys.islower():
            raise ValueError(f"invalid Wubi fixture: {row}")
        if row in seen or not target or any(c.isspace() for c in target):
            raise ValueError(f"duplicate or invalid Wubi fixture: {row}")
        seen.add(row)
        if (group == "连打-回归") == (mode == "chained"):
            yield row


def prepare(expected, stage, mode):
    data = stage / "data"
    config = data / "default.custom.yaml"
    text = config.read_text(encoding="utf-8")
    anchor = "    - schema: t9_pinyin\n"
    if text.count(anchor) != 1 or "    - schema: wubi86\n" in text:
        raise ValueError("expected a fresh stage.py output with the default test schema list")
    text = text.replace(anchor, anchor + "    - schema: wubi86\n    - schema: wubi98\n", 1)
    patch = [
        "patch:",
        "  speller/max_code_length: 32",
        "  speller/auto_select: false",
        "  speller/auto_select_unique_candidate: false",
        "  translator/enable_sentence: true",
        "  translator/sentence_over_completion: true",
        "",
    ]
    if mode == "chained":
        targets = [data / (schema + ".custom.yaml") for schema in ("wubi86", "wubi98")]
        if any(path.exists() for path in targets):
            raise ValueError("existing Wubi patch in test stage")
        for path in targets:
            path.write_text("\n".join(patch), encoding="utf-8", newline="\n")
    config.write_text(text, encoding="utf-8", newline="\n")
    with (stage / "scheme-input.tsv").open("x", encoding="utf-8", newline="\n") as out:
        for _, schema, keys, target in expected:
            print(schema, keys, target, sep="\t", file=out)


def load(expected, path):
    actual = []
    for (_, schema, keys, target), line in zip(expected, path.read_text(encoding="utf-8").splitlines(), strict=True):
        s, k, t, microseconds, committed, *menu = line.split("\t")
        if (s, k, t) != (schema, keys, target) or len(menu) > 20 or int(microseconds) < 0:
            raise ValueError(f"unexpected result row: {line}")
        actual.append((committed, menu))
    return actual


def metrics(expected, actual):
    totals = defaultdict(lambda: [0, 0, 0, 0, 0])
    for (_, schema, _, target), (committed, menu) in zip(expected, actual, strict=True):
        outcomes = totals[schema]
        outcomes[0] += 1
        outcomes[1] += committed == target
        for i, k in enumerate((1, 5, 20), 2):
            outcomes[i] += not committed and target in menu[:k]
    return dict(totals)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fixtures", type=Path, help="committed wubi-cases.tsv from scheme repository")
    parser.add_argument("--mode", choices=("default", "chained"), default="default")
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("prepare").add_argument("stage", type=Path)
    compare = commands.add_parser("compare")
    compare.add_argument("before", type=Path)
    compare.add_argument("after", type=Path)
    args = parser.parse_args()
    expected = list(rows(args.fixtures, args.mode))
    if args.command == "prepare":
        prepare(expected, args.stage, args.mode)
        print(f"prepared {len(expected)} cases ({args.mode})")
        return
    old, new = (load(expected, path) for path in (args.before, args.after))
    print("rows / exact auto-commits / menu Top1 / Top5 / Top20")
    print("before", metrics(expected, old))
    print("after ", metrics(expected, new))
    changed = [(case, a, b) for case, a, b in zip(expected, old, new, strict=True) if a != b]
    for case, a, b in changed[:12]:
        print("changed", case, a, "->", b)
    print(f"changed {len(changed)}/{len(expected)} (excluding timings)")
    if changed:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
