/* Benchmark PE parser versi C (logika rev A exestart_jni.c, standalone).
 * Jalankan: cc -O2 tools/bench/pe_bench_c.c -o /tmp/pe_bench_c && /tmp/pe_bench_c <file>
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

int pe_parse_c(const unsigned char *buf, int len, int *machine, int *subsystem) {
    if (len < 64) return 0;
    if (!(buf[0] == 'M' && buf[1] == 'Z')) return 0;
    unsigned int e_lfanew = 0;
    memcpy(&e_lfanew, buf + 0x3C, 4);
    if (!(e_lfanew > 0 && e_lfanew + 6 < (unsigned)len &&
          buf[e_lfanew] == 'P' && buf[e_lfanew + 1] == 'E' &&
          buf[e_lfanew + 2] == 0 && buf[e_lfanew + 3] == 0)) return 0;
    unsigned short m = 0; unsigned opt_off = e_lfanew + 4 + 20;
    memcpy(&m, buf + e_lfanew + 4, 2);
    *machine = m;
    if (opt_off + 70 < (unsigned)len) {
        unsigned short ss = 0;
        memcpy(&ss, buf + opt_off + 68, 2);
        *subsystem = ss;
    }
    return 1;
}

int main(int argc, char **argv) {
    const int ITERS = 200000;
    unsigned char synth[4096];
    memset(synth, 0, sizeof(synth));
    synth[0] = 'M'; synth[1] = 'Z';
    unsigned lf = 0x40; memcpy(synth + 0x3C, &lf, 4);
    synth[0x40] = 'P'; synth[0x41] = 'E';
    unsigned short m86 = 0x8664; memcpy(synth + 0x44, &m86, 2);

    int machine = 0, subsystem = 0;
    struct timespec t0, t1;
    clock_gettime(CLOCK_MONOTONIC, &t0);
    unsigned long acc = 0;
    for (int i = 0; i < ITERS; i++) {
        pe_parse_c(synth, sizeof(synth), &machine, &subsystem);
        acc += machine;
    }
    clock_gettime(CLOCK_MONOTONIC, &t1);
    double ns = ((t1.tv_sec - t0.tv_sec) * 1e9 + (t1.tv_nsec - t0.tv_nsec)) / ITERS;
    printf("pe_parse_c(synth 4KB): %d iter · %.0f ns/op (acc=%lu)\n", ITERS, ns, acc);

    if (argc > 1) {
        FILE *f = fopen(argv[1], "rb");
        if (f) {
            static unsigned char buf[1 << 20];
            size_t n = fread(buf, 1, sizeof(buf), f);
            fclose(f);
            clock_gettime(CLOCK_MONOTONIC, &t0);
            for (int i = 0; i < ITERS; i++) {
                pe_parse_c(buf, (int)n, &machine, &subsystem);
                acc += machine;
            }
            clock_gettime(CLOCK_MONOTONIC, &t1);
            ns = ((t1.tv_sec - t0.tv_sec) * 1e9 + (t1.tv_nsec - t0.tv_nsec)) / ITERS;
            printf("pe_parse_c(%s %zuB): %d iter · %.0f ns/op\n", argv[1], n, ITERS, ns);
        }
    }
    return 0;
}
