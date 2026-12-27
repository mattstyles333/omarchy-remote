// The interface's way to the Kotlin shell: static method Bridge.command(byte[])
// and native method Bridge.padRect() -> long.
// The shell posts commands to its main thread, so nothing re-enters while handling an event.
#include <android/log.h>
#include <jni.h>
#include <stdbool.h>
#include <stdint.h>

#define REMOTE_LOG_TAG "OmarchyRemote"

extern uint64_t remote_pad_rect(void);

static JavaVM *machine;
static jclass bridge;
static jmethodID command;

static jlong bridge_pad_rect(JNIEnv *env, jclass cls) {
    (void)env;
    (void)cls;
    return (jlong)remote_pad_rect();
}

// From JNI_OnLoad, where FindClass knows the app's own classes.
// Registers Bridge.padRect() via RegisterNatives because cdylib hides non-Blood C symbols.
void remote_command_register(uint64_t vm_bits) {
    JavaVM *vm = (JavaVM *)(uintptr_t)vm_bits;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        __android_log_print(ANDROID_LOG_ERROR, REMOTE_LOG_TAG, "JNI_OnLoad: GetEnv failed");
        return;
    }
    jclass type = (*env)->FindClass(env, "dev/mattstyles333/omarchyremote/Bridge");
    if (!type) {
        __android_log_print(ANDROID_LOG_ERROR, REMOTE_LOG_TAG, "JNI_OnLoad: Bridge class not found");
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
        return;
    }

    jmethodID method = (*env)->GetStaticMethodID(env, type, "command", "([B)V");
    if (method) {
        bridge = (*env)->NewGlobalRef(env, type);
        command = method;
        machine = vm;
    } else {
        __android_log_print(ANDROID_LOG_ERROR, REMOTE_LOG_TAG, "JNI_OnLoad: Bridge.command not found");
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    }

    const JNINativeMethod natives[] = {
        {"padRect", "()J", (void *)bridge_pad_rect},
    };
    if ((*env)->RegisterNatives(env, type, natives, 1) != JNI_OK) {
        __android_log_print(ANDROID_LOG_ERROR, REMOTE_LOG_TAG, "JNI_OnLoad: RegisterNatives(padRect) failed");
        if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    }

    (*env)->DeleteLocalRef(env, type);
}

// Returns 1 if the shell took the command. Never retries to avoid double-execution.
uint32_t remote_command(const uint8_t *json, uint64_t len) {
    if (!bridge || !json || len == 0 || len > (1u << 20)) return 0;
    JNIEnv *env = NULL;
    bool attached = false;
    if ((*machine)->GetEnv(machine, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*machine)->AttachCurrentThread(machine, &env, NULL) != JNI_OK) return 0;
        attached = true;
    }
    uint32_t sent = 0;
    jbyteArray bytes = (*env)->NewByteArray(env, (jsize)len);
    if (bytes) {
        (*env)->SetByteArrayRegion(env, bytes, 0, (jsize)len, (const jbyte *)json);
        (*env)->CallStaticVoidMethod(env, bridge, command, bytes);
        sent = (*env)->ExceptionCheck(env) ? 0 : 1;
        (*env)->DeleteLocalRef(env, bytes);
    }
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (attached) (*machine)->DetachCurrentThread(machine);
    return sent;
}
