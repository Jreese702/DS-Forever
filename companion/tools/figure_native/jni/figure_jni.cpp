// JNI for libfigure (FigureNative.kt). Arrays are pinned or copied for the time of one call; nothing is kept between calls except the
// calling thread's last message.
#include <jni.h>

#include "../src/figure.h"

#include <new>

namespace {
thread_local std::string lastMessage;

void say(const char* s) noexcept {
    try {
        lastMessage = s;
    } catch (...) {
        lastMessage.clear();
    }
}

// the blobs of a call; a slot that is null in Kotlin stays an empty blob
class Pinned {
public:
    Pinned(JNIEnv* env, jobjectArray a) : env_(env) {
        const jsize n = a ? env->GetArrayLength(a) : 0;
        if (n > 1024) return;
        held_.reserve(static_cast<size_t>(n));
        blobs.reserve(static_cast<size_t>(n));
        // every array keeps its handle until the call ends: ask for that many
        if (env->EnsureLocalCapacity(n + 8) != 0) return;
        for (jsize i = 0; i < n; ++i) add(static_cast<jbyteArray>(env->GetObjectArrayElement(a, i)));
        ok = !env->ExceptionCheck();
    }
    Pinned(JNIEnv* env, jbyteArray a) : env_(env) {
        held_.reserve(1);
        blobs.reserve(1);
        add(a);
        ok = !env->ExceptionCheck();
    }
    ~Pinned() {
        for (const auto& h : held_) {
            env_->ReleaseByteArrayElements(h.first, h.second, JNI_ABORT);
            env_->DeleteLocalRef(h.first);
        }
    }
    Pinned(const Pinned&) = delete;
    Pinned& operator=(const Pinned&) = delete;
    std::vector<fig::Blob> blobs;
    bool ok = false;

private:
    void add(jbyteArray a) {
        fig::Blob b;
        if (a && !env_->ExceptionCheck()) {
            if (jbyte* p = env_->GetByteArrayElements(a, nullptr)) {
                held_.emplace_back(a, p);
                b = {reinterpret_cast<const uint8_t*>(p), static_cast<size_t>(env_->GetArrayLength(a))};
            }
        }
        blobs.push_back(b);
    }
    JNIEnv* env_;
    std::vector<std::pair<jbyteArray, jbyte*>> held_;
};

std::string text(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    if (!c) return {};
    std::string out;
    try {
        out = c;
    } catch (...) {
        env->ReleaseStringUTFChars(s, c);
        throw;
    }
    env->ReleaseStringUTFChars(s, c);
    return out;
}

struct Flag {
    JNIEnv* env;
    jbooleanArray a;
};
bool asked(void* p) {
    const Flag* f = static_cast<const Flag*>(p);
    jboolean v = JNI_FALSE;
    f->env->GetBooleanArrayRegion(f->a, 0, 1, &v);
    return v == JNI_TRUE;
}

// null with a message instead of a Java exception, also when the JVM itself is out of memory
template <class R, class F>
R guarded(JNIEnv* env, F f) noexcept {
    R r = nullptr;
    try {
        say("");
        r = f();
    } catch (const std::exception& e) {
        say(e.what());
    } catch (...) {
        say("unknown");
    }
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        say("out of memory");
        r = nullptr;
    }
    return r;
}

jintArray drawn(JNIEnv* env, jstring desc, jobjectArray blobs, jint w, jint h, jbooleanArray stop) {
    return guarded<jintArray>(env, [&]() -> jintArray {
        const std::string d = text(env, desc);
        fig::Picture pic;
        std::string error;
        {
            const Pinned in(env, blobs);
            if (!in.ok) return say("the blobs cannot be read"), nullptr;
            Flag flag{env, stop};
            const bool can = stop && env->GetArrayLength(stop) > 0;
            if (!fig::draw(d, in.blobs, w, h, can ? fig::Stop{asked, &flag} : fig::Stop{}, pic, error)) return say(error.c_str()), nullptr;
        }
        const jsize n = static_cast<jsize>(pic.argb.size());
        jintArray out = env->NewIntArray(n);
        if (!out) return nullptr;
        env->SetIntArrayRegion(out, 0, n, reinterpret_cast<const jint*>(pic.argb.data()));
        say(pic.notes.c_str());
        return out;
    });
}
}  // namespace

extern "C" {
JNIEXPORT jintArray JNICALL Java_com_jrees_wowcompanion_FigureNative_draw(JNIEnv* env, jclass, jstring desc, jobjectArray blobs, jint w, jint h) {
    return drawn(env, desc, blobs, w, h, nullptr);
}

JNIEXPORT jintArray JNICALL Java_com_jrees_wowcompanion_FigureNative_drawUntil(JNIEnv* env, jclass, jstring desc, jobjectArray blobs, jint w, jint h,
                                                                               jbooleanArray stop) {
    return drawn(env, desc, blobs, w, h, stop);
}

JNIEXPORT jintArray JNICALL Java_com_jrees_wowcompanion_FigureNative_needs(JNIEnv* env, jclass, jstring desc, jobjectArray blobs) {
    return guarded<jintArray>(env, [&]() -> jintArray {
        const std::string d = text(env, desc);
        std::vector<int32_t> ids;
        std::string error;
        {
            const Pinned in(env, blobs);
            if (!in.ok) return say("the blobs cannot be read"), nullptr;
            if (!fig::needs(d, in.blobs, ids, error)) return say(error.c_str()), nullptr;
        }
        jintArray out = env->NewIntArray(static_cast<jsize>(ids.size()));
        if (out && !ids.empty()) env->SetIntArrayRegion(out, 0, static_cast<jsize>(ids.size()), reinterpret_cast<const jint*>(ids.data()));
        return out;
    });
}

JNIEXPORT jbyteArray JNICALL Java_com_jrees_wowcompanion_FigureNative_slim(JNIEnv* env, jclass, jbyteArray m2) {
    return guarded<jbyteArray>(env, [&]() -> jbyteArray {
        std::vector<uint8_t> small;
        std::string error;
        {
            const Pinned in(env, m2);
            if (!in.ok || in.blobs.empty()) return say("the file cannot be read"), nullptr;
            if (!fig::slim(in.blobs[0], small, error)) return say(error.c_str()), nullptr;
        }
        jbyteArray out = env->NewByteArray(static_cast<jsize>(small.size()));
        if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(small.size()), reinterpret_cast<const jbyte*>(small.data()));
        return out;
    });
}

JNIEXPORT jint JNICALL Java_com_jrees_wowcompanion_FigureNative_skinOf(JNIEnv* env, jclass, jbyteArray m2) {
    try {
        const Pinned in(env, m2);
        const jint id = in.ok && !in.blobs.empty() ? fig::skinOf(in.blobs[0]) : 0;
        if (env->ExceptionCheck()) env->ExceptionClear();
        return id;
    } catch (...) {
        return 0;
    }
}

JNIEXPORT jstring JNICALL Java_com_jrees_wowcompanion_FigureNative_lastError(JNIEnv* env, jclass) {
    return env->NewStringUTF(lastMessage.c_str());
}
}  // extern "C"
