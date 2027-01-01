"""Compare aligned first-page dumps (one row per schema/input/target)."""
import argparse
from collections import defaultdict
from math import ceil
from pathlib import Path

ROOT = Path(__file__).resolve().parent
T9 = str.maketrans("abcdefghijklmnopqrstuvwxyz", "22233344455566677778889999")


def cases():
    rows = (ROOT / "cases.tsv").read_text(encoding="utf8").splitlines()[1:]
    for schema in ("rime_ice", "t9_pinyin"):
        for row in rows:
            group, pinyin, target = row.split("\t")
            yield group, schema, pinyin if schema == "rime_ice" else pinyin.translate(T9), target


def load(path):
    grouped = defaultdict(list)
    rows = path.read_text(encoding="utf8").splitlines()
    for case, row in zip(cases(), rows, strict=True):
        group, schema, code, target = case
        actual, keys, expected, us, *words = row.split("\t")
        if (actual, keys, expected) != (schema, code, target) or not 1 <= len(words) <= 20:
            raise ValueError(f"Invalid result: {case}, {row}")
        rank = 1 + words.index(target) if target in words else 0
        grouped[group, schema].append((rank, int(us) / 1000, code, target))
    return grouped


def metrics(rows):
    hits = [r for r, *_ in rows if r]
    times = sorted(ms for _, ms, *_ in rows)
    top = "/".join(str(sum(r <= k for r in hits)) for k in (1, 3, 5, 20))
    mrr = sum(1 / r for r in hits) / len(rows)
    return f"{top}  MRR@20={mrr:.4f}  p95={times[ceil(.95 * len(rows)) - 1]:.2f}ms"


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before", type=Path)
    parser.add_argument("after", type=Path)
    args = parser.parse_args()
    old, new = load(args.before), load(args.after)
    for key, rows in old.items():
        print(*key, len(rows), metrics(rows), "->", metrics(new[key]))
        for (a, _, code, target), (b, *_) in zip(rows, new[key], strict=True):
            if a == 1 and b != 1:
                print(f"  lost top1: {code} {target} -> {b or 'miss'}")
