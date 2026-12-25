// 邻键误触纠错 JNI：
//   1) 几何先验侧信道：Kotlin 把最近按键的 (字母, off_x, off_y) 送入插件
//   2) schema 补丁注入：把 correction_translator 注入目标方案（托管块协议）
//   3) 模型与词频表路径：从 assets 解出的 channel.mnn / wubi_freq.bin
#include <jni.h>

#include <android/log.h>

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <sstream>
#include <string>
#include <vector>

#include "correction_translator.h"

#define LOG_TAG "CorrectionJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// 注入补丁的版本号：参数集一变就要 +1，老机器上的 custom.yaml 会被整段重写
const char* kPatchVersion = "2";

bool ReadFile(const std::string& path, std::string* out) {
  FILE* f = fopen(path.c_str(), "rb");
  if (!f)
    return false;
  fseek(f, 0, SEEK_END);
  long n = ftell(f);
  fseek(f, 0, SEEK_SET);
  if (n < 0) {
    fclose(f);
    return false;
  }
  out->resize(static_cast<size_t>(n));
  size_t got = fread(&(*out)[0], 1, static_cast<size_t>(n), f);
  fclose(f);
  out->resize(got);
  return true;
}

bool WriteFile(const std::string& path, const std::string& content) {
  FILE* f = fopen(path.c_str(), "wb");
  if (!f)
    return false;
  fwrite(content.c_str(), 1, content.size(), f);
  fclose(f);
  return true;
}

// 从 schema 文本提取主 translator 的词典名（translator: 段下的 dictionary: 键）。
// 兼容 CRLF 行尾（部分五笔方案是 CRLF，直接按整行比较会漏判）。
std::string PrimaryDictionaryOf(const std::string& schema_content) {
  std::istringstream in(schema_content);
  std::string line;
  size_t translator_indent = std::string::npos;
  while (std::getline(in, line)) {
    const size_t indent = line.find_first_not_of(" \t\r");
    if (indent == std::string::npos || line[indent] == '#')
      continue;
    const size_t trimmed_end = line.find_last_not_of(" \t\r");
    if (trimmed_end == std::string::npos || trimmed_end < indent)
      continue;
    const size_t end = trimmed_end + 1;
    if (line.compare(indent, end - indent, "translator:") == 0) {
      translator_indent = indent;
      continue;
    }
    if (translator_indent != std::string::npos) {
      if (indent <= translator_indent)
        break;  // 离开 translator: 段
      const std::string key = "dictionary:";
      const size_t pos = line.find(key);
      if (pos != std::string::npos) {
        std::string value = line.substr(pos + key.size());
        // 去空白与行内注释
        const size_t hash = value.find('#');
        if (hash != std::string::npos) value.resize(hash);
        value.erase(0, value.find_first_not_of(" \t"));
        value.erase(value.find_last_not_of(" \t\r\"'") + 1);
        if (!value.empty()) return value;
      }
    }
  }
  return "";
}

// ---- 托管块（与 Kotlin SchemaCustomPatch 同一协议）----

bool ReadManagedBlock(const std::string& text, const std::string& begin,
                      const std::string& end, std::string* body) {
  const auto b = text.find(begin);
  if (b == std::string::npos) return false;
  const auto e = text.find(end, b);
  if (e == std::string::npos) return false;
  const auto start = text.find('\n', b);
  if (start == std::string::npos || start > e) {
    if (body) body->clear();
    return true;
  }
  if (body) *body = text.substr(start + 1, e - (start + 1));
  return true;
}

std::string RemoveManagedBlock(const std::string& text, const std::string& begin,
                               const std::string& end) {
  const auto b = text.find(begin);
  if (b == std::string::npos) return text;
  auto line_b = text.rfind('\n', b);
  line_b = (line_b == std::string::npos) ? 0 : line_b + 1;
  const auto e = text.find(end, b);
  if (e == std::string::npos) return text;
  const auto line_e = text.find('\n', e);
  const size_t after = (line_e == std::string::npos) ? text.size() : line_e + 1;
  return text.substr(0, line_b) + text.substr(after);
}

