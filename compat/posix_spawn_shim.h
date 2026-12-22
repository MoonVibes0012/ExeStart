/* posix_spawn/posix_spawnp shim untuk bionic < API 28 (Android 8/8.1).
 *
 * Latar: posix_spawn* masuk libc bionic di API 28. Di API 26/27 fungsi tidak
 * diekspor (header hanya typedef opaque) -> Wine (wineserver, msvcrt _wspawn*)
 * gagal compile/link. Shim ini menyediakan implementasi fork+exec; tipe data
 * tetap memakai typedef sistem dari <spawn.h> agar tidak terjadi
 * "typedef redefinition with different types" terhadap header bionic.
 *
 * Dua backend penyimpanan (lihat posix_spawnp_shim.c):
 *   - EXESTART_SHIM_HEAP_ABI (build Wine bionic): bionic mendeklarasikan
 *     posix_spawn_*_t sebagai POINTER opaque -> objek dialokasikan heap.
 *   - default (host test -DEXESTART_FORCE_SHIM): inline di variabel pemanggil,
 *     mengikuti semantik glibc struct value.
 *
 * Pakai di build Wine:
 *   CFLAGS  += -include compat/posix_spawn_shim.h
 *   LDFLAGS += compat/posix_spawnp_shim.o
 * (compile .o Wine ditambah -DEXESTART_SHIM_HEAP_ABI, lihat tools/build-hangover.sh)
 *
 * Lisensi: LGPL-2.1 (bagian dari ExeStart, konsisten dengan Wine).
 * Doc: docs/WINE_ANDROID8_MIGRATION.md §3.Opsi-A.
 */
#ifndef EXESTART_POSIX_SPAWN_SHIM_H
#define EXESTART_POSIX_SPAWN_SHIM_H

#if defined(EXESTART_FORCE_SHIM)
#  define EXESTART_SHIM_ACTIVE 1
#elif defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ < 28)
#  define EXESTART_SHIM_ACTIVE 1
#endif

#if defined(EXESTART_SHIM_ACTIVE)

#include <sys/types.h>
#include <signal.h>
#include <fcntl.h>
#include <spawn.h> /* typedef sistem (opaque pointer di bionic <28) */

/* Konstanta flag yang mungkin belum ada di header bionic API26. */
#ifndef POSIX_SPAWN_RESETIDS
#define POSIX_SPAWN_RESETIDS      0x01
#endif
#ifndef POSIX_SPAWN_SETPGROUP
#define POSIX_SPAWN_SETPGROUP     0x02
#endif
#ifndef POSIX_SPAWN_SETSIGDEF
#define POSIX_SPAWN_SETSIGDEF     0x04
#endif
#ifndef POSIX_SPAWN_SETSIGMASK
#define POSIX_SPAWN_SETSIGMASK    0x08
#endif
#ifndef POSIX_SPAWN_SETSCHEDPARAM
#define POSIX_SPAWN_SETSCHEDPARAM 0x10
#endif
#ifndef POSIX_SPAWN_SETSCHEDPOLICY
#define POSIX_SPAWN_SETSCHEDPOLICY 0x20
#endif
#ifndef POSIX_SPAWN_USEVFORK
#define POSIX_SPAWN_USEVFORK      0x40  /* diabaikan: selalu fork biasa */
#endif
#ifndef POSIX_SPAWN_SETSID
#define POSIX_SPAWN_SETSID        0x80
#endif

#ifdef __cplusplus
extern "C" {
#endif

int posix_spawn_file_actions_init(posix_spawn_file_actions_t *a);
int posix_spawn_file_actions_destroy(posix_spawn_file_actions_t *a);
int posix_spawn_file_actions_adddup2(posix_spawn_file_actions_t *a, int fd, int newfd);
int posix_spawn_file_actions_addopen(posix_spawn_file_actions_t *a, int fd,
                                     const char *path, int flags, unsigned int mode);
int posix_spawn_file_actions_addclose(posix_spawn_file_actions_t *a, int fd);

int posix_spawnattr_init(posix_spawnattr_t *at);
int posix_spawnattr_destroy(posix_spawnattr_t *at);
int posix_spawnattr_setflags(posix_spawnattr_t *at, short flags);
int posix_spawnattr_getflags(const posix_spawnattr_t *at, short *flags);
int posix_spawnattr_setpgroup(posix_spawnattr_t *at, pid_t pg);
int posix_spawnattr_getpgroup(const posix_spawnattr_t *at, pid_t *pg);
int posix_spawnattr_setsigdefault(posix_spawnattr_t *at, const sigset_t *s);
int posix_spawnattr_getsigdefault(const posix_spawnattr_t *at, sigset_t *s);
int posix_spawnattr_setsigmask(posix_spawnattr_t *at, const sigset_t *s);
int posix_spawnattr_getsigmask(const posix_spawnattr_t *at, sigset_t *s);
int posix_spawnattr_setschedpolicy(posix_spawnattr_t *at, int policy);
int posix_spawnattr_getschedpolicy(const posix_spawnattr_t *at, int *policy);
int posix_spawnattr_setschedparam(posix_spawnattr_t *at, const struct sched_param *p);
int posix_spawnattr_getschedparam(const posix_spawnattr_t *at, struct sched_param *p);

int posix_spawn(pid_t *pid, const char *path,
                const posix_spawn_file_actions_t *fa,
                const posix_spawnattr_t *at,
                char *const argv[], char *const envp[]);
int posix_spawnp(pid_t *pid, const char *file,
                 const posix_spawn_file_actions_t *fa,
                 const posix_spawnattr_t *at,
                 char *const argv[], char *const envp[]);

#ifdef __cplusplus
}
#endif

#else /* bukan mode shim: deklarasi asli bionic/glibc */
#if defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ >= 28)
#include <spawn.h>
#endif
#endif /* EXESTART_SHIM_ACTIVE */

#endif /* EXESTART_POSIX_SPAWN_SHIM_H */
