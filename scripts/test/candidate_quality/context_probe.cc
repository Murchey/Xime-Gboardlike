// Replay context.tsv rows through the deployed engine. Only the isolated user data
// under argv[1] is written, and only for learned_word pre-learning.
#include <rime_api.h>
#include <rime/common.h>
#include <rime/segmentation.h>
#include <rime/ticket.h>
#include <rime/gear/memory.h>
#include <rime/gear/pinyin_rank.h>
#include "t9_processor.h"

#include <algorithm>
#include <array>
#include <chrono>
#include <cstdlib>
#include <iostream>
#include <string>
#include <vector>

namespace {

[[noreturn]] void Fail(const std::string& message) {
  std::cerr << "context_probe: " << message << std::endl;
  std::exit(1);
}

std::vector<std::string> SplitTabs(const std::string& line) {
  std::vector<std::string> fields;
  std::size_t start = 0;
  while (true) {
    const auto tab = line.find('\t', start);
    if (tab == std::string::npos) {
      fields.push_back(line.substr(start));
      return fields;
    }
    fields.push_back(line.substr(start, tab - start));
    start = tab + 1;
  }
}

std::size_t Utf8Chars(const std::string& text) {
  return static_cast<std::size_t>(std::count_if(
      text.begin(), text.end(),
      [](unsigned char c) { return (c & 0xc0) != 0x80; }));
}

struct Engine {
  RimeApi* api = nullptr;
  RimeSessionId session = 0;
  rime::T9Processor* t9 = nullptr;
  std::string schema;

  void UseSchema(const std::string& id) {
    if (schema == id) return;
    if (!schema.empty()) {
      if (schema == "t9_pinyin" && t9) t9->ClearComposition(1);
      api->clear_composition(session);
    }
    if (!api->select_schema(session, id.c_str()))
      Fail("select_schema failed: " + id);
    schema = id;
    api->set_option(session, "ascii_mode", 0);
    if (id == "t9_pinyin") {
      t9 = rime::T9ProcessorRequire();
      if (!t9) Fail("T9 processor unavailable");
      t9->ClearComposition(1);
    }
  }

  void Reset() {
    if (schema == "t9_pinyin" && t9) t9->ClearComposition(1);
    api->clear_composition(session);
  }

  void Type(const std::string& code, const std::string& preceding = "") {
    for (char c : code) {
      rime::PinyinRankScope scope(!preceding.empty(), preceding);
      api->process_key(session, static_cast<int>(c), 0);
      if (schema == "t9_pinyin") {
        if (!t9) Fail("T9 processor unavailable");
        t9->FlushRimeInput();
      }
    }
  }

  std::vector<std::string> First(std::size_t limit) {
    std::vector<std::string> result;
    RimeCandidateListIterator iterator;
    if (!api->candidate_list_begin(session, &iterator)) return result;
    while (result.size() < limit && api->candidate_list_next(&iterator)) {
      result.emplace_back(iterator.candidate.text ? iterator.candidate.text : "");
    }
    api->candidate_list_end(&iterator);
    return result;
  }

  struct Found {
    bool found = false;
    int index = -1;
    std::string comment;
  };