std::string ReplaceManagedBlock(const std::string& text, const std::string& begin,
                                const std::string& end, const std::string& body) {
  std::string base = RemoveManagedBlock(text, begin, end);
  while (!base.empty() && (base.back() == '\n' || base.back() == '\r' ||
                           base.back() == ' ' || base.back() == '\t'))
    base.pop_back();
  if (body.empty()) return base.empty() ? "" : base + "\n";
  std::string rendered = "  " + begin + "\n" + body;
  if (!rendered.empty() && rendered.back() != '\n') rendered += "\n";
  rendered += "  " + end;
  if (base.empty()) return "patch:\n" + rendered + "\n";
  // 找到 patch: 行并插入其后
  size_t patch_line = std::string::npos;
  {
    std::istringstream in(base);
    std::string line;
    size_t pos = 0;
    while (std::getline(in, line)) {
      const size_t endpos = pos + line.size();
      std::string trimmed = line;
      while (!trimmed.empty() && (trimmed.back() == '\r' || trimmed.back() == ' '))
        trimmed.pop_back();
      if (trimmed == "patch:") {
        patch_line = endpos;
        break;
      }
      pos = endpos + 1;
    }
  }
  if (patch_line == std::string::npos)
    return base + "\n\npatch:\n" + rendered + "\n";
  return base.substr(0, patch_line) + "\n" + rendered + base.substr(patch_line) + "\n";
}

void ApplyTaps(JNIEnv* env, jbyteArray letters, jfloatArray off_x,
               jfloatArray off_y) {
  if (!letters || !off_x || !off_y) {
    correction_clear_taps();
    return;
  }
  const jsize n = env->GetArrayLength(letters);
  if (n <= 0 || env->GetArrayLength(off_x) != n || env->GetArrayLength(off_y) != n) {
    correction_clear_taps();
    return;
  }
  jbyte* l = env->GetByteArrayElements(letters, nullptr);
  jfloat* ox = env->GetFloatArrayElements(off_x, nullptr);
  jfloat* oy = env->GetFloatArrayElements(off_y, nullptr);
  std::vector<char> ls(static_cast<size_t>(n));
  for (jsize i = 0; i < n; ++i)
    ls[i] = static_cast<char>(l[i]);
  correction_set_taps(ls.data(), ox, oy, n);
  env->ReleaseByteArrayElements(letters, l, JNI_ABORT);
  env->ReleaseFloatArrayElements(off_x, ox, JNI_ABORT);
  env->ReleaseFloatArrayElements(off_y, oy, JNI_ABORT);
}

}  // namespace

