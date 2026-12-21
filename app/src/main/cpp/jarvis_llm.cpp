// JNI bridge between JARVIS (Kotlin) and llama.cpp.
//
// One model and one context at a time; the Kotlin side (LlmEngine) serialises every call with a
// mutex, so no locking is needed here beyond the atomic cancel flag. Tokens are streamed back as
// UTF-8 byte arrays containing only complete characters (JNI's NewStringUTF would corrupt emoji).

#include <jni.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

#ifdef __ANDROID__
#include <android/log.h>
#define LOG_TAG "JarvisLLM"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#include <cstdio>
#define LOGI(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#define LOGE(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#endif

namespace {

struct Engine {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    llama_batch_ext *batch = nullptr;
    int n_ctx = 0;
    int n_batch = 512;
    std::atomic<bool> cancel{false};
};

Engine g;
bool g_initialized = false;

void log_callback(ggml_log_level level, const char *text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) LOGE("%s", text);
}

bool abort_callback(void *) { return g.cancel.load(); }

void free_context() {
    if (g.batch) { llama_batch_ext_free(g.batch); g.batch = nullptr; }
    if (g.ctx) { llama_free(g.ctx); g.ctx = nullptr; }
}

void free_all() {
    free_context();
    if (g.model) { llama_model_free(g.model); g.model = nullptr; }
}

// Converts via String.getBytes("UTF-8"): GetStringUTFChars returns *modified* UTF-8, which
// encodes emoji as surrogate pairs that the tokenizer would see as garbage.
std::string jstr(JNIEnv *env, jstring s) {
    if (!s) return {};
    jclass strClass = env->GetObjectClass(s);
    jmethodID getBytes = env->GetMethodID(strClass, "getBytes", "(Ljava/lang/String;)[B");
    jstring enc = env->NewStringUTF("UTF-8");
    auto bytes = (jbyteArray) env->CallObjectMethod(s, getBytes, enc);
    std::string out;
    if (bytes) {
        const jsize n = env->GetArrayLength(bytes);
        out.resize(n);
        env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte *>(out.data()));
        env->DeleteLocalRef(bytes);
    }
    env->DeleteLocalRef(enc);
    env->DeleteLocalRef(strClass);
    return out;
}

