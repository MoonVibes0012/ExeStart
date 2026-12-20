// Benchmark PE parser Rust (host) — jalankan: cargo run --release --example pe_bench
// Output: ns/op untuk parse() pada fixture sintetis + file nyata hello.exe.

use exestart_jni::pe_validator::parse;
use std::time::Instant;

fn bench(name: &str, data: &[u8], iters: u32) {
    // warmup
    let mut acc = 0u64;
    for _ in 0..1000 {
        acc = acc.wrapping_add(parse(data).unwrap().machine as u64);
    }
    let start = Instant::now();
    for _ in 0..iters {
        acc = acc.wrapping_add(parse(data).unwrap().machine as u64);
    }
    let el = start.elapsed();
    println!(
        "{name}: {} iter · {:?} total · {:.0} ns/op (acc={acc})",
        iters,
        el,
        el.as_nanos() as f64 / iters as f64
    );
}

fn main() {
    let mut b = vec![0u8; 4096];
    b[0] = b'M'; b[1] = b'Z';
    b[0x3C..0x40].copy_from_slice(&0x40u32.to_le_bytes());
    b[0x40..0x44].copy_from_slice(b"PE\0\0");
    b[0x44..0x46].copy_from_slice(&0x8664u16.to_le_bytes());
    b[0x40 + 24 + 68..0x40 + 24 + 70].copy_from_slice(&3u16.to_le_bytes());

    let exe = std::fs::read("../../tests/fixtures/exe/hello.exe")
        .unwrap_or_else(|_| b.clone());

    bench("pe_parse(synth 4KB)", &b, 200_000);
    bench("pe_parse(synth 256B, header-dominan)", &b[..256], 200_000);
    // file besar: iterasi dikurangi (100GB traffic tidak perlu)
    let iters = if exe.len() > 65536 { 2_000 } else { 200_000 };
    bench("pe_parse(hello.exe)", &exe, iters);
}
