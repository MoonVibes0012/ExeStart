#include <jni.h>
#include <string.h>
#include <stdlib.h>
#include <unistd.h>
#include <sys/wait.h>
#include <fcntl.h>
#include <signal.h>

/* PE header validation: MZ -> e_lfanew -> PE\0\0 -> Machine */
JNIEXPORT jobject JNICALL
Java_com_onisonge_exestart_PeValidator_validate(JNIEnv *env, jclass clazz, jbyteArray data) {
    if (!data) return NULL;
    jsize len = (*env)->GetArrayLength(env, data);
    if (len < 64) return NULL;
    jbyte *buf = (*env)->GetByteArrayElements(env, data, NULL);
    if (!buf) return NULL;

    int valid = 0, machine = 0, subsystem = 0;
    if (buf[0] == 'M' && buf[1] == 'Z') {
        unsigned int e_lfanew = 0;
        memcpy(&e_lfanew, buf + 0x3C, 4);
        if (e_lfanew > 0 && e_lfanew + 6 < (unsigned)len &&
            buf[e_lfanew] == 'P' && buf[e_lfanew + 1] == 'E' &&
            buf[e_lfanew + 2] == 0 && buf[e_lfanew + 3] == 0) {
            unsigned short m = 0, opt_off = e_lfanew + 4 + 20;
            memcpy(&m, buf + e_lfanew + 4, 2);
            machine = m;
            valid = 1;
            if (opt_off + 70 < (unsigned)len) {
                unsigned short ss = 0;
                memcpy(&ss, buf + opt_off + 68, 2);
                subsystem = ss;
            }
        }
    }
    (*env)->ReleaseByteArrayElements(env, data, buf, JNI_ABORT);

    jclass rc = (*env)->FindClass(env, "com/onisonge/exestart/PeValidator$Result");
    if (!rc) return NULL;
    jmethodID ctor = (*env)->GetMethodID(env, rc, "<init>", "(ZIII)V");
    if (!ctor) return NULL;
    return (*env)->NewObject(env, rc, ctor, valid, machine, subsystem, len);
}

/* fork + execve wine64; stdout/stderr redirected to fds; parent waits, returns exit code.
 * Called on a background thread only. */
JNIEXPORT jint JNICALL
Java_com_onisonge_exestart_ExeStartJni_execWine(JNIEnv *env, jclass clazz,
        jstring jwinePath, jstring jexePath, jobjectArray jargs,
        jstring jprefix, jstring jworkDir,
        jint stdoutFd, jint stderrFd) {
    const char *wine = (*env)->GetStringUTFChars(env, jwinePath, NULL);
    const char *exe = (*env)->GetStringUTFChars(env, jexePath, NULL);
    const char *prefix = (*env)->GetStringUTFChars(env, jprefix, NULL);
    const char *workdir = jworkDir ? (*env)->GetStringUTFChars(env, jworkDir, NULL) : NULL;
    jsize argc = (*env)->GetArrayLength(env, jargs);

    pid_t pid = fork();
    if (pid == 0) {
        setenv("WINEPREFIX", prefix, 1);
        setenv("WINEDEBUG", "-all", 1);
        if (workdir) chdir(workdir);
        dup2(stdoutFd, STDOUT_FILENO);
        dup2(stderrFd, STDERR_FILENO);
        char **argv = calloc(argc + 3, sizeof(char *));
        argv[0] = (char *)wine;
        argv[1] = (char *)exe;
        for (int i = 0; i < argc; i++) {
            jstring s = (jstring)(*env)->GetObjectArrayElement(env, jargs, i);
            const char *a = (*env)->GetStringUTFChars(env, s, NULL);
            argv[i + 2] = strdup(a);
            (*env)->ReleaseStringUTFChars(env, s, a);
        }
        execv(wine, argv);
        _exit(127); /* exec failed */
    }
    (*env)->ReleaseStringUTFChars(env, jwinePath, wine);
    (*env)->ReleaseStringUTFChars(env, jexePath, exe);
    (*env)->ReleaseStringUTFChars(env, jprefix, prefix);
    if (workdir) (*env)->ReleaseStringUTFChars(env, jworkDir, workdir);
    if (pid < 0) return -1;

    int status = 0;
    waitpid(pid, &status, 0);
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return -2;
}

JNIEXPORT jint JNICALL
Java_com_onisonge_exestart_ExeStartJni_stopPid(JNIEnv *env, jclass clazz, jint pid) {
    return kill(pid, SIGTERM) == 0 ? 0 : -1;
}
