// 候选重排 MNN 推理 JNI。模型合同：input_ids int32[1,L] -> logits float[1,L,V]。
// 输入仅喂入序列前 N-1 个 token；最后一个 token 只作为前一位置预测目标；scoreStarts 起的目标参与总分。
#include <jni.h>
#include <android/log.h>
#include <MNN/Interpreter.hpp>
#include <MNN/Tensor.hpp>
#include "mnn_backend.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#define TAG "RerankMnn"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {
constexpr int kMaxInputTokens = 63;
constexpr int kThreads = 2;

std::mutex gRerankMutex;
std::shared_ptr<MNN::Interpreter> gRerankNet;
MNN::Session* gRerankSession = nullptr;

void ReleaseLocked() {
    if (gRerankNet && gRerankSession) {
        gRerankNet->releaseSession(gRerankSession);
    }
    gRerankSession = nullptr;
    gRerankNet.reset();
}

std::string ToString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return out;
}
}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_kingzcheung_xime_rerank_RerankMnnNative_nativeLoad(JNIEnv* env, jobject, jstring model_path) {
    std::lock_guard<std::mutex> lock(gRerankMutex);
    ReleaseLocked();
    const std::string path = ToString(env, model_path);
    auto net = std::shared_ptr<MNN::Interpreter>(MNN::Interpreter::createFromFile(path.c_str()));
    if (!net) {
        LOGE("load MNN model failed: %s", path.c_str());
        return JNI_FALSE;
    }
    MNN::ScheduleConfig config;
    MNN::BackendConfig backend;
    xime_mnn::ApplyBackend(config, backend, xime_mnn::kBackendCpu, kThreads,
                           MNN::BackendConfig::Precision_Normal);
    MNN::Session* session = net->createSession(config);
    if (!session) {
        LOGE("create MNN session failed");
        return JNI_FALSE;
    }
    MNN::Tensor* input = net->getSessionInput(session, "input_ids");
    if (!input) input = net->getSessionInput(session, nullptr);
    MNN::Tensor* output = net->getSessionOutput(session, "logits");
    if (!output) output = net->getSessionOutput(session, nullptr);
    if (!input || !output) {
        LOGE("model IO tensors not found");
        net->releaseSession(session);
        return JNI_FALSE;
    }
    gRerankNet = std::move(net);
    gRerankSession = session;
    LOGI("candidate rerank MNN loaded: %s", path.c_str());
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_kingzcheung_xime_rerank_RerankMnnNative_nativeRelease(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(gRerankMutex);
    ReleaseLocked();
}

// 返回每条序列从 scoreStarts[i]+1 到末尾所有目标 token 的总 logprob（序列对数概率）。
// 自训词级模型传 [BOS, ctx..., candidate..., EOS]；上游连续流模型传 [prefix/ctx..., candidate...]，不含 BOS/EOS。
extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_kingzcheung_xime_rerank_RerankMnnNative_nativeScore(
    JNIEnv* env, jobject, jobjectArray sequences, jintArray score_starts) {
    std::lock_guard<std::mutex> lock(gRerankMutex);
    if (!gRerankNet || !gRerankSession || !sequences || !score_starts) return nullptr;
    const jsize count = env->GetArrayLength(sequences);
    if (count <= 0 || env->GetArrayLength(score_starts) < count) return nullptr;
    jint* starts = env->GetIntArrayElements(score_starts, nullptr);
    if (!starts) return nullptr;
    std::vector<double> results(static_cast<size_t>(count), 0.0);
    bool ok = true;
    for (jsize i = 0; i < count && ok; ++i) {
        jintArray seq = static_cast<jintArray>(env->GetObjectArrayElement(sequences, i));
        if (!seq) { ok = false; break; }
        const jsize seq_len = env->GetArrayLength(seq);
        jint* ids = env->GetIntArrayElements(seq, nullptr);
        if (!ids) {
            env->DeleteLocalRef(seq);
            ok = false;
            break;
        }
        const int input_len = seq_len - 1;
        const int score_start = starts[i];
        if (seq_len < 2 || input_len > kMaxInputTokens || score_start < 0 || score_start >= input_len) {
            LOGE("invalid sequence len=%d start=%d", seq_len, score_start);
            ok = false;
        }
        if (ok) {
            MNN::Tensor* input = gRerankNet->getSessionInput(gRerankSession, "input_ids");
            if (!input) input = gRerankNet->getSessionInput(gRerankSession, nullptr);
            if (!input) {
                ok = false;
            } else {
                gRerankNet->resizeTensor(input, {1, input_len});
                gRerankNet->resizeSession(gRerankSession);
                MNN::Tensor host_input(input, input->getDimensionType());
                int32_t* dst = host_input.host<int32_t>();
                if (!dst) {
                    ok = false;
                } else {
                    for (int k = 0; k < input_len; ++k) dst[k] = static_cast<int32_t>(ids[k]);
                    input->copyFromHostTensor(&host_input);
                    gRerankNet->runSession(gRerankSession);
                    MNN::Tensor* output = gRerankNet->getSessionOutput(gRerankSession, "logits");
                    if (!output) output = gRerankNet->getSessionOutput(gRerankSession, nullptr);
                    if (!output) {
                        ok = false;
                    } else {
                        MNN::Tensor host_output(output, output->getDimensionType());
                        output->copyToHostTensor(&host_output);
                        const auto& shape = host_output.shape();
                        if (shape.size() != 3 || shape[0] != 1 || shape[1] != input_len) {
                            LOGE("unexpected output shape, rank=%zu", shape.size());
                            ok = false;
                        } else {
                            const int vocab = static_cast<int>(shape[2]);
                            const float* logits = host_output.host<float>();
                            if (!logits || vocab <= 4) {
                                ok = false;
                            } else {
                                double sum = 0.0;
                                int scored = 0;
                                for (int t = score_start; t < input_len && ok; ++t) {
                                    const int target = static_cast<int>(ids[t + 1]);
                                    if (target < 0 || target >= vocab) {
                                        ok = false;
                                        break;
                                    }
                                    const float* row = logits + static_cast<size_t>(t) * vocab;
                                    float max_logit = row[0];
                                    for (int v = 1; v < vocab; ++v) {
                                        if (row[v] > max_logit) max_logit = row[v];
                                    }
                                    double sum_exp = 0.0;
                                    for (int v = 0; v < vocab; ++v) {
                                        sum_exp += std::exp(static_cast<double>(row[v]) - max_logit);
                                    }
                                    if (!(sum_exp > 0.0) || !std::isfinite(sum_exp)) {
                                        ok = false;
                                        break;
                                    }
                                    sum += static_cast<double>(row[target]) - max_logit - std::log(sum_exp);
                                    ++scored;
                                }
                                if (ok && scored > 0) {
                                    results[static_cast<size_t>(i)] = sum;
                                } else {
                                    ok = false;
                                }
                            }
                        }
                    }
                }
            }
        }
        env->ReleaseIntArrayElements(seq, ids, JNI_ABORT);
        env->DeleteLocalRef(seq);
    }
    env->ReleaseIntArrayElements(score_starts, starts, JNI_ABORT);
    if (!ok) return nullptr;
    jdoubleArray result = env->NewDoubleArray(count);
    if (!result) return nullptr;
    env->SetDoubleArrayRegion(result, 0, count, results.data());
    return result;
}
