/* Implementasi shim posix_spawn/posix_spawnp — bionic < API 28.
 * See posix_spawn_shim.h untuk aktivasi & konteks.
 * Semantik: fork + setup child + execv/execvp. Exec gagal -> _exit(127).
 * Batasan (dokumentasi):
 *  - POSIX_SPAWN_USEVFORK diabaikan (fork biasa).
 *  - SETSCHEDPOLICY/PARAM: best-effort, kegagalan tidak menggagalkan spawn.
 *  - kapasitas file actions: 16 slot; lebih -> ENOMEM.
 *  - errno exec gagal tidak dikirim balik ke parent (konvensi _exit(127)).
 */
#include "posix_spawn_shim.h"

#if defined(EXESTART_SHIM_ACTIVE)

#include <errno.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

extern char **environ;

/* spawnp: cari PATH manual lalu execve(envp) — execvp tidak menerima envp. */
static int execvp_env(const char *file, char *const argv[], char *const envp[]) {
    if (strchr(file, '/')) {
        execve(file, argv, envp ? envp : environ);
        return -1;
    }
    const char *path = getenv("PATH");
    if (!path || !*path) path = "/usr/local/bin:/usr/bin:/bin";
    size_t flen = strlen(file);
    char buf[PATH_MAX];
    const char *p = path;
    while (1) {
        const char *colon = strchr(p, ':');
        size_t dlen = colon ? (size_t)(colon - p) : strlen(p);
        const char *dir = (dlen == 0) ? "." : p;
        size_t eff_len = (dlen == 0) ? 1 : dlen; /* POSIX: empty PATH entry = cwd */
        if (eff_len + 1 + flen + 1 > sizeof(buf)) { if (!colon) break; p = colon + 1; continue; }
        memcpy(buf, dir, eff_len);
        if (buf[eff_len - 1] != '/') buf[eff_len++] = '/';
        memcpy(buf + eff_len, file, flen); buf[eff_len + flen] = '\0';
        execve(buf, argv, envp ? envp : environ);
        if (errno != ENOEXEC && errno != ENOENT) return -1;
        if (!colon) break;
        p = colon + 1;
    }
    return -1;
}

#define KIND_DUP2 0
#define KIND_OPEN 1
#define KIND_CLOSE 2

static int fa_reserve(posix_spawn_file_actions_t *a) {
    if (!a || a->__count >= EXESTART_SPAWN_MAX_ACTIONS) return ENOMEM;
    return 0;
}

int posix_spawn_file_actions_init(posix_spawn_file_actions_t *a) {
    if (!a) return EINVAL;
    memset(a, 0, sizeof(*a));
    return 0;
}

int posix_spawn_file_actions_destroy(posix_spawn_file_actions_t *a) {
    (void)a; /* slot inline, tidak ada heap */
    return 0;
}

int posix_spawn_file_actions_adddup2(posix_spawn_file_actions_t *a, int fd, int newfd) {
    int rc = fa_reserve(a); if (rc) return rc;
    a->__acts[a->__count].__kind = KIND_DUP2;
    a->__acts[a->__count].__fd1 = fd;
    a->__acts[a->__count].__fd2 = newfd;
    a->__count++;
    return 0;
}

int posix_spawn_file_actions_addopen(posix_spawn_file_actions_t *a, int fd,
                                     const char *path, int flags, unsigned int mode) {
    int rc = fa_reserve(a); if (rc) return rc;
    if (!path || strlen(path) >= EXESTART_SPAWN_PATH_MAX) return ENAMETOOLONG;
    a->__acts[a->__count].__kind = KIND_OPEN;
    a->__acts[a->__count].__fd1 = fd;
    a->__acts[a->__count].__flags = flags;
    a->__acts[a->__count].__mode = mode;
    memcpy(a->__acts[a->__count].__path, path, strlen(path) + 1);
    a->__count++;
    return 0;
}

int posix_spawn_file_actions_addclose(posix_spawn_file_actions_t *a, int fd) {
    int rc = fa_reserve(a); if (rc) return rc;
    a->__acts[a->__count].__kind = KIND_CLOSE;
    a->__acts[a->__count].__fd1 = fd;
    a->__count++;
    return 0;
}

int posix_spawnattr_init(posix_spawnattr_t *at) {
    if (!at) return EINVAL;
    memset(at, 0, sizeof(*at));
    return 0;
}

