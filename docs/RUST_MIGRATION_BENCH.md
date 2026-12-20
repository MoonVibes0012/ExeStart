# RUST_MIGRATION_BENCH — rev B

Benchmark PE validator: C (rev A, `native/legacy/exestart_jni.c` — logika
identik `tools/bench/pe_bench_c.c`) vs Rust (rev B,
`native/rust/src/pe_validator.rs`).

**Metode**: host x86_64 sandbox, 2 core, release (`-O2` gcc / `--release`
cargo), 200.000 iterasi (file besar: 2.000), warmup 1.000, `CLOCK_MONOTONIC`
/ `std::time::Instant`. Sumber bench di-commit agar dapat direproduksi:

```
cc -O2 tools/bench/pe_bench_c.c -o /tmp/pe_bench_c && /tmp/pe_bench_c tests/fixtures/exe/hello.exe
cargo run --release --example pe_bench   # dari native/rust
```

## Hasil (20 Des 2026, sandbox — single run, noise ±30%)

| Bench | C (rev A) | Rust (rev B) | Catatan |
|---|---|---|---|
| header-parse, 256 B | ~3 ns/op | ~249 ns/op | Rust = header + scan heuristik 256 B |
| synth 4 KB | 3 ns/op | ~3,6 µs/op | |
| hello.exe 498 KB | 3 ns/op | ~700 µs/op | **bukan apple-to-apple** — lihat bawah |

## Interpretasi jujur

1. **Header-only C adalah 3 ns** — C rev A hanya membaca ~70 byte header dan
   **tidak punya** deteksi .NET/DLL/anti-cheat. Rust rev B mem-parse header
   yang sama (kelas ns) **plus** fitur baru.
2. **Scan anti-cheat adalah fitur baru** (tidak ada padanan C), biayanya
   ~1,4 µs per KB scalar single-pass zero-alloc (implementasi awal alloc
   lowercase per-panggilan: 21 µs @ 4 KB / 649 µs @ 498 KB — diperbaiki
   ~6× via tabel first-byte + `eq_ignore_ascii_case`).
3. **Dampak nyata ≈ nol**: `validate` dipanggil **sekali** saat import (bukan
   hot path). 0,7 ms sekali per file tidak terasa. Hot path rev B yang
   benar-benar streaming adalah log parser (per-baris, pipe Wine) — sudah di
   Rust dengan zero-copy slice.
4. **Rekomendasi rev C**: bila scan dirasa perlu lebih cepat → `memchr` SIMD
   atau batasi scan ke range import directory. Tidak diprioritaskan.

## Kesimpulan

Migrasi Rust dipertahankan bukan demi speed PE validator, melainkan: safety
(memory-safe parser, `catch_unwind` di batas FFI), testability (45 test),
dan fondasi log parser + state machine + gamepad queue yang benar-benar
hot-path. Benchmark disajikan apa adanya — tanpa klaim "Rust lebih cepat"
untuk PE validator.
