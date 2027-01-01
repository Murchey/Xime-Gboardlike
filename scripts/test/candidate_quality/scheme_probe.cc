// Replay a trusted fixture against APK librime with a disposable Rime directory.
#include <rime_api.h>
#include <rime/segmentation.h>
#include <rime/ticket.h>
#include <rime/gear/memory.h>
#include "t9_processor.h"
#include <chrono>
#include <cstdlib>
#include <iostream>
#include <string>
#include <vector>

namespace {
[[noreturn]] void Fail(const std::string& error) {
  std::cerr << "scheme_probe: " << error << "\n";
  std::exit(1);
}

struct Engine {
  RimeApi* api;
  RimeSessionId session;
  std::string schema;

  std::string DrainCommit() const {
    RIME_STRUCT(RimeCommit, commit);
    if (!api->get_commit(session, &commit)) return {};
    std::string text = commit.text ? commit.text : "";
    api->free_commit(&commit);
    return text;
  }

  std::string Type(const std::string& id, const std::string& keys) {
    if (schema == "t9_pinyin") {
      if (auto* t9 = rime::T9ProcessorRequire()) t9->ClearComposition(1);
    }
    api->clear_composition(session);
    DrainCommit();
    if (id != schema) {
      if (!api->select_schema(session, id.c_str())) Fail("select_schema: " + id);
      api->set_option(session, "ascii_mode", false);
      schema = id;
    }
    auto* t9 = schema == "t9_pinyin" ? rime::T9ProcessorRequire() : nullptr;
    if (schema == "t9_pinyin" && !t9) Fail("T9 processor unavailable");
    std::string committed;
    for (unsigned char key : keys) {
      api->process_key(session, key, 0);
      if (t9) t9->FlushRimeInput();
      committed += DrainCommit();
    }
    return committed;
  }

  std::vector<std::string> Candidates() const {
    std::vector<std::string> candidates;
    RimeCandidateListIterator iter;
    if (!api->candidate_list_begin(session, &iter)) return candidates;
    while (candidates.size() < 20 && api->candidate_list_next(&iter))
      candidates.emplace_back(iter.candidate.text ? iter.candidate.text : "");
    api->candidate_list_end(&iter);
    return candidates;
  }

  void Learn(const std::string& id, const std::string& code, const std::string& target) {
    if (id != "wubi86" && id != "wubi98") Fail("learning is limited to Wubi");
    for (int n = 0; n < 8; ++n) {
      if (!Type(id, code).empty()) Fail("automatic commit while learning: " + code);
      auto candidates = Candidates();
      size_t found = 0;
      while (found < candidates.size() && candidates[found] != target) ++found;
      if (found == candidates.size() || !api->select_candidate(session, found) ||
          DrainCommit() != target)
        Fail("cannot learn: " + id + " " + code + " " + target);
    }
  }
};
}  // namespace

int main(int argc, char** argv) {
  if (argc < 2 || (argc - 2) % 3 || argv[1][0] != '/')
    Fail("usage: scheme_probe /absolute/disposable/data [wubi_schema code target]...");
  const std::string data = argv[1];
  if (data.rfind("/data/local/tmp/xg_", 0) != 0 || data.find("/../") != std::string::npos ||
      data.back() == '.')
    Fail("use a new test directory under /data/local/tmp/");
  RimeApi* api = rime_get_api();
  if (!api) Fail("Rime API unavailable");
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = traits.user_data_dir = traits.log_dir = data.c_str();
  traits.app_name = "rime.xgschemeprobe";
  traits.min_log_level = 2;
  api->setup(&traits);
  api->initialize(&traits);
  if (api->start_maintenance(true)) api->join_maintenance_thread();
  rime::SetUserDictLearningEnabled(argc > 2);
  Engine engine{api, api->create_session(), ""};
  if (!engine.session) Fail("create_session");
  for (int i = 2; i < argc; i += 3) engine.Learn(argv[i], argv[i+1], argv[i+2]);
  std::string id, keys, target;
  while (std::cin >> id) {
    if (!(std::cin >> keys >> target)) Fail("incomplete input row");
    const auto start = std::chrono::steady_clock::now();
    const auto committed = engine.Type(id, keys);
    const auto candidates = engine.Candidates();
    const auto time = std::chrono::duration_cast<std::chrono::microseconds>(
        std::chrono::steady_clock::now() - start).count();
    std::cout << id << '\t' << keys << '\t' << target << '\t' << time << '\t' << committed;
    for (const auto& word : candidates) std::cout << '\t' << word;
    std::cout << '\n';
  }
  api->destroy_session(engine.session);
  api->finalize();
}
