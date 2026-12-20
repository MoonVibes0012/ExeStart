/* Test host untuk shim posix_spawn (glibc host, -DEXESTART_FORCE_SHIM).
 * Build: cc -Icompat -DEXESTART_FORCE_SHIM compat/posix_spawnp_shim.c compat/test_posix_spawn_shim.c -o /tmp/shimtest
 * Expect exit 0. Menyimulasikan kondisi bionic <28 (tipe + implementasi milik shim).
 */
#include "posix_spawn_shim.h"
#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/wait.h>
#include <unistd.h>

extern char **environ;

static int fails = 0;
#define CHECK(cond, msg) do { if (cond) printf("PASS %s\n", msg); \
    else { printf("FAIL %s\n", msg); fails++; } } while (0)

int main(void) {
    /* 1. posix_spawn + file_actions dup2 -> output "ok-shim" via pipe */
    int fds[2];
    CHECK(pipe(fds) == 0, "pipe");
    posix_spawn_file_actions_t fa;
    CHECK(posix_spawn_file_actions_init(&fa) == 0, "fa_init");
    CHECK(posix_spawn_file_actions_adddup2(&fa, fds[1], STDOUT_FILENO) == 0, "fa_adddup2");
    CHECK(posix_spawn_file_actions_addclose(&fa, fds[0]) == 0, "fa_addclose");
    char *argv1[] = { (char *)"/bin/echo", (char *)"ok-shim", NULL };
    pid_t pid = -1;
    int rc = posix_spawn(&pid, "/bin/echo", &fa, NULL, argv1, environ);
    CHECK(rc == 0 && pid > 0, "posix_spawn /bin/echo");
    close(fds[1]);
    char buf[64] = { 0 };
    int n = (int)read(fds[0], buf, sizeof(buf) - 1);
    close(fds[0]);
    int st = 0; waitpid(pid, &st, 0);
    CHECK(n > 0 && strstr(buf, "ok-shim") != NULL, "child stdout via shim dup2");
    CHECK(WIFEXITED(st) && WEXITSTATUS(st) == 0, "child exit 0");

    /* 2. posix_spawnp dengan PATH search ("echo" tanpa slash) + envp custom */
    int fds2[2];
    CHECK(pipe(fds2) == 0, "pipe2");
    posix_spawn_file_actions_t fa2;
    posix_spawn_file_actions_init(&fa2);
    posix_spawn_file_actions_adddup2(&fa2, fds2[1], STDOUT_FILENO);
    char *argv2[] = { (char *)"echo", (char *)"spawnp-env", NULL };
    char *env2[] = { (char *)"PATH=/usr/bin:/bin", NULL };
    rc = posix_spawnp(&pid, "echo", &fa2, NULL, argv2, env2);
    CHECK(rc == 0 && pid > 0, "posix_spawnp PATH search");
    posix_spawn_file_actions_destroy(&fa2);
    close(fds2[1]);
    char buf2[64] = { 0 };
    n = (int)read(fds2[0], buf2, sizeof(buf2) - 1);
    close(fds2[0]);
    waitpid(pid, &st, 0);
    CHECK(n > 0 && strstr(buf2, "spawnp-env") != NULL, "spawnp output");

    /* 3. attr: SETPGROUP + exit code exec-fail = 127 */
    posix_spawnattr_t at;
    CHECK(posix_spawnattr_init(&at) == 0, "attr_init");
    CHECK(posix_spawnattr_setflags(&at, POSIX_SPAWN_SETPGROUP) == 0, "attr_setflags");
    CHECK(posix_spawnattr_setpgroup(&at, 0) == 0, "attr_setpgroup");
    char *argv3[] = { (char *)"/nonexistent/binary.exe", NULL };
    rc = posix_spawn(&pid, "/nonexistent/binary.exe", NULL, &at, argv3, environ);
    CHECK(rc == 0 && pid > 0, "spawn missing binary still rc=0");
    waitpid(pid, &st, 0);
    CHECK(WIFEXITED(st) && WEXITSTATUS(st) == 127, "exec-fail exit 127");

    /* 4. kapasitas actions habis -> ENOMEM */
    posix_spawn_file_actions_t fa3;
    posix_spawn_file_actions_init(&fa3);
    int overflow = 0;
    for (int i = 0; i < 20; i++) {
        if (posix_spawn_file_actions_addclose(&fa3, 99) == ENOMEM) { overflow = 1; break; }
    }
    CHECK(overflow, "actions capacity ENOMEM at 17th");

    /* 5. invalid args -> EINVAL */
    CHECK(posix_spawn(NULL, "/bin/echo", NULL, NULL, argv1, environ) == EINVAL, "null pid EINVAL");

    printf(fails == 0 ? "ALL SHIM TESTS PASS\n" : "SHIM TESTS FAILED: %d\n", fails);
    return fails != 0;
}
