// Standalone native probe for the T9 bounded pinyin-rank wrapper.
// Link against librime_jni; no Rime initialization is required.
#include <rime/gear/pinyin_rank_translation.h>
#include <rime/gear/translator_commons.h>
#include <rime/dict/vocabulary.h>
#include <rime/translation.h>
#include "t9_filter.h"

#include <cstdio>
#include <cstdlib>
#include <functional>
#include <set>
#include <string>
#include <vector>

using namespace rime;

namespace {

void check(bool ok, const char* what) {
  if (!ok) {
    std::fprintf(stderr, "FAILED: %s\n", what);
    std::exit(1);
  }
}

struct FakeGrammar : Grammar {
  double Query(const string&, const string& word, bool) override {
    if (word == "美食" || word == "力量") return -2;
    if (word == "没事") return -12;
    return -10;
  }
};

an<Phrase> MakePhrase(const std::string& text, const std::string& type = "phrase",
                      int commit_count = 0, bool exact = true,
                      const std::string& comment = "ci") {
  auto entry = New<DictEntry>();
  entry->text = text;
  entry->comment = comment;
  entry->preedit = "64";
  size_t chars = 0;
  for (unsigned char c : text) {
    if ((c & 0xC0) != 0x80) ++chars;
  }
  entry->code.resize(chars > 0 ? chars : 1);
  entry->matching_code_size = exact ? 0 : 1;
  entry->commit_count = commit_count;
  entry->quality_len = 6;
  return New<Phrase>(nullptr, type, 0, 6, entry);
}

an<FifoTranslation> Source(const CandidateList& items) {
  auto source = New<FifoTranslation>();
  for (const auto& item : items) source->Append(item);
  return source;
}

CandidateList Drain(const an<Translation>& translation) {
  CandidateList out;
  while (!translation->exhausted()) {
    auto candidate = translation->Peek();
    if (candidate) out.push_back(candidate);
    translation->Next();
  }
  return out;
}

void CheckIdentity(const CandidateList& expected, const an<Translation>& actual,
                   const char* what) {
  auto out = Drain(actual);
  check(out.size() == expected.size(), what);
  for (size_t i = 0; i < expected.size(); ++i) {
    check(out[i] == expected[i], what);
  }
}

void TestWindowAndIdentity() {
  CandidateList items;
  items.push_back(MakePhrase("没事"));
  items.push_back(MakePhrase("美食"));
  for (const char* text : {"历史", "力量", "工作", "学习", "天气", "电影",
                           "你好", "今天", "明天", "我们"}) {
    items.push_back(MakePhrase(text));
  }
  for (size_t window : {size_t{2}, size_t{5}}) {
    FakeGrammar grammar;
    std::function<bool(const Phrase&)> correction = [](const Phrase&) { return false; };
    auto ranked = New<PinyinRankTranslation>(Source(items), "前文", &grammar, 6,
                                              correction, window, true);
    auto out = Drain(ranked);
    check(out.size() == items.size(), "window candidate count");
    std::multiset<std::string> before_window;
    std::multiset<std::string> after_window;
    for (size_t i = 0; i < window; ++i) {
      before_window.insert(items[i]->text());
      after_window.insert(out[i]->text());
    }
    check(before_window == after_window, "grammar only permutes the window");
    bool changed = false;
    for (size_t i = 0; i < window; ++i) changed = changed || out[i] != items[i];
    check(changed, "grammar moves candidates within window");
    for (size_t i = window; i < items.size(); ++i) {
      check(out[i] == items[i], "objects outside window stay put");
    }
  }
  std::function<bool(const Phrase&)> correction = [](const Phrase&) { return false; };
  auto fallback = New<PinyinRankTranslation>(Source(items), "前文", nullptr, 6,
                                              correction, 5, true);
  CheckIdentity(items, fallback, "missing grammar keeps original objects");
}

void TestDuplicateRepresentative() {
  CandidateList items;
  items.push_back(MakePhrase("美食", "phrase", 0, true, "mei shi"));
  items.push_back(MakePhrase("历史"));
  items.push_back(MakePhrase("没事"));
  items.push_back(MakePhrase("美食", "phrase", 0, true, "měi shí"));
  items.push_back(MakePhrase("今天"));
  items.push_back(MakePhrase("明天"));
  items.push_back(MakePhrase("力量"));
  FakeGrammar grammar;
  std::function<bool(const Phrase&)> correction = [](const Phrase&) { return false; };
  auto ranked = New<PinyinRankTranslation>(Source(items), "前文", &grammar, 6,
                                            correction, 5, true);
  CheckIdentity(items, ranked, "duplicate window keeps original order and representative");
}

void TestProtectedBarriers() {
  struct Case {
    const char* name;
    int kind;
  };
  for (Case c : {Case{"user phrase type", 0}, Case{"commit_count", 1},
                 Case{"inexact phrase", 2}, Case{"correction", 3},
                 Case{"non-Han", 4}}) {
    CandidateList items;
    if (c.kind == 4) {
      items.push_back(MakePhrase("AB"));
    } else {
      items.push_back(MakePhrase("没事", c.kind == 0 ? "user_phrase" : "phrase",
                                  c.kind == 1 ? 1 : 0, c.kind != 2));
    }
    items.push_back(MakePhrase("美食"));
    items.push_back(MakePhrase("天气"));
    FakeGrammar grammar;
    std::function<bool(const Phrase&)> correction =
        [kind = c.kind](const Phrase& phrase) {
          return kind == 3 && phrase.text() == "没事";
        };
    auto ranked = New<PinyinRankTranslation>(Source(items), "前文", &grammar, 6,
                                              correction, 5, true);
    auto out = Drain(ranked);
    check(out.size() == items.size(), c.name);
    check(out[0] == items[0], c.name);
  }
}

void TestPromotionBoundary() {
  CandidateList original;
  for (const char* text : {"没事", "历史", "今天", "明天", "美食"}) {
    original.push_back(MakePhrase(text));
  }
  original.push_back(MakePhrase("你"));
  original.push_back(MakePhrase("力量"));
  original.push_back(MakePhrase("好"));
  for (const char* text : {"工作", "学习", "天气", "电影", "你好", "我们",
                           "他们", "刚才", "现在"}) {
    original.push_back(MakePhrase(text));
  }
  FakeGrammar grammar;
  std::function<bool(const Phrase&)> correction = [](const Phrase&) { return false; };
  auto baseline_source = Source(original);
  auto ranked = New<PinyinRankTranslation>(Source(original), "前文", &grammar, 6,
                                            correction, 5, true);
  auto baseline_t9 = New<T9Translation>(baseline_source, ' ', 39, false, 5, 3);
  auto ranked_t9 = New<T9Translation>(ranked, ' ', 39, false, 5, 3);
  auto baseline = Drain(baseline_t9);
  auto after = Drain(ranked_t9);
  check(after.size() == baseline.size(), "promotion keeps candidate count");
  std::multiset<std::string> before_head;
  std::multiset<std::string> after_head;
  for (size_t i = 0; i < 5; ++i) {
    before_head.insert(original[i]->text());
    after_head.insert(after[i]->text());
  }
  check(before_head == after_head, "promotion head set is unchanged");
  check(after[0] != original[0] || after[1] != original[1], "head was actually reordered");
  for (size_t i = 5; i < baseline.size(); ++i) {
    check(Candidate::GetGenuineCandidate(after[i]) ==
          Candidate::GetGenuineCandidate(baseline[i]),
          "promotion suffix and tail stay identical");
  }
}

}  // namespace

int main() {
  PinyinRankScope scope(true, "前文");
  auto& context = PinyinRankCurrentContext();
  check(context.enabled && context.preceding == "前文", "rank scope accessor");
  TestWindowAndIdentity();
  TestDuplicateRepresentative();
  TestProtectedBarriers();
  TestPromotionBoundary();
  puts("PASS: t9 pinyin rank window, duplicate representative, barriers and promotion");
  return 0;
}