int posix_spawnattr_destroy(posix_spawnattr_t *at) { (void)at; return 0; }
int posix_spawnattr_setflags(posix_spawnattr_t *at, short flags) { if (!at) return EINVAL; at->flags = flags; return 0; }
int posix_spawnattr_getflags(const posix_spawnattr_t *at, short *flags) { if (!at || !flags) return EINVAL; *flags = at->flags; return 0; }
int posix_spawnattr_setpgroup(posix_spawnattr_t *at, pid_t pg) { if (!at) return EINVAL; at->__pgroup = pg; return 0; }
int posix_spawnattr_getpgroup(const posix_spawnattr_t *at, pid_t *pg) { if (!at || !pg) return EINVAL; *pg = at->__pgroup; return 0; }
int posix_spawnattr_setsigdefault(posix_spawnattr_t *at, const sigset_t *s) { if (!at || !s) return EINVAL; at->__sigdefault = *s; return 0; }
int posix_spawnattr_getsigdefault(const posix_spawnattr_t *at, sigset_t *s) { if (!at || !s) return EINVAL; *s = at->__sigdefault; return 0; }
int posix_spawnattr_setsigmask(posix_spawnattr_t *at, const sigset_t *s) { if (!at || !s) return EINVAL; at->__sigmask = *s; return 0; }
int posix_spawnattr_getsigmask(const posix_spawnattr_t *at, sigset_t *s) { if (!at || !s) return EINVAL; *s = at->__sigmask; return 0; }
int posix_spawnattr_setschedpolicy(posix_spawnattr_t *at, int policy) { if (!at) return EINVAL; at->__schedpolicy = policy; return 0; }
int posix_spawnattr_getschedpolicy(const posix_spawnattr_t *at, int *policy) { if (!at || !policy) return EINVAL; *policy = at->__schedpolicy; return 0; }
int posix_spawnattr_setschedparam(posix_spawnattr_t *at, const struct sched_param *p) { if (!at || !p) return EINVAL; at->__schedparam = *p; return 0; }
int posix_spawnattr_getschedparam(const posix_spawnattr_t *at, struct sched_param *p) { if (!at || !p) return EINVAL; *p = at->__schedparam; return 0; }

static void child_setup(const posix_spawn_file_actions_t *fa, const posix_spawnattr_t *at) {
    if (at) {
        if (at->flags & POSIX_SPAWN_SETPGROUP) setpgid(0, at->__pgroup);
        if (at->flags & POSIX_SPAWN_SETSID) setsid();
        if (at->flags & POSIX_SPAWN_RESETIDS) {
            setegid(getgid()); seteuid(getuid()); /* best-effort */
        }
        if (at->flags & POSIX_SPAWN_SETSIGMASK) sigprocmask(SIG_SETMASK, &at->__sigmask, NULL);
        if (at->flags & POSIX_SPAWN_SETSIGDEF) {
            struct sigaction sa;
            memset(&sa, 0, sizeof(sa));
            sa.sa_handler = SIG_DFL;
            for (int sig = 1; sig < NSIG; sig++) {
                if (sigismember(&at->__sigdefault, sig)) sigaction(sig, &sa, NULL);
            }
        }
        if ((at->flags & POSIX_SPAWN_SETSCHEDPOLICY) || (at->flags & POSIX_SPAWN_SETSCHEDPARAM)) {
            /* best-effort; kegagalan tidak menggagalkan spawn */
            int policy = (at->flags & POSIX_SPAWN_SETSCHEDPOLICY) ? at->__schedpolicy : SCHED_OTHER;
            sched_setscheduler(0, policy, &at->__schedparam);
        }
    }
    if (fa) {
        for (int i = 0; i < fa->__count; i++) {
            switch (fa->__acts[i].__kind) {
            case KIND_DUP2: dup2(fa->__acts[i].__fd1, fa->__acts[i].__fd2); break;
            case KIND_OPEN: {
                int fd = open(fa->__acts[i].__path, fa->__acts[i].__flags, fa->__acts[i].__mode);
                if (fd >= 0 && fd != fa->__acts[i].__fd1) {
                    dup2(fd, fa->__acts[i].__fd1); close(fd);
                }
                break;
            }
            case KIND_CLOSE: close(fa->__acts[i].__fd1); break;
            }
        }
    }
}

static int spawn_common(pid_t *pid, const char *path, int use_path_search,
                        const posix_spawn_file_actions_t *fa,
                        const posix_spawnattr_t *at,
                        char *const argv[], char *const envp[]) {
    if (!pid || !path || !argv) return EINVAL;
    pid_t p = fork();
    if (p < 0) return errno;
    if (p == 0) {
        child_setup(fa, at);
        if (use_path_search) execvp_env(path, argv, envp);
        else execve(path, argv, envp ? envp : environ);
        _exit(127);
    }
    *pid = p;
    return 0;
}

int posix_spawn(pid_t *pid, const char *path,
                const posix_spawn_file_actions_t *fa,
                const posix_spawnattr_t *at,
                char *const argv[], char *const envp[]) {
    return spawn_common(pid, path, 0, fa, at, argv, envp);
}

int posix_spawnp(pid_t *pid, const char *file,
                 const posix_spawn_file_actions_t *fa,
                 const posix_spawnattr_t *at,
                 char *const argv[], char *const envp[]) {
    return spawn_common(pid, file, 1, fa, at, argv, envp);
}

#endif /* EXESTART_SHIM_ACTIVE */
