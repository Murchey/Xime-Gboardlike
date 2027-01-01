// Link against the APK’s librime_jni.so. Only run with a fresh, isolated user directory.
#include <rime_api.h>
#include <rime/dict/user_db.h>
#include <rime/ticket.h>
#include <rime/segmentation.h>
#include <rime/gear/memory.h>
#include <rime/gear/translator_commons.h>
#include "t9_filter.h"
#include "t9_processor.h"
#include <cstdio>
#include <cstdlib>

using namespace rime;

static void check(bool ok, const char* what) {
    if (!ok) {
        fprintf(stderr, "FAILED: %s\n", what);
        std::exit(1);
    }
}

// No uniquifier: replaying the fifth item must fail even if the UI hides it.
static void check_window(int count, bool convert) {
    auto source = New<FifoTranslation>();
    CandidateList expected;
    int lifted = 0;
    for (int i = 0; i < count; ++i) {
        const bool single = i == 4 || i == 6 || i == 8 || i == 10 || i == 12;
        auto entry = New<DictEntry>();
        entry->text = single ? "你" : "你好";
        entry->comment = single ? "ni" : "ni hao";
        entry->preedit = single ? "64" : "64426";
        entry->code.resize(single ? 1 : 2);
        auto item = New<Phrase>(nullptr, "phrase", 0, entry->preedit.size(), entry);
        source->Append(item);
        if (single && i >= 5 && lifted < 3) {
            expected.insert(expected.begin() + 5 + lifted, item);
            ++lifted;
        } else {
            expected.push_back(item);
        }
    }
    T9Translation filtered(source, ' ', 39, convert, 5, 3);
    for (const auto& item : expected) {
        check(!filtered.exhausted(), "dropped candidate");
        check(Candidate::GetGenuineCandidate(filtered.Peek()) == item, "candidate order/identity");
        filtered.Next();
    }
    check(filtered.exhausted(), "extra candidate after window");
}

int main(int argc, char** argv) {
    for (int n : {0, 1, 4, 5, 6, 20, 105, 106, 145}) {
        check_window(n, false);
        check_window(n, true);
    }
    puts("PASS: 18 window/identity checks");
    if (argc == 1) return 0;
    check(argc == 2, "expected one isolated Rime directory");
    RimeApi* api = rime_get_api();
    RIME_STRUCT(RimeTraits, traits);
    traits.shared_data_dir = traits.user_data_dir = traits.log_dir = argv[1];
    traits.app_name = "rime.qualitycheck";
    traits.min_log_level = 2;
    api->setup(&traits);
    api->initialize(&traits);
    if (api->start_maintenance(true)) api->join_maintenance_thread();
    auto s = api->create_session();
    check(s && api->select_schema(s, "t9_pinyin"), "select T9");
    api->set_option(s, "ascii_mode", false);
    auto* proc = T9ProcessorRequire();
    check(proc, "T9 processor");
    auto type = [&](const string& code) {
        proc->ClearComposition(1);
        for (char c : code) {
            api->process_key(s, c, 0);
            proc->FlushRimeInput();
        }
    };
    auto choose = [&](const string& word, int length, bool full) {
        RIME_STRUCT(RimeContext, context);
        check(api->get_context(s, &context), "Rime context");
        string comment;
        for (int i = 0; i < context.menu.num_candidates; i++) {
            const auto& c = context.menu.candidates[i];
            if (word == c.text && c.comment) comment = c.comment;
        }
        api->free_context(&context);
        check(!comment.empty(), word.c_str());
        check(proc->SelectCandidate(comment, word, length) == full, "consumption boundary");
        proc->FlushRimeInput();
        if (!full) {
            const auto remaining = proc->GetRemainingDigits();
            check(!remaining.empty() && api->set_input(s, remaining.c_str()), "resend remaining digits");
        }
        return comment;
    };
    SetUserDictLearningEnabled(false);
    type("94664486");
    check(!proc->MemorizeEntry("中国", choose("中国", 2, true)), "privacy: Rime");
    check(!proc->MemorizeEntry("X", "!"), "privacy: digit fallback");
    SetUserDictLearningEnabled(true);
    type("326926");
    check(proc->MemorizeEntry("饭碗", choose("饭碗", 2, true)), "select beyond promoted singles");
    type("64426");
    auto first = choose("你", 1, false);
    auto second = choose("好", 1, true);
    check(proc->MemorizeEntry("你好", first + " " + second), "two selections");
    type("64426");
    auto undo = choose("你", 1, false);
    check(proc->ForgetEntry("你", undo), "undo unlearned partial");
    api->destroy_session(s);
    auto* factory = Db::Require("userdb");
    check(factory, "userdb factory");
    the<Db> db(factory->Create("rime_ice"));
    check(db && db->OpenReadOnly(), "open isolated userdb");
    {
        std::map<string, int> entries;
        auto reader = db->QueryAll();
        string key, value;
        while (reader->GetNextRecord(&key, &value)) {
            if (key.find('\t') == string::npos) continue;
            entries[key] = UserDbValue(value).commits;
            printf("%s: %d\n", key.c_str(), entries[key]);
        }
        check(entries == std::map<string, int>{{"fan wan \t饭碗", 1}, {"ni \t你", 1}, {"hao \t好", 1}},
              "wrong keys/counts, private word, joined phrase, or undo tombstone");
    }
    db->Close();
    db.reset();
    api->finalize();
    puts("PASS: selective learning, real codes, privacy and partial undo");
}
