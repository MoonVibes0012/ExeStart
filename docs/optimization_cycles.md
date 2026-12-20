# Optimization cycles — compat / speed / efficiency

## Cycle 1 (rev A awal)
| Keputusan | Compat | Speed | Efficiency | Catatan |
|---|---|---|---|---|
| Hangover bionic (bukan proot/glibc) | ++ | + | + | tanpa rootfs, start cepat |
| Box64 DynaRec (bukan interpreter) | + | ++ | + | DynaCache 2025 |
| Views bukan Compose | = | n/a | ++ | build/CPU hemat di 3 GB RAM |
| Prefix Rencana A (runtime init) | = | − (first run ~10 s) | ++ | APK −5 MB |
| fork+execve via JNI (bukan ProcessBuilder) | + | + | = | kontrol fd penuh |
| Dark-only | = | n/a | + | rev B light via token swap |
