#include "pole_discord_bridge.h"
#include <jni.h>
#include <cstdint>
#include <string>

static PoleDiscord* ptr(jlong h) { return reinterpret_cast<PoleDiscord*>(static_cast<uintptr_t>(h)); }
static std::string utf8(JNIEnv* env, jbyteArray bytes) {
    if (!bytes) return {};
    auto len = env->GetArrayLength(bytes);
    std::string value(static_cast<size_t>(len), '\0');
    if (len) env->GetByteArrayRegion(bytes, 0, len, reinterpret_cast<jbyte*>(&value[0]));
    // JNI GetStringUTFChars uses modified UTF-8; byte arrays preserve normal UTF-8 including emoji.
    if (value.find('\0') != std::string::npos || env->ExceptionCheck()) return {};
    return value;
}
#define JNI(name) Java_org_polemusic_discord_NativeBridge_##name
extern "C" JNIEXPORT jlong JNICALL JNI(nativeCreate)(JNIEnv*, jclass, jlong id) {
    if (id <= 0) return 0;
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(pole_discord_create(static_cast<uint64_t>(id))));
}
extern "C" JNIEXPORT void JNICALL JNI(nativePoll)(JNIEnv*, jclass, jlong h) { pole_discord_poll(ptr(h)); }
extern "C" JNIEXPORT jboolean JNICALL JNI(nativeLogin)(JNIEnv*, jclass, jlong h) { return pole_discord_login(ptr(h)); }
extern "C" JNIEXPORT jint JNICALL JNI(nativeState)(JNIEnv*, jclass, jlong h) { return pole_discord_state(ptr(h)); }
extern "C" JNIEXPORT jint JNICALL JNI(nativePresenceState)(JNIEnv*, jclass, jlong h) { return pole_discord_presence_state(ptr(h)); }
extern "C" JNIEXPORT void JNICALL JNI(nativeSetSharing)(JNIEnv*, jclass, jlong h, jboolean value) { pole_discord_set_sharing(ptr(h), value); }
extern "C" JNIEXPORT void JNICALL JNI(nativeClear)(JNIEnv*, jclass, jlong h) { pole_discord_clear(ptr(h)); }
extern "C" JNIEXPORT jboolean JNICALL JNI(nativeUpdate)(JNIEnv* e, jclass, jlong h, jbyteArray title, jbyteArray artist, jlong start, jlong end) {
    if (start < 0 || end < 0) return false;
    const auto t = utf8(e, title), a = utf8(e, artist);
    return pole_discord_update(ptr(h), t.c_str(), a.c_str(), static_cast<uint64_t>(start), static_cast<uint64_t>(end));
}
extern "C" JNIEXPORT void JNICALL JNI(nativeLogout)(JNIEnv*, jclass, jlong h) { pole_discord_logout(ptr(h)); }
extern "C" JNIEXPORT void JNICALL JNI(nativeDestroy)(JNIEnv*, jclass, jlong h) { pole_discord_destroy(ptr(h)); }
