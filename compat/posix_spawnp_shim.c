/* Implementasi shim posix_spawn/posix_spawnp — bionic < API 28.
 * See posix_spawn_shim.h untuk aktivasi & konteks.
 * Semantik: fork + setup child + execv/execvp. Exec gagal -> _exit(127).
 *
 * Semua backend memakai heap: objek sistem (bionic API26 = pointer opaque;
 * glibc force-test = struct value) hanya menyimpan/menunjuk pointer internal,
 * sehingga ukuran typedef tidak pernah ditulis penuh oleh shim.
 *
 * Batasan (dokumentasi):
 *  - POSIX_SPAWN_USEVFORK diabaikan (fork biasa).
 *  - SETSCHEDPOLICY/PARAM: best-effort, kegagalan tidak menggagalkan spawn.
 *  - kapasitas file actions: 16 slot; lebih -> ENOMEM.
 *  - errno exec gagal tidak dikirim balik ke parent (konvensi _exit(127)).
 */
#include "posix_spawn_shim.h"

#if defined(EXESTART_SHIM_ACTIVE)

#include <errno.h>
#include <limits.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

extern char **environ;

#define KIND_DUP2 0
#define KIND_OPEN 1
#define KIND_CLOSE 2
#define EXESTART_SPAWN_MAX_ACTIONS 16
#define EXESTART_SPAWN_PATH_MAX 256

typedef struct {
    short kind;
    int fd1;
    int fd2;
    int flags;
    unsigned int mode;
    char path[EXESTART_SPAWN_PATH_MAX];
} ex_fa_action_t;

typedef struct {
    int count;
    ex_fa_action_t acts[EXESTART_SPAWN_MAX_ACTIONS];
} ex_fa_t;

typedef struct {
    short flags;
    pid_t pgroup;
    sigset_t sigdefault;
    sigset_t sigmask;
    int policy;
    struct sched_param param;
} ex_at_t;

/* Akses heap internal dari slot sistem.
 * HEAP_ABI (bionic <28): typedef = pointer opaque; nilai *a adalah pointer.
 * default (host force test, glibc struct value): simpan heap pointer di field
 * pertama struct (glibc mendeklarasikan anggota pointer lebih dulu). */
static void **fa_slot(posix_spawn_file_actions_t *a) { return (void **)a; }
static void **at_slot(posix_spawnattr_t *at) { return (void **)at; }

static ex_fa_t *fa_get(posix_spawn_file_actions_t *a) { return a ? (ex_fa_t *)*fa_slot(a) : NULL; }
static ex_at_t *at_get(posix_spawnattr_t *at) { return at ? (ex_at_t *)*at_slot(at) : NULL; }
static const ex_fa_t *fa_cget(const posix_spawn_file_actions_t *a) { return a ? (const ex_fa_t *)*fa_slot((posix_spawn_file_actions_t *)a) : NULL; }
static const ex_at_t *at_cget(const posix_spawnattr_t *at) { return at ? (const ex_at_t *)*at_slot((posix_spawnattr_t *)at) : NULL; }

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

int posix_spawn_file_actions_init(posix_spawn_file_actions_t *a) {
    if (!a) return EINVAL;
    ex_fa_t *p = (ex_fa_t *)calloc(1, sizeof(ex_fa_t));
    if (!p) return ENOMEM;
    *fa_slot(a) = p;
    return 0;
}

int posix_spawn_file_actions_destroy(posix_spawn_file_actions_t *a) {
    if (!a) return EINVAL;
    free(*fa_slot(a));
    *fa_slot(a) = NULL;
    return 0;
}

int posix_spawn_file_actions_adddup2(posix_spawn_file_actions_t *a, int fd, int newfd) {
    ex_fa_t *p = fa_get(a);
    if (!p) return EINVAL;
    if (p->count >= EXESTART_SPAWN_MAX_ACTIONS) return ENOMEM;
    p->acts[p->count].kind = KIND_DUP2;
    p->acts[p->count].fd1 = fd;
    p->acts[p->count].fd2 = newfd;
    p->count++;
    return 0;
}

int posix_spawn_file_actions_addopen(posix_spawn_file_actions_t *a, int fd,
                                      const char *path, int flags, unsigned int mode) {
    ex_fa_t *p = fa_get(a);
    if (!p) return EINVAL;
    if (!path || strlen(path) >= EXESTART_SPAWN_PATH_MAX) return ENAMETOOLONG;
    if (p->count >= EXESTART_SPAWN_MAX_ACTIONS) return ENOMEM;
    p->acts[p->count].kind = KIND_OPEN;
    p->acts[p->count].fd1 = fd;
    p->acts[p->count].flags = flags;
    p->acts[p->count].mode = mode;
    memcpy(p->acts[p->count].path, path, strlen(path) + 1);
    p->count++;
    return 0;
}

int posix_spawn_file_actions_addclose(posix_spawn_file_actions_t *a, int fd) {
    ex_fa_t *p = fa_get(a);
    if (!p) return EINVAL;
    if (p->count >= EXESTART_SPAWN_MAX_ACTIONS) return ENOMEM;
    p->acts[p->count].kind = KIND_CLOSE;
    p->acts[p->count].fd1 = fd;
    p->count++;
    return 0;
}