extern "C" {

// 插件日志文件（插件内部直接写文件，不依赖 logcat / JNI 回调）
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetLogFile(JNIEnv* env, jclass,
                                                                      jstring j_path) {
  const char* p = j_path ? env->GetStringUTFChars(j_path, nullptr) : nullptr;
  correction_set_log_file(p);
  LOGI("plugin log file: %s", p ? p : "(null)");
  if (p) env->ReleaseStringUTFChars(j_path, p);
}

// ---- 1) 几何先验侧信道 ----
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetTaps(
    JNIEnv* env, jclass, jbyteArray letters, jfloatArray off_x, jfloatArray off_y) {
  ApplyTaps(env, letters, off_x, off_y);
}

// 兼容 Gboard 仿版的增强版入口：结构化信道只用按键与落点偏移，空间候选忽略。
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetTapsEx(
    JNIEnv* env, jclass, jbyteArray letters, jfloatArray off_x, jfloatArray off_y,
    jbyteArray, jfloatArray, jintArray, jint) {
  ApplyTaps(env, letters, off_x, off_y);
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetKeyGeometry(
    JNIEnv*, jclass, jfloatArray, jfloatArray) {
  // 结构化信道使用内置键位几何（与端上键盘布局一致），备用真实几何不参与打分。
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeClearTaps(JNIEnv*,
                                                                     jclass) {
  correction_clear_taps();
}

JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetEnabled(JNIEnv*,
                                                                      jclass,
                                                                      jboolean on) {
  correction_set_enabled(on ? 1 : 0);
}

// 模型路径：channel 仅 use_mlp 时需要；第二参数是插件自带词频表
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetModelPaths(
    JNIEnv* env, jclass, jstring j_channel, jstring j_codes) {
  const char* c = j_channel ? env->GetStringUTFChars(j_channel, nullptr) : nullptr;
  const char* t = j_codes ? env->GetStringUTFChars(j_codes, nullptr) : nullptr;
  correction_set_model_paths(c, t);
  if (c) env->ReleaseStringUTFChars(j_channel, c);
  if (t) env->ReleaseStringUTFChars(j_codes, t);
  LOGI("model paths: channel=%s freq=%s", c ? c : "(null)", t ? t : "(null)");
}

// 端上自校准的信道宽度（键宽/键高单位）；<=0 表示回退插件默认值
JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeSetChannelParams(
    JNIEnv*, jclass, jfloat sigma_x, jfloat sigma_y) {
  correction_set_channel_params(static_cast<float>(sigma_x),
                                static_cast<float>(sigma_y));
  LOGI("channel params: sx=%.3f sy=%.3f", static_cast<double>(sigma_x),
       static_cast<double>(sigma_y));
}

// ---- 2) schema 补丁注入（幂等） ----
// 目标方案由 Kotlin 侧按配置筛选；走托管块协议，只维护自己的块。
JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_correction_CorrectionNative_nativeEnsureCorrectedSchemaPatch(
    JNIEnv* env, jclass, jstring j_schema, jstring j_user_data_dir) {
  const char* schema_c = env->GetStringUTFChars(j_schema, nullptr);
  const char* dir_c = env->GetStringUTFChars(j_user_data_dir, nullptr);
  std::string schema(schema_c), dir(dir_c);
  env->ReleaseStringUTFChars(j_schema, schema_c);
  env->ReleaseStringUTFChars(j_user_data_dir, dir_c);

  const std::string schema_path = dir + "/" + schema + ".schema.yaml";
  std::string schema_content;
  if (!ReadFile(schema_path, &schema_content) || schema_content.empty()) {
    LOGI("schema file not found: %s", schema_path.c_str());
    return JNI_FALSE;
  }
  const std::string dict_name = PrimaryDictionaryOf(schema_content);
  if (dict_name.empty()) {
    LOGI("no translator/dictionary in schema, skip: %s", schema.c_str());
    return JNI_FALSE;  // 无主词典的方案（纯 reverse_lookup 等）不纠错
  }
  const std::string dict_key = "\"correction_translator/dictionary\": " + dict_name;
  const std::string custom_path = dir + "/" + schema + ".custom.yaml";
  std::string custom;
  ReadFile(custom_path, &custom);

  static const char* kBlockBegin = "# >>> xime:correction";
  static const char* kBlockEnd = "# <<< xime:correction";

  std::vector<std::string> patch_lines = {
      "  \"engine/translators/@before 0\": correction_translator",
      "  \"correction/enable\": true",
      "  \"correction/mode\": append",
      "  \"correction/lambda\": 1.0",
      "  \"correction/margin\": 1.0",
      "  \"correction/max_candidates\": 3",
      "  \"correction/min_code_length\": 2",
      "  \"correction/patch_version\": " + std::string(kPatchVersion),
      "  " + dict_key,
  };
  // 只对五笔四码型码表启用死路阈值与两处邻键替换；拼音等变长码表关闭。
  if (dict_name.find("wubi") != std::string::npos) {
    patch_lines.push_back("  \"correction/dead_end_len\": 4");
    patch_lines.push_back("  \"correction/double_error_len\": 4");
  } else {
    patch_lines.push_back("  \"correction/dead_end_len\": 0");
    patch_lines.push_back("  \"correction/double_error_len\": 0");
  }
  std::string body;
  for (const auto& line : patch_lines) body += line + "\n";

  // 首次迁移：摘掉旧版无标记的 correction 行（仅这一次）。
  std::string base = custom;
  if (!ReadManagedBlock(custom, kBlockBegin, kBlockEnd, nullptr)) {
    std::string stripped;
    std::istringstream in(custom);
    std::string line;
    while (std::getline(in, line)) {
      if (line.find("correction/") != std::string::npos ||
          line.find("correction_translator") != std::string::npos)
        continue;
      stripped += line + "\n";
    }
    base = stripped;
  }

  const std::string next = ReplaceManagedBlock(base, kBlockBegin, kBlockEnd, body);
  if (next == custom) return JNI_FALSE;
  if (!WriteFile(custom_path, next)) {
    LOGE("failed to write %s", custom_path.c_str());
    return JNI_FALSE;
  }
  LOGI("injected correction_translator into %s", custom_path.c_str());
  return JNI_TRUE;
}

}  // extern "C"
