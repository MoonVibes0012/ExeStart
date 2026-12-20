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

## Cycle 2 (rev B)
| Keputusan | Compat | Speed | Efficiency | Catatan |
|---|---|---|---|---|
| JNI C → Rust cdylib | + | = (header ns-class; scan anti-cheat µs — fitur baru) | + | safety + testability; bench jujur di docs/RUST_MIGRATION_BENCH.md |
| Scan anti-cheat zero-alloc first-byte table | + | ~6× vs v1 alloc | + | BH-14; one-shot per import, bukan hot path |
| Virtual controller overlay Views | + | = | + | API 26 TYPE_APPLICATION_OVERLAY; tanpa Compose runtime |
| Preset layout JSON di assets | + | = | ++ | parser mini tanpa dep org.json di unit test host |
| Wine eksperimen non-fatal per-eksperimen | + | + | + | satu eksperimen gagal tidak mematikan box64/APK |
| BOX32 box64 stage terpisah | + | = | = | jalur PE32 (opsional; gagal ≠ fatal) |