jstring utf8_jstring(JNIEnv *env, const std::string &s) {
    // Build via byte[] + java String(bytes, UTF_8) so 4-byte characters survive.
    jbyteArray bytes = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(bytes, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    jclass strClass = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(strClass, "<init>", "([BLjava/lang/String;)V");
    jstring enc = env->NewStringUTF("UTF-8");
    auto result = (jstring) env->NewObject(strClass, ctor, bytes, enc);
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(enc);
    env->DeleteLocalRef(strClass);
    return result;
}

// Length of the longest prefix of `s` that ends on a complete UTF-8 character.
size_t complete_utf8_prefix(const std::string &s) {
    size_t n = s.size();
    size_t i = n;
    // Look back at most 3 bytes for a lead byte of an unfinished sequence.
    for (size_t back = 1; back <= 3 && back <= n; ++back) {
        unsigned char c = (unsigned char) s[n - back];
        if ((c & 0xC0) == 0x80) continue;          // continuation byte
        size_t need = (c & 0x80) == 0 ? 1 : (c & 0xE0) == 0xC0 ? 2 : (c & 0xF0) == 0xE0 ? 3 : (c & 0xF8) == 0xF0 ? 4 : 1;
        if (need > back) i = n - back;              // incomplete: cut before the lead byte
        break;
    }
    return i;
}

bool decode_tokens(const llama_token *tokens, int n_tokens, int pos0, bool logits_last) {
    for (int start = 0; start < n_tokens; start += g.n_batch) {
        if (g.cancel.load()) return false;
        const int count = std::min(g.n_batch, n_tokens - start);
        llama_batch_ext_clear(g.batch);
        for (int i = 0; i < count; ++i) {
            const int idx = llama_batch_ext_add_token(g.batch, 0, tokens[start + i]);
            const llama_pos pos = pos0 + start + i;
            llama_batch_ext_set_pos(g.batch, idx, &pos);
        }
        if (logits_last && start + count == n_tokens) llama_batch_ext_set_output_logits(g.batch, count - 1, true);
        const int ret = llama_process(g.ctx, LLAMA_PROCESS_TYPE_DECODE, g.batch);
        if (ret != 0) {
            LOGE("llama_process failed: %d", ret);
            return false;
        }
    }
    return true;
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeInit(JNIEnv *env, jobject, jstring nativeLibDir) {
    if (g_initialized) return;
    llama_log_set(log_callback, nullptr);
    const std::string dir = jstr(env, nativeLibDir);
    // Loads the best CPU backend variant this device supports (dotprod, i8mm, SVE, ...).
    if (!dir.empty()) ggml_backend_load_all_from_path(dir.c_str());
    else ggml_backend_load_all();
    llama_backend_init();
    g_initialized = true;
    LOGI("llama backend initialised: %s", llama_print_system_info());
}

JNIEXPORT jstring JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeSystemInfo(JNIEnv *env, jobject) {
    return utf8_jstring(env, llama_print_system_info());
}

/** Returns an empty string on success, otherwise an error message. */
JNIEXPORT jstring JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeLoad(JNIEnv *env, jobject, jstring jpath, jint nCtx, jint nThreads) {
    free_all();
    g.cancel = false;
    const std::string path = jstr(env, jpath);

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;  // CPU only: predictable memory use on mid-range phones
    mp.progress_callback = [](float, void *) { return !g.cancel.load(); };  // also lets a load be cancelled
    mp.progress_callback_user_data = nullptr;
    g.model = llama_model_load_from_file(path.c_str(), mp);
    if (!g.model) return utf8_jstring(env, "The model file could not be loaded. It may be corrupt or use an unsupported architecture.");

    llama_context_params cp = llama_context_default_params();
    const int train = llama_model_n_ctx_train(g.model);
    g.n_ctx = std::max(256, train > 0 ? std::min((int) nCtx, train) : (int) nCtx);
    g.n_batch = std::min(512, g.n_ctx);
    cp.n_ctx = g.n_ctx;
    cp.n_batch = g.n_batch;
    cp.n_ubatch = g.n_batch;
    cp.n_threads = nThreads;
    cp.n_threads_batch = nThreads;
    cp.abort_callback = abort_callback;
    cp.abort_callback_data = nullptr;
    g.ctx = llama_init_from_model(g.model, cp);
    if (!g.ctx) {
        free_all();
        return utf8_jstring(env, "Not enough memory to create the model context. Try a smaller context length or model.");
    }
    g.batch = llama_batch_ext_init(g.ctx);
    LOGI("model loaded: n_ctx=%d threads=%d", g.n_ctx, (int) nThreads);
    return utf8_jstring(env, "");
}

/** "description|params|bytes|n_ctx_train|n_ctx|hasTemplate" for the loaded model. */
JNIEXPORT jstring JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeModelInfo(JNIEnv *env, jobject) {
    if (!g.model) return utf8_jstring(env, "");
    char desc[256];
    llama_model_desc(g.model, desc, sizeof(desc));
    const char *tmpl = llama_model_chat_template(g.model, nullptr);
    std::string s = std::string(desc) + "|" + std::to_string(llama_model_n_params(g.model)) + "|" +
                    std::to_string(llama_model_size(g.model)) + "|" + std::to_string(llama_model_n_ctx_train(g.model)) + "|" +
                    std::to_string(g.n_ctx) + "|" + (tmpl ? "1" : "0");
    return utf8_jstring(env, s);
}

JNIEXPORT void JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeCancel(JNIEnv *, jobject) { g.cancel = true; }

JNIEXPORT void JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeUnload(JNIEnv *, jobject) { free_all(); }

/**
 * Formats [roles]/[contents] with the model's chat template, then streams the reply through
 * callback.onToken(byte[]) and returns "status|promptTokens|generatedTokens|promptMs|genMs".
 * status is one of: ok, cancelled, context_full, error:<message>.
 */
JNIEXPORT jstring JNICALL
Java_com_jarvis_assistant_ai_LlamaBridge_nativeGenerate(
        JNIEnv *env, jobject, jobjectArray roles, jobjectArray contents,
        jint maxTokens, jfloat temperature, jfloat topP, jint topK, jfloat repeatPenalty, jint seed,
        jobject callback) {
    if (!g.model || !g.ctx) return utf8_jstring(env, "error:No model is loaded.|0|0|0|0");
    g.cancel = false;

    // ---- prompt
    const jsize n = env->GetArrayLength(roles);
    std::vector<std::string> r(n), c(n);
    std::vector<llama_chat_message> msgs(n);
    for (jsize i = 0; i < n; ++i) {
        auto jr = (jstring) env->GetObjectArrayElement(roles, i);
        auto jc = (jstring) env->GetObjectArrayElement(contents, i);
        r[i] = jstr(env, jr);
        c[i] = jstr(env, jc);
        env->DeleteLocalRef(jr);
        env->DeleteLocalRef(jc);
    }
    for (jsize i = 0; i < n; ++i) msgs[i] = {r[i].c_str(), c[i].c_str()};

    const char *tmpl = llama_model_chat_template(g.model, nullptr);
    if (!tmpl) tmpl = "chatml";  // models without an embedded template get ChatML
    std::vector<char> buf(8192);
    int len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int32_t) buf.size());
    if (len < 0 && std::strcmp(tmpl, "chatml") != 0) {
        tmpl = "chatml";  // unknown custom template: fall back rather than fail
        len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int32_t) buf.size());
    }
    if (len < 0) return utf8_jstring(env, "error:Could not format the conversation for this model.|0|0|0|0");
    if (len > (int) buf.size()) {
        buf.resize(len);
        len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int32_t) buf.size());
    }
    const std::string prompt(buf.data(), len);

    const llama_vocab *vocab = llama_model_get_vocab(g.model);
    int n_prompt = -llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    std::vector<llama_token> tokens(std::max(0, n_prompt));
    if (n_prompt <= 0 || llama_tokenize(vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), n_prompt, true, true) < 0)
        return utf8_jstring(env, "error:Tokenisation failed.|0|0|0|0");
    if (n_prompt + 8 >= g.n_ctx) return utf8_jstring(env, "context_full|" + std::to_string(n_prompt) + "|0|0|0");

    // ---- callback
    jclass cbClass = env->GetObjectClass(callback);
    jmethodID onToken = env->GetMethodID(cbClass, "onToken", "([B)V");

    // ---- sampler
    llama_sampler *smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab), 64, repeatPenalty, 0.0f, 0.0f));
    if (temperature <= 0.0f) {
        llama_sampler_chain_add(smpl, llama_sampler_init_greedy());
    } else {
        if (topK > 0) llama_sampler_chain_add(smpl, llama_sampler_init_top_k(topK));
        llama_sampler_chain_add(smpl, llama_sampler_init_top_p(topP, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_min_p(0.05f, 1));
        llama_sampler_chain_add(smpl, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(smpl, llama_sampler_init_dist(seed < 0 ? LLAMA_DEFAULT_SEED : (uint32_t) seed));
    }

    // ---- prompt processing (fresh memory each turn; Kotlin re-sends the trimmed history)
    llama_memory_clear(llama_get_memory(g.ctx), true);
    const auto t0 = std::chrono::steady_clock::now();
    std::string status = "ok";
    if (!decode_tokens(tokens.data(), n_prompt, 0, true)) status = g.cancel.load() ? "cancelled" : "error:Prompt processing failed.";
    const auto t1 = std::chrono::steady_clock::now();

    // ---- generation
    int generated = 0;
    int pos = n_prompt;
    std::string pending;
    while (status == "ok" && generated < maxTokens) {
        if (g.cancel.load()) { status = "cancelled"; break; }
        if (pos + 1 >= g.n_ctx) { status = "context_full"; break; }
        llama_token tok = llama_sampler_sample(smpl, g.ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char piece[256];
        int np = llama_token_to_piece(vocab, tok, piece, sizeof(piece), 0, false);
        if (np > 0) pending.append(piece, np);
        const size_t ready = complete_utf8_prefix(pending);
        if (ready > 0) {
            jbyteArray arr = env->NewByteArray((jsize) ready);
            env->SetByteArrayRegion(arr, 0, (jsize) ready, reinterpret_cast<const jbyte *>(pending.data()));
            env->CallVoidMethod(callback, onToken, arr);
            env->DeleteLocalRef(arr);
            pending.erase(0, ready);
            if (env->ExceptionCheck()) { env->ExceptionClear(); status = "cancelled"; break; }
        }
        ++generated;
        if (!decode_tokens(&tok, 1, pos, true)) { status = g.cancel.load() ? "cancelled" : "error:Generation failed."; break; }
        ++pos;
    }
    const auto t2 = std::chrono::steady_clock::now();
    llama_sampler_free(smpl);
    env->DeleteLocalRef(cbClass);

    auto ms = [](auto a, auto b) { return (long long) std::chrono::duration_cast<std::chrono::milliseconds>(b - a).count(); };
    return utf8_jstring(env, status + "|" + std::to_string(n_prompt) + "|" + std::to_string(generated) + "|" +
                             std::to_string(ms(t0, t1)) + "|" + std::to_string(ms(t1, t2)));
}

}  // extern "C"
