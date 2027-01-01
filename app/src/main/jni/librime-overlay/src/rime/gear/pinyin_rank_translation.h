#ifndef RIME_PINYIN_RANK_TRANSLATION_H_
#define RIME_PINYIN_RANK_TRANSLATION_H_
#include "pinyin_rank.h"
#include <functional>
#include <rime/gear/grammar.h>
#include <rime/gear/translator_commons.h>
#include <rime/translation.h>
#include <utf8.h>

namespace rime {
class PinyinRankTranslation : public Translation {
 public:
  PinyinRankTranslation(an<Translation> source, const string& preceding,
                        Grammar* grammar, size_t end,
                        const std::function<bool(const Phrase&)>& correction,
                        size_t window = 12, bool reject_duplicates = false)
      : source_(std::move(source)) {
    set_exhausted(!source_ || source_->exhausted());
    if (exhausted() || !grammar) return;
    std::vector<PinyinRankEvidence> evidence;
    while (!source_->exhausted() && candidates_.size() < window) {
      auto candidate = source_->Peek();
      if (!candidate) break;
      candidates_.push_back(candidate);
      auto phrase = As<Phrase>(candidate);
      bool chinese = !candidate->text().empty();
      size_t chars = 0;
      const auto& text = candidate->text();
      if (utf8::is_valid(text.begin(), text.end())) {
        auto it = text.begin();
        while (it != text.end()) {
          const auto cp = utf8::next(it, text.end());
          chinese = chinese && cp >= 0x3400 && cp <= 0x9fff;
          ++chars;
        }
      } else { chinese = false; }
      bool movable = phrase && candidate->type() == "phrase" &&
          phrase->entry().commit_count == 0 && phrase->is_exact_match() &&
          candidate->start() == 0 && candidate->end() == end && chinese &&
          chars == phrase->code().size() &&
          phrase->entry().quality_len >= end && !correction(*phrase);
      const double prior = phrase ? phrase->weight() : 0;
      const double boundary = movable ? grammar->Query(preceding, text, false) : 0;
      evidence.push_back({prior, boundary, movable});
      source_->Next();
    }
    if (reject_duplicates) {
      for (size_t i = 0; i < candidates_.size(); ++i)
        for (size_t j = 0; j < i; ++j)
          if (candidates_[i]->text() == candidates_[j]->text()) return;
    }
    const auto order = PinyinRankOrder(evidence);
    CandidateList ordered;
    for (auto index : order) ordered.push_back(candidates_[index]);
    candidates_ = std::move(ordered);
  }
  an<Candidate> Peek() override {
    return cursor_ < candidates_.size() ? candidates_[cursor_] : source_->Peek();
  }
  bool Next() override {
    if (exhausted()) return false;
    if (cursor_ < candidates_.size()) ++cursor_;
    else source_->Next();
    set_exhausted(cursor_ == candidates_.size() && source_->exhausted());
    return !exhausted();
  }
 private:
  an<Translation> source_;
  CandidateList candidates_;
  size_t cursor_ = 0;
};
}  // namespace rime
#endif
