// Compiles Blood's Android native host and exposes the packed trackpad rectangle to Kotlin
// so the shell can intercept 2-/3-finger multitouch gestures cleanly on the pad surface.
#include "android/host/native_activity.c"

#include <jni.h>
#include <stdatomic.h>
#include <stdint.h>

static _Atomic uint64_t pad_rect_bits;

void remote_set_pad_rect(uint64_t packed) {
    atomic_store_explicit(&pad_rect_bits, packed, memory_order_release);
}

uint64_t remote_pad_rect(void) {
    return atomic_load_explicit(&pad_rect_bits, memory_order_acquire);
}

JNIEXPORT jlong JNICALL Java_dev_mattstyles333_omarchyremote_Bridge_padRect(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    return (jlong)remote_pad_rect();
}
