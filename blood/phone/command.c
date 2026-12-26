// The interface's way to the Kotlin shell: static method Bridge.command(byte[]).
// The shell posts it to its main thread, so nothing re-enters while handling an event.
#include <jni.h>
#include <stdbool.h>
#include <stdint.h>

static JavaVM *machine;
static jclass bridge;
static jmethodID command;

// From JNI_OnLoad, where FindClass knows the app's own classes. Without the method, commands go nowhere.
void remote_command_register(uint64_t vm_bits) {
    JavaVM *vm = (JavaVM *)(uintptr_t)vm_bits;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return;
    jclass type = (*env)->FindClass(env, "dev/mattstyles333/omarchyremote/Bridge");
    if (type) {
        jmethodID method = (*env)->GetStaticMethodID(env, type, "command", "([B)V");
        if (method) {
            bridge = (*env)->NewGlobalRef(env, type);
            command = method;
            machine = vm;
        }
    }
    if ((*env)->ExceptionCheck(env)) (*env)->ExceptionClear(env);
    if (type) (*env)->DeleteLocalRef(env, type);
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
