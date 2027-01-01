#include <stdio.h>
#include <string.h>
#include <time.h>
#include <rime_api.h>
#include <jni.h>
extern void Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9FlushRimeInput(JNIEnv *, jobject, jbyteArray);
static long long micros(void) {
  struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t);
  return t.tv_sec * 1000000LL + t.tv_nsec / 1000;
}
int main(int argc, char **argv) {
  if (argc != 2) return 1;
  RimeApi *api = rime_get_api();
  RIME_STRUCT(RimeTraits, t);
  t.shared_data_dir = t.user_data_dir = t.log_dir = argv[1];
  t.min_log_level = 2; t.app_name = "rime.xgprobe";
  api->setup(&t); api->initialize(&t);
  if (api->start_maintenance(1)) api->join_maintenance_thread();
  RimeSessionId s = api->create_session(); if (!s) return 2;
  char schema[64], last[64] = "", code[256], target[256];
  while (scanf("%63s %255s %255s", schema, code, target) == 3) {
    api->clear_composition(s);
    if (strcmp(last, schema)) {
      if (!api->select_schema(s, schema)) return 3;
      strcpy(last, schema); api->set_option(s, "ascii_mode", 0);
    }
    long long start = micros();
    for (char *p = code; *p; ++p) {
      api->process_key(s, *p, 0);
      if (!strcmp(schema, "t9_pinyin"))
        Java_com_kingzcheung_xime_rime_RimeEngine_nativeT9FlushRimeInput(NULL, NULL, NULL);
    }
    RIME_STRUCT(RimeContext, ctx);
    if (!api->get_context(s, &ctx)) return 4;
    printf("%s\t%s\t%s\t%lld", schema, code, target, micros()-start);
    for (int i = 0; i < ctx.menu.num_candidates && i < 20; ++i) printf("\t%s", ctx.menu.candidates[i].text);
    puts(""); fflush(stdout); api->free_context(&ctx);
  }
  api->destroy_session(s); api->finalize(); return 0;
}
