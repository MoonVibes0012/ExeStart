/* android8_compat_shim.c — implementasi fallback API 26/27 untuk Wine/Hangover. */
#define EXESTART_A8_SHIM_IMPL 1
#include "android8_compat_shim.h"

#if defined(EXESTART_A8_SHIM_ACTIVE)

#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <unistd.h>

#ifndef __NR_memfd_create
#  if defined(__aarch64__)
#    define __NR_memfd_create 279
#  elif defined(__x86_64__)
#    define __NR_memfd_create 319
#  endif
#endif

#ifndef __NR_getrandom
#  if defined(__aarch64__)
#    define __NR_getrandom 278
#  elif defined(__x86_64__)
#    define __NR_getrandom 318
#  endif
#endif

#ifndef __NR_close_range
#  define __NR_close_range 436
#endif

int exestart_memfd_create(const char *name, unsigned int flags) {
#ifdef __NR_memfd_create
    long fd = syscall(__NR_memfd_create, name ? name : "exestart", flags);
    if (fd >= 0) return (int)fd;
    if (errno != ENOSYS) return -1;
#endif
    /* Fallback jika kernel sangat lama (<3.17): unlinked temp file */
    const char *tmp = getenv("TMPDIR");
    if (!tmp || !*tmp) tmp = "/data/local/tmp";
    char tmpl[256];
    int n = snprintf(tmpl, sizeof(tmpl), "%s/exestart-memfd-XXXXXX", tmp);
    if (n <= 0 || (size_t)n >= sizeof(tmpl)) {
        errno = ENAMETOOLONG;
        return -1;
    }
    int fallback_fd = mkstemp(tmpl);
    if (fallback_fd < 0) {
        /* Fallback kedua ke /tmp untuk host test Linux */
        snprintf(tmpl, sizeof(tmpl), "/tmp/exestart-memfd-XXXXXX");
        fallback_fd = mkstemp(tmpl);
        if (fallback_fd < 0) return -1;
    }
    unlink(tmpl);
    if (flags & MFD_CLOEXEC) {
        int fl = fcntl(fallback_fd, F_GETFD);
        if (fl >= 0) fcntl(fallback_fd, F_SETFD, fl | FD_CLOEXEC);
    }
    return fallback_fd;
}

ssize_t exestart_getrandom(void *buf, size_t buflen, unsigned int flags) {
    if (!buf && buflen > 0) {
        errno = EFAULT;
        return -1;
    }
#ifdef __NR_getrandom
    ssize_t r = (ssize_t)syscall(__NR_getrandom, buf, buflen, flags);
    if (r >= 0) return r;
    if (errno != ENOSYS) return -1;
#endif
    int fd = open("/dev/urandom", O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    size_t done = 0;
    unsigned char *out = (unsigned char *)buf;
    while (done < buflen) {
        ssize_t n = read(fd, out + done, buflen - done);
        if (n < 0) {
            if (errno == EINTR) continue;
            int saved = errno;
            close(fd);
            errno = saved;
            return done > 0 ? (ssize_t)done : -1;
        }
        if (n == 0) break;
        done += (size_t)n;
    }
    close(fd);
    return (ssize_t)done;
}

int exestart_close_range(unsigned int first, unsigned int last, int flags) {
    if (first > last) {
        errno = EINVAL;
        return -1;
    }
#ifdef __NR_close_range
    int rc = (int)syscall(__NR_close_range, first, last, (unsigned int)flags);
    if (rc == 0 || errno != ENOSYS) return rc;
#endif
    long max_fd = sysconf(_SC_OPEN_MAX);
    unsigned int cap = (max_fd > 0 && max_fd < 4096) ? (unsigned int)max_fd : 4096U;
    unsigned int end = last < cap ? last : cap;
    for (unsigned int fd = first; fd <= end; fd++) {
        if (flags & CLOSE_RANGE_CLOEXEC) {
            int fl = fcntl((int)fd, F_GETFD);
            if (fl >= 0) fcntl((int)fd, F_SETFD, fl | FD_CLOEXEC);
        } else {
            close((int)fd);
        }
    }
    return 0;
}

#endif /* EXESTART_A8_SHIM_ACTIVE */
