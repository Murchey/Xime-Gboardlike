#ifndef RIME_PINYIN_RANK_H_
#define RIME_PINYIN_RANK_H_
#include <algorithm>
#include <cmath>
#include <functional>
#include <numeric>
#include <string>
#include <utility>
#include <vector>

namespace rime {
class Phrase;
class Grammar;
struct PinyinRankContext {
  bool enabled = false;
  std::string preceding;
  Grammar* grammar = nullptr;
  std::function<bool(const Phrase&)> correction;
};
PinyinRankContext& PinyinRankCurrentContext();
class PinyinRankScope {
 public:
  PinyinRankScope(bool enabled, std::string preceding)
      : previous_(std::move(PinyinRankCurrentContext())) {
    PinyinRankCurrentContext() = {enabled, std::move(preceding), nullptr, {}};
  }
  ~PinyinRankScope() { PinyinRankCurrentContext() = std::move(previous_); }
  PinyinRankScope(const PinyinRankScope&) = delete;
  PinyinRankScope& operator=(const PinyinRankScope&) = delete;
 private:
  PinyinRankContext previous_;
};
struct PinyinRankEvidence {
  double prior = 0;
  double boundary = 0;
  bool movable = false;
};

// 不跨越受保护候选，最多提前三位。原词频只加一次有界边界增量。
inline std::vector<size_t> PinyinRankOrder(
    const std::vector<PinyinRankEvidence>& evidence) {
  std::vector<size_t> order(evidence.size());
  std::iota(order.begin(), order.end(), 0);
  size_t begin = 0;
  while (begin < evidence.size()) {
    if (!evidence[begin].movable) { ++begin; continue; }
    size_t end = begin;
    double floor = evidence[begin].boundary;
    while (end < evidence.size() && evidence[end].movable &&
           std::isfinite(evidence[end].prior) && std::isfinite(evidence[end].boundary)) {
      floor = std::min(floor, evidence[end].boundary);
      ++end;
    }
    if (end == begin) { ++begin; continue; }
    auto score = [&](size_t i) {
      return evidence[i].prior + 0.35 * std::clamp(evidence[i].boundary - floor, 0.0, 6.0);
    };
    for (size_t pos = begin + 1; pos < end; ++pos) {
      const size_t item = order[pos];
      size_t dest = pos;
      while (dest > begin && pos - dest < 3 &&
             score(item) > score(order[dest - 1]) + 0.30 &&
             evidence[item].boundary > evidence[order[dest - 1]].boundary + 0.5) {
        order[dest] = order[dest - 1];
        --dest;
      }
      order[dest] = item;
    }
    begin = end;
  }
  return order;
}
}  // namespace rime
#endif
