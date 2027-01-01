#include <rime/gear/pinyin_rank_translation.h>
#include <rime/dict/vocabulary.h>
#include <cassert>
#include <cstdio>
#include <limits>
using namespace rime;
struct FakeGrammar : Grammar {
  double Query(const string&, const string& word, bool) override {
    return word == "美食" ? -2 : -12;
  }
};
int main() {
  assert((PinyinRankOrder({{0, 0, true}, {0, 0, true}}) == std::vector<size_t>{0, 1}));
  assert((PinyinRankOrder({{0, -12, true}, {0, -2, true}}) == std::vector<size_t>{1, 0}));
  assert((PinyinRankOrder({{0, -12, false}, {0, -2, true}}) == std::vector<size_t>{0, 1}));
  assert((PinyinRankOrder({{0, -12, true}, {0, -2, false}}) == std::vector<size_t>{0, 1}));
  assert((PinyinRankOrder({{0, -12, true}, {-20, -2, true}}) == std::vector<size_t>{0, 1}));
  assert((PinyinRankOrder({{0, -12, true}, {0, std::numeric_limits<double>::quiet_NaN(), true}}) == std::vector<size_t>{0, 1}));
  for (int count : {0, 1, 2, 12, 13, 35}) {
    auto source = New<FifoTranslation>();
    CandidateList originals;
    for (int i = 0; i < count; ++i) {
      auto entry = New<DictEntry>();
      entry->text = i == 1 ? "美食" : "没事";
      entry->code.resize(2);
      entry->quality_len = 6;
      auto phrase = New<Phrase>(nullptr, "phrase", 0, 6, entry);
      originals.push_back(phrase);
      source->Append(phrase);
    }
    FakeGrammar grammar;
    PinyinRankTranslation ranked(source, "附近的", &grammar, 6, [](const Phrase&) { return false; });
    if (count >= 2) std::swap(originals[0], originals[1]);
    for (const auto& original : originals) {
      assert(!ranked.exhausted());
      assert(ranked.Peek() == original);
      assert(ranked.Peek() == original);
      ranked.Next();
    }
    assert(ranked.exhausted());
  }
  {
    PinyinRankScope outer(true, "前文");
    assert(PinyinRankCurrentContext().enabled);
    { PinyinRankScope inner(false, ""); assert(!PinyinRankCurrentContext().enabled); }
    assert(PinyinRankCurrentContext().preceding == "前文");
  }
  assert(!PinyinRankCurrentContext().enabled && PinyinRankCurrentContext().preceding.empty());
  puts("PASS pure rank, protected slots, invalid scores, 6 streaming identity windows, scoped context");
}
