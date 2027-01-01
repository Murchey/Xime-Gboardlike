"""Read-only checks for the standalone context.tsv fixture set."""
import importlib.util
import re
import sys
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
SCHEMAS = ("rime_ice", "t9_pinyin")
T9_TABLE = str.maketrans("abcdefghijklmnopqrstuvwxyz", "22233344455566677778889999")
EXPECTED_ROWS = {
    "context_homophone": 34,
    "low_freq_counterexample": 24,
    "multi_segment_sentence": 14,
    "easy_mistype": 16,
    "spelling_guard": 12,
    "learned_word": 10,
    "no_personal_evidence": 10,
}
EMPTY_CONTEXT_GROUPS = {"learned_word", "no_personal_evidence"}
ADJACENT = {
    "q": "w", "w": "qe", "e": "wr", "r": "et", "t": "ry", "y": "tu",
    "u": "yi", "i": "uo", "o": "ip", "p": "o", "a": "s", "s": "ad",
    "d": "sf", "f": "dg", "g": "fh", "h": "gj", "j": "hk", "k": "jl",
    "l": "k", "z": "x", "x": "zc", "c": "xv", "v": "cb", "b": "vn",
    "n": "bm", "m": "n",
}
CJK = re.compile(r"^[\u4e00-\u9fff]+$")


def fail(message):
    raise ValueError(message)


def read_rows(path=HERE / "context.tsv"):
    raw = path.read_bytes()
    if raw.startswith(b"\xef\xbb\xbf"):
        fail("context.tsv must not have a UTF-8 BOM")
    if b"\r" in raw:
        fail("context.tsv must use LF line endings")
    text = raw.decode("utf8")
    if not text.endswith("\n"):
        fail("context.tsv must end with a newline")
    rows = []
    for number, line in enumerate(text.split("\n")[:-1], 1):
        fields = line.split("\t")
        if len(fields) != 5:
            fail(f"line {number}: expected 5 tab-separated fields, got {len(fields)}")
        schema, code, context, target, group = fields
        if schema not in SCHEMAS:
            fail(f"line {number}: unknown schema {schema!r}")
        if group not in EXPECTED_ROWS:
            fail(f"line {number}: unknown group {group!r}")
        if schema == "rime_ice" and not re.fullmatch(r"[a-z]+", code):
            fail(f"line {number}: rime_ice input must be lowercase a-z: {code!r}")
        if schema == "t9_pinyin" and not re.fullmatch(r"[2-9]+", code):
            fail(f"line {number}: t9_pinyin input must be digits 2-9: {code!r}")
        if context != "-" and not CJK.fullmatch(context):
            fail(f"line {number}: context must be '-' or Chinese text: {context!r}")
        if not CJK.fullmatch(target):
            fail(f"line {number}: target must be Chinese text: {target!r}")
        rows.append((schema, code, context, target, group))
    if not rows:
        fail("context.tsv has no data rows")
    if len(set(rows)) != len(rows):
        fail("context.tsv contains duplicate rows")
    return rows


def split_schemas(rows):
    count = len(rows) // 2
    first, second = rows[:count], rows[count:]
    if any(row[0] != "rime_ice" for row in first):
        fail("first half must contain only rime_ice rows")
    if any(row[0] != "t9_pinyin" for row in second):
        fail("second half must contain only t9_pinyin rows")
    for i, (full, nine) in enumerate(zip(first, second, strict=True), 1):
        expected = full[1].translate(T9_TABLE)
        if nine[1] != expected:
            fail(f"pair {i}: t9 input {nine[1]!r} != T9({full[1]!r}) = {expected!r}")
        if full[2:] != nine[2:]:
            fail(f"pair {i}: schema rows disagree on context/target/group")
    return first, second


def check_groups(first):
    counts = Counter(row[4] for row in first)
    if dict(counts) != {group: rows // 2 for group, rows in EXPECTED_ROWS.items()}:
        fail(f"group scenario counts changed: {dict(counts)}")
    by_group = defaultdict(list)
    for schema, code, context, target, group in first:
        by_group[group].append((code, context, target))
    for schema, code, context, target, group in first:
        if context == "-" and group not in EMPTY_CONTEXT_GROUPS:
            fail(f"{group}: context '-' is reserved for empty-context control groups")
    for group in EMPTY_CONTEXT_GROUPS:
        if any(context != "-" for _, context, _ in by_group[group]):
            fail(f"{group}: every row must use empty context '-'")
    learned = {code: target for code, _, target in by_group["learned_word"]}
    plain = {code: target for code, _, target in by_group["no_personal_evidence"]}
    if learned.keys() != plain.keys():
        fail("learned_word and no_personal_evidence must use the same inputs")
    for code in learned:
        if learned[code] == plain[code]:
            fail(f"{code}: learned and no-evidence targets must differ")
    for group in ("context_homophone", "low_freq_counterexample"):
        targets = defaultdict(set)
        contexts = defaultdict(set)
        for code, context, target in by_group[group]:
            targets[code].add(target)
            contexts[code].add(context)
        for code, values in targets.items():
            if len(values) < 2 or len(contexts[code]) < 2:
                fail(f"{group}: {code} needs at least two contexts and two targets")
    for code, _, target in by_group["multi_segment_sentence"]:
        if len(target) < 4 or len(code) < 10:
            fail(f"multi_segment_sentence: {code} -> {target} is too short")


def check_pinyin(first):
    try:
        from pypinyin import lazy_pinyin
    except ImportError:
        print("SKIP pinyin intent checks (pypinyin not installed)")
        return
    for schema, code, context, target, group in first:
        got = "".join(lazy_pinyin(target))
        if group == "easy_mistype":
            if len(got) != len(code) or sum(a != b for a, b in zip(got, code)) != 1:
                fail(f"{group}: {code} -> {target} ({got}) is not one substitution")
            if not all(a == b or b in ADJACENT.get(a, "") for a, b in zip(got, code)):
                fail(f"{group}: {code} -> {target} ({got}) is not an adjacent-key slip")
        elif got != code:
            fail(f"{group}: target {target} reads {got}, fixture input is {code}")
    print("PASS pinyin intent checks (target reading matches intended input)")


def check_legacy():
    spec = importlib.util.spec_from_file_location("candidate_quality_analyze", HERE / "analyze.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    legacy_cases = list(module.cases())
    if len(legacy_cases) != 720:
        fail(f"legacy cases.tsv no longer yields 720 rows: {len(legacy_cases)}")
    for name in ("before.tsv", "after.tsv"):
        grouped = module.load(HERE / name)
        if sum(len(items) for items in grouped.values()) != 720:
            fail(f"legacy snapshot {name} no longer parses as 720 rows")
    print("PASS legacy cases.tsv + before.tsv/after.tsv parsed by unchanged analyze.py")


def main():
    rows = read_rows()
    first, second = split_schemas(rows)
    check_groups(first)
    check_pinyin(first)
    counts = Counter(row[4] for row in first)
    print(f"context.tsv: {len(rows)} rows = {len(first)} scenarios x 2 schemas")
    for group, scenarios in EXPECTED_ROWS.items():
        print(f"  {group}: {scenarios // 2} scenarios / {EXPECTED_ROWS[group]} rows")
    print(f"PASS schema/input/context/target/group + pairing: {dict(counts)}")
    check_legacy()
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (ValueError, OSError, UnicodeError, ImportError, AttributeError) as error:
        print(f"FAIL: {error}", file=sys.stderr)
        sys.exit(1)