int posix_spawnattr_init(posix_spawnattr_t *at) {
    if (!at) return EINVAL;
    ex_at_t *p = (ex_at_t *)calloc(1, sizeof(ex_at_t));
    if (!p) return ENOMEM;
    *at_slot(at) = p;
    return 0;
}

int posix_spawnattr_destroy(posix_spawnattr_t *at) {
    if (!at) return EINVAL;
    free(*at_slot(at));
    *at_slot(at) = NULL;
    return 0;
}

int posix_spawnattr_setflags(posix_spawnattr_t *at, short flags) { ex_at_t *p = at_get(at); if (!p) return EINVAL; p->flags = flags; return 0; }
int posix_spawnattr_getflags(const posix_spawnattr_t *at, short *flags) { const ex_at_t *p = at_cget(at); if (!p || !flags) return EINVAL; *flags = p->flags; return 0; }
int posix_spawnattr_setpgroup(posix_spawnattr_t *at, pid_t pg) { ex_at_t *p = at_get(at); if (!p) return EINVAL; p->pgroup = pg; return 0; }
int posix_spawnattr_getpgroup(const posix_spawnattr_t *at, pid_t *pg) { const ex_at_t *p = at_cget(at); if (!p || !pg) return EINVAL; *pg = p->pgroup; return 0; }
int posix_spawnattr_setsigdefault(posix_spawnattr_t *at, const sigset_t *s) { ex_at_t *p = at_get(at); if (!p || !s) return EINVAL; p->sigdefault = *s; return 0; }
int posix_spawnattr_getsigdefault(const posix_spawnattr_t *at, sigset_t *s) { const ex_at_t *p = at_cget(at); if (!p || !s) return EINVAL; *s = p->sigdefault; return 0; }
int posix_spawnattr_setsigmask(posix_spawnattr_t *at, const sigset_t *s) { ex_at_t *p = at_get(at); if (!p || !s) return EINVAL; p->sigmask = *s; return 0; }
int posix_spawnattr_getsigmask(const posix_spawnattr_t *at, sigset_t *s) { const ex_at_t *p = at_cget(at); if (!p || !s) return EINVAL; *s = p->sigmask; return 0; }
int posix_spawnattr_setschedpolicy(posix_spawnattr_t *at, int policy) { ex_at_t *p = at_get(at); if (!p) return EINVAL; p->policy = policy; return 0; }
int posix_spawnattr_getschedpolicy(const posix_spawnattr_t *at, int *policy) { const ex_at_t *p = at_cget(at); if (!p || !policy) return EINVAL; *policy = p->policy; return 0; }
int posix_spawnattr_setschedparam(posix_spawnattr_t *at, const struct sched_param *p) { ex_at_t *a = at_get(at); if (!a || !p) return EINVAL; a->param = *p; return 0; }
int posix_spawnattr_getschedparam(const posix_spawnattr_t *at, struct sched_param *p) { const ex_at_t *a = at_cget(at); if (!a || !p) return EINVAL; *p = a->param; return 0; }

static void child_setup(const posix_spawn_file_actions_t *fa, const posix_spawnattr_t *at) {
    const ex_at_t *a = at_cget(at);
    if (a) {
        if (a->flags & POSIX_SPAWN_SETPGROUP) setpgid(0, a->pgroup);
        if (a->flags & POSIX_SPAWN_SETSID) setsid();
        if (a->flags & POSIX_SPAWN_RESETIDS) {
            setegid(getgid()); seteuid(getuid()); /* best-effort */
        }
        if (a->flags & POSIX_SPAWN_SETSIGMASK) sigprocmask(SIG_SETMASK, &a->sigmask, NULL);
        if (a->flags & POSIX_SPAWN_SETSIGDEF) {
            struct sigaction sa;
            memset(&sa, 0, sizeof(sa));
            sa.sa_handler = SIG_DFL;
            for (int sig = 1; sig < NSIG; sig++) {
                if (sigismember(&a->sigdefault, sig)) sigaction(sig, &sa, NULL);
            }
        }
        if ((a->flags & POSIX_SPAWN_SETSCHEDPOLICY) || (a->flags & POSIX_SPAWN_SETSCHEDPARAM)) {
            /* best-effort; kegagalan tidak menggagalkan spawn */
            int policy = (a->flags & POSIX_SPAWN_SETSCHEDPOLICY) ? a->policy : SCHED_OTHER;
            sched_setscheduler(0, policy, &a->param);
        }
    }
    const ex_fa_t *f = fa_cget(fa);
    if (f) {
        for (int i = 0; i < f->count; i++) {
            switch (f->acts[i].kind) {
            case KIND_DUP2: dup2(f->acts[i].fd1, f->acts[i].fd2); break;
            case KIND_OPEN: {
                int fd = open(f->acts[i].path, f->acts[i].flags, f->acts[i].mode);
                if (fd >= 0 && fd != f->acts[i].fd1) {
                    dup2(fd, f->acts[i].fd1);
                    close(fd);
                }
                break;
            }
            case KIND_CLOSE: close(f->acts[i].fd1); break;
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
