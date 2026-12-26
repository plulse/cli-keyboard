// Runs the kanji engine on a Linux computer, for EngineTest. It takes one command in hex on each line, and answers the same way.
// Built by tools/engine.sh against Android's own C library. The headers are the computer's, so it only uses what is the same in both.
#include <dlfcn.h>
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

// The engine only talks through Java. This is as much of Java as it needs: an array or a text is its size and its bytes.
typedef struct { jsize size; char *data; } Thing;
static Thing *thing(jsize n, const char *from) { Thing *t = malloc(sizeof *t); t->size = n; t->data = calloc(n + 1, 1); if (from) memcpy(t->data, from, n); return t; }
static void drop(Thing *t) { free(t->data); free(t); }
static jsize size(JNIEnv *e, jarray a) { return ((Thing *) a)->size; }
static jbyte *bytes(JNIEnv *e, jbyteArray a, jboolean *copy) { return (jbyte *) ((Thing *) a)->data; }
static void bytesDone(JNIEnv *e, jbyteArray a, jbyte *b, jint how) {}
static jbyteArray newBytes(JNIEnv *e, jsize n) { return (jbyteArray) thing(n, 0); }
static const char *text(JNIEnv *e, jstring s, jboolean *copy) { return ((Thing *) s)->data; }
static void textDone(JNIEnv *e, jstring s, const char *c) {}
static jstring newText(JNIEnv *e, const char *c) { return (jstring) thing(strlen(c), c); }
static JNINativeMethod methods[3];
static jint take(JNIEnv *e, jclass c, const JNINativeMethod *m, jint n) { memcpy(methods, m, sizeof methods); return n == 3 ? 0 : -1; }

static void say(const char *s, size_t n) { while (n > 0) { ssize_t w = write(1, s, n); if (w <= 0) _exit(0); s += w; n -= w; } }
static void fail(const char *s) { write(2, s, strlen(s)); write(2, "\n", 1); _exit(1); }
static int digit(char c) { return c <= '9' ? c - '0' : c - 'a' + 10; }

/** The engine, its data, and a folder for what it learns. */
int main(int n, char **arg) {
    if (n != 4) fail("loader libmozc.so mozc.data folder");
    static struct JNINativeInterface_ java;
    java.GetArrayLength = size; java.GetByteArrayElements = bytes; java.ReleaseByteArrayElements = bytesDone; java.NewByteArray = newBytes;
    java.GetStringUTFChars = text; java.ReleaseStringUTFChars = textDone; java.NewStringUTF = newText; java.RegisterNatives = take;
    JNIEnv env = &java;
    void *lib = dlopen(arg[1], RTLD_NOW); if (!lib) fail(dlerror());
    jboolean (*start)(JNIEnv *, jclass) = dlsym(lib, "Java_com_google_android_apps_inputmethod_libs_mozc_session_MozcJni_initialize");
    if (!start || !start(&env, 0)) fail("the engine did not start");
    // In the order in which the engine registers them.
    jbyteArray (*eval)(JNIEnv *, jclass, jbyteArray) = methods[0].fnPtr;
    jboolean (*load)(JNIEnv *, jclass, jstring, jstring) = methods[1].fnPtr;
    if (!load(&env, 0, newText(&env, arg[3]), newText(&env, arg[2]))) fail("the data did not load");
    say("ready\n", 6);

    size_t room = 1 << 16, have = 0; char *line = malloc(room);
    for (;;) {
        ssize_t got = read(0, line + have, room - have); if (got <= 0) return 0;
        have += got;
        if (line[have - 1] != '\n') { if (have == room) line = realloc(line, room *= 2); continue; }
        Thing *in = thing((have - 1) / 2, 0);
        for (jsize i = 0; i < in->size; i++) in->data[i] = digit(line[2 * i]) << 4 | digit(line[2 * i + 1]);
        Thing *out = (Thing *) eval(&env, 0, (jbyteArray) in);
        char *hex = malloc(2 * (size_t) out->size + 1);
        for (jsize i = 0; i < out->size; i++) { hex[2 * i] = "0123456789abcdef"[out->data[i] >> 4 & 15]; hex[2 * i + 1] = "0123456789abcdef"[out->data[i] & 15]; }
        hex[2 * (size_t) out->size] = '\n'; say(hex, 2 * (size_t) out->size + 1);
        free(hex); drop(in); drop(out); have = 0;
    }
}

// What the NDK would put around main.
typedef struct { void (**before)(void), (**init)(void), (**fini)(void); } Lists;
__attribute__((noreturn)) void __libc_init(void *stack, void (*done)(void), int (*run)(int, char **), const Lists *lists);
static void (*none[])(void) = {(void (*)(void)) -1, 0};
__attribute__((used, noreturn)) static void begin(void *stack) { Lists l = {none, none, none}; __libc_init(stack, 0, main, &l); }
__asm__(".globl _start\n_start:\n xor %ebp, %ebp\n mov %rsp, %rdi\n and $-16, %rsp\n call begin\n hlt\n");
