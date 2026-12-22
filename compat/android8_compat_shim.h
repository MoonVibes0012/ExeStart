/* android8_compat_shim.h — fallback API bionic untuk Android 8/8.1 (API 26/27).
 *
 * Menyediakan prototipe & fallback untuk fungsi yang belum tersedia di libc
 * bionic API 26/27 saat build Wine/Hangover:
 *   - memfd_create()  (bionic API 30+) -> syscall(__NR_memfd_create) + temp file
 *   - getrandom()     (bionic API 28+) -> syscall(__NR_getrandom) + /dev/urandom
 *   - close_range()   (Linux 5.9+)     -> syscall(__NR_close_range) + loop close()
 *
 * Pakai bersamaan dengan compat/posix_spawn_shim.h:
 *   CFLAGS  += -include compat/posix_spawn_shim.h -include compat/android8_compat_shim.h
 *   LDFLAGS += compat/posix_spawn_shim.o compat/android8_compat_shim.o
 *
 * Lisensi: LGPL-2.1 (konsisten dengan Wine / ExeStart).
 */
#ifndef EXESTART_ANDROID8_COMPAT_SHIM_H
#define EXESTART_ANDROID8_COMPAT_SHIM_H

#if defined(EXESTART_FORCE_ANDROID8_SHIM)
#  define EXESTART_A8_SHIM_ACTIVE 1
#elif defined(__ANDROID__) && defined(__ANDROID_API__) && (__ANDROID_API__ < 28)
#  define EXESTART_A8_SHIM_ACTIVE 1
#endif

#if defined(EXESTART_A8_SHIM_ACTIVE)

#include <sys/types.h>
#include <stddef.h>

#ifndef MFD_CLOEXEC
#define MFD_CLOEXEC       0x0001U
#endif
#ifndef MFD_ALLOW_SEALING
#define MFD_ALLOW_SEALING 0x0002U
#endif

#ifndef GRND_NONBLOCK
#define GRND_NONBLOCK     0x0001U
#endif
#ifndef GRND_RANDOM
#define GRND_RANDOM       0x0002U
#endif

#ifndef CLOSE_RANGE_UNSHARE
#define CLOSE_RANGE_UNSHARE (1U << 1)
#endif
#ifndef CLOSE_RANGE_CLOEXEC
#define CLOSE_RANGE_CLOEXEC (1U << 2)
#endif

#include <sys/uio.h>
#include <sys/time.h>

#ifdef __cplusplus
extern "C" {
#endif
int exestart_memfd_create(const char *name, unsigned int flags);
ssize_t exestart_getrandom(void *buf, size_t buflen, unsigned int flags);
int exestart_close_range(unsigned int first, unsigned int last, int flags);

/* wineserver/ptrace Linux helpers yang belum ada di bionic API26.
 * Implementasi fallback di android8_compat_shim.c; nama publik dipakai
 * langsung oleh Wine (tanpa macro rename). */
int exestart_pipe2(int fds[2], int flags);
int exestart_sched_getcpu(void);
ssize_t exestart_process_vm_readv(pid_t pid, const struct iovec *local_iov,
                                  unsigned long liovcnt, const struct iovec *remote_iov,
                                  unsigned long riovcnt, unsigned long flags);
ssize_t exestart_process_vm_writev(pid_t pid, const struct iovec *local_iov,
                                   unsigned long liovcnt, const struct iovec *remote_iov,
                                   unsigned long riovcnt, unsigned long flags);
int exestart_futimes(const char *path, const struct timeval tv[2]);

#ifndef pipe2
#define pipe2 exestart_pipe2
#endif
#ifndef sched_getcpu
#define sched_getcpu exestart_sched_getcpu
#endif
#ifndef process_vm_readv
#define process_vm_readv exestart_process_vm_readv
#endif
#ifndef process_vm_writev
#define process_vm_writev exestart_process_vm_writev
#endif
#ifndef futimes
#define futimes exestart_futimes
#endif
#ifdef __cplusplus
}
#endif

#if !defined(EXESTART_A8_SHIM_IMPL)
#define memfd_create exestart_memfd_create
#define getrandom    exestart_getrandom
#define close_range  exestart_close_range
#endif

#endif /* EXESTART_A8_SHIM_ACTIVE */

#endif /* EXESTART_ANDROID8_COMPAT_SHIM_H */