  Found Find(const std::string& target) {
    Found result;
    RimeCandidateListIterator iterator;
    if (!api->candidate_list_begin(session, &iterator)) return result;
    while (api->candidate_list_next(&iterator)) {
      if (iterator.candidate.text && target == iterator.candidate.text) {
        result.found = true;
        result.index = iterator.index;
        result.comment = iterator.candidate.comment ? iterator.candidate.comment : "";
        break;
      }
    }
    api->candidate_list_end(&iterator);
    return result;
  }
};

bool LearnRime(Engine& engine, const std::string& target) {
  const auto found = engine.Find(target);
  if (!found.found) return false;
  if (!engine.api->select_candidate(engine.session, static_cast<std::size_t>(found.index)))
    return false;
  RIME_STRUCT(RimeCommit, commit);
  const bool got = engine.api->get_commit(engine.session, &commit);
  const bool committed = got && commit.text && target == commit.text;
  if (got) engine.api->free_commit(&commit);
  return committed;
}

bool LearnT9(Engine& engine, const std::string& target) {
  const auto found = engine.Find(target);
  if (!found.found || found.comment.empty()) return false;
  if (!engine.t9) Fail("T9 processor unavailable");
  const bool full = engine.t9->SelectCandidate(
      found.comment, target, static_cast<int>(Utf8Chars(target)));
  engine.t9->FlushRimeInput();
  if (!full || !engine.t9->GetRemainingDigits().empty()) return false;
  // The T9 path's committed text is the right-selected token on a full commit.
  return engine.t9->MemorizeEntry(target, found.comment);
}

struct Row {
  std::array<std::string, 5> fields;
};

std::vector<Row> ReadRows(std::istream& input) {
  std::vector<Row> rows;
  std::string line;
  std::size_t number = 0;
  while (std::getline(input, line)) {
    ++number;
    if (!line.empty() && line.back() == '\r') line.pop_back();
    if (line.empty()) continue;
    const auto fields = SplitTabs(line);
    if (fields.size() != 5)
      Fail("stdin line " + std::to_string(number) + " does not have 5 tab-separated fields");
    for (const auto& field : fields) {
      if (field.empty())
        Fail("stdin line " + std::to_string(number) + " has an empty field");
    }
    if (fields[0] != "rime_ice" && fields[0] != "t9_pinyin")
      Fail("stdin line " + std::to_string(number) + " has an unknown schema");
    Row row;
    for (std::size_t i = 0; i < fields.size(); ++i) row.fields[i] = fields[i];
    rows.push_back(std::move(row));
  }
  return rows;
}

}  // namespace

int main(int argc, char** argv) {
  if (argc != 3) Fail("usage: context_probe <absolute-data-dir> <0|1>");
  const std::string data_dir = argv[1];
  const std::string toggle = argv[2];
  if (data_dir.empty() || data_dir.front() != '/')
    Fail("argv[1] must be an absolute deployed data path");
  if (toggle != "0" && toggle != "1") Fail("argv[2] must be 0 or 1");
  const bool ranking_enabled = toggle == "1";
  const auto rows = ReadRows(std::cin);

  RimeApi* api = rime_get_api();
  if (!api) Fail("Rime API unavailable");
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = traits.user_data_dir = traits.log_dir = data_dir.c_str();
  traits.app_name = "rime.xgcontextprobe";
  traits.min_log_level = 2;
  api->setup(&traits);
  api->initialize(&traits);
  if (api->start_maintenance(1)) api->join_maintenance_thread();
  rime::SetUserDictLearningEnabled(true);

  Engine engine;
  engine.api = api;
  engine.session = api->create_session();
  if (!engine.session) Fail("create_session failed");

  for (const auto& row : rows) {
    const std::string& schema = row.fields[0];
    const std::string& input = row.fields[1];
    const std::string& context = row.fields[2];
    const std::string& target = row.fields[3];
    const std::string& group = row.fields[4];
    engine.UseSchema(schema);

    int learned = 0;
    if (group == "learned_word") {
      for (int attempt = 0; attempt < 3; ++attempt) {
        engine.Reset();
        rime::PinyinRankScope scope(false, "");
        engine.Type(input);
        const bool ok = schema == "rime_ice" ? LearnRime(engine, target)
                                              : LearnT9(engine, target);
        if (ok) ++learned;
      }
    }

    engine.Reset();
    const bool use_rank = ranking_enabled && context != "-";
    std::string preceding = use_rank ? context : std::string();
    size_t begin = preceding.size();
    for (int n = 0; n < 8 && begin > 0; ++n) {
      --begin;
      while (begin > 0 && (static_cast<unsigned char>(preceding[begin]) & 0xc0) == 0x80) --begin;
    }
    preceding.erase(0, begin);
    std::vector<std::string> candidates;
    long long microseconds = 0;
    {
      const auto start = std::chrono::steady_clock::now();
      engine.Type(input, preceding);
      candidates = engine.First(20);
      const auto end = std::chrono::steady_clock::now();
      microseconds = std::chrono::duration_cast<std::chrono::microseconds>(end - start).count();
    }

    std::cout << row.fields[0];
    for (std::size_t i = 1; i < row.fields.size(); ++i) std::cout << '\t' << row.fields[i];
    std::cout << '\t' << learned << '\t' << microseconds;
    for (const auto& candidate : candidates) std::cout << '\t' << candidate;
    std::cout << '\n';
  }
  std::cout.flush();
  engine.Reset();
  api->destroy_session(engine.session);
  api->finalize();
  return 0;
}
