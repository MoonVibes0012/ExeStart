# RENCANA — Protokol Eksekusi Anti-Ngarang

**Fungsi:** (1) mencegah alur ngarang, kerja tanpa tes, bug numpuk, dan hasil asal jadi; (2) memastikan alur jelas, tes lengkap, error diurus, dan pekerjaan **siap dibangun** sebelum satu baris kode ditulis.

**Berlaku untuk:** semua perubahan non-trivial (fitur, fix, refactor, build/CI, kontrak/FFI).
**Tidak berlaku untuk:** koreksi typo murni di dokumentasi — tetap dicek ulang sebelum commit.

- Kalau kamu **agent**: mulai dari §3 (alur) dan §4 (template). Jangan lewati gate.
- Kalau kamu **manusia**: §0 dan §5 cukup untuk menilai apakah sebuah rencana layak dikerjakan.

---

## 0. Masalah → pencegahan

| Masalah | Gejala khas | Dicegah oleh |
|---|---|---|
| **Alur ngarang** | langkah "kelihatan masuk akal" tapi tidak ada di kode; API/path dikarang | §2 Kamus kejujuran (A1–A7), Fase 1 Recon |
| **Tanpa tes** | "build sukses" dianggap selesai; hanya happy path diuji | §6 Matriks tes (T1–T7), §7 DoD |
| **Bug numpuk** | bug ditemukan tapi tidak dicatat; fix tanpa regresi | §9 Manajemen bug (B1–B8) |
| **Asal jadi** | langsung ngoding; setengah jalan; "sekalian" refactor | §3 Gate 0–7, §5 Definition of Ready |
| **Alur tidak jelas** | rencana cuma di kepala; langkah berubah-ubah | §4 Template RENCANA |
| **Tes tidak lengkap** | error/boundary tidak diuji | §6 Matriks tes |
| **Error tidak diurus** | catch kosong, panic, silent default, error jadi sukses palsu | §8 Kebijakan error (E1–E8) |
| **Tidak siap dibangun** | rencana tanpa AC, fakta, risiko, rollback | §5 Definition of Ready |

---

## 1. Empat prinsip

1. **Bukti > klaim.** Setiap pernyataan tentang kode harus bisa ditunjuk: `path:baris`, perintah + output, atau nama tes. Tanpa itu, tulis `UNKNOWN`.
2. **Rencana dulu, kode kemudian.** Tidak ada edit sebelum ada rencana 1 halaman yang lolos Definition of Ready (§5).
3. **Kecil, teruji, terkirim.** Satu unit logis = satu commit = satu bukti tes. Jangan campur fitur, refactor, dan formatting.
4. **Gagal nyaring, pulih bersih.** Error tidak ditelan; setiap kegagalan punya perilaku yang direncanakan dan tes yang membuktikannya.

**Cara pakai singkat (7 langkah):**

1. Salin template §4 → `RENCANA/<YYYY-MM-DD>-<slug>.md`.
2. Isi Fakta (dengan bukti) dan UNKNOWN.
3. Tulis AC, tes, error, risiko → cek §5 DoR.
4. Kerjakan Fase 3 → 4 → 5 → 6 (§3).
5. Jalankan gate repo (Lampiran A).
6. Cek §7 DoD.
7. Kirim laporan 5 baris (§10).

---

## 2. Kamus kejujuran (anti-ngarang)

Setiap pernyataan tentang kode wajib memakai salah satu label ini:

| Label | Arti | Wajib menyertakan |
|---|---|---|
| `VERIFIED` | dibaca langsung di file, atau dijalankan | `path:baris` atau perintah + output |
| `DOCUMENTED` | tertulis di README/dokumen repo | nama file + bagian |
| `PLANNED` | ada di roadmap/TODO/stub | path |
| `INFERRED` | kesimpulan sendiri | alasan + cara membuktikan |
| `UNKNOWN` | belum tahu | apa yang perlu dicek |

**Aturan A (wajib):**

- **A1 — Baca sebelum klaim.** Sebut `path:baris` untuk setiap klaim tentang kode. Gunakan `rg`/`Read` dulu, bukan ingatan.
- **A2 — Tidak ada bukti, tidak ada klaim.** Dilarang menulis "sudah", "berhasil", "hijau", "jalan", "aman" tanpa output nyata.
- **A3 — `UNKNOWN` itu jawaban yang sah.** Tulis `UNKNOWN: <hal> — cek: <perintah/file>`. Dilarang menutup celah dengan "biasanya".
- **A4 — Jangan mengarang API, path, atau perintah.** Cek dengan `rg`, `--help`, atau file build. Perintah yang tidak ada = bug di rencana.
- **A5 — Laporkan apa adanya.** Tes gagal → tulis gagal + baris error inti. Jangan "hampir lulus", jangan "seharusnya".
- **A6 — Pisahkan "sudah kujalankan" dan "belum".** Kalau belum, tulis `BELUM DIUJI` + alasannya.
- **A7 — Asumsi ditulis, bukan disembunyikan.** Setiap asumsi punya cara verifikasi.

**Sinyal red flag** — kalau muncul di tulisanmu, berhenti dan buktikan:

| Frasa | Ganti dengan |
|---|---|
| "seharusnya jalan" | "belum dijalankan; perlu `<perintah>`" |
| "kemungkinan besar ada di..." | `rg -n "..."` → `path:baris` |
| "sudah dites" tanpa output | `<perintah>` → `N passed, M failed` |
| "CI hijau" tanpa cek | status run / `gh run view <id>` |
| "biasanya di file X" | cek file X, baru klaim |
| "dll." untuk daftar file | daftar eksplisit |
| "saya sudah memeriksa semuanya" | sebut apa yang diperiksa + bukti |

---

## 3. Alur wajib 0 → 7 (setiap gate harus lolos)

```mermaid
flowchart LR
    F0["0 · Intake"] --> F1["1 · Recon"] --> F2["2 · Rencana"] --> F3["3 · Implementasi"] --> F4["4 · Tes"] --> F5["5 · Review error"] --> F6["6 · Build & verifikasi"] --> F7["7 · Serah terima"]
```

| Fase | Yang dilakukan | Output | Gate (syarat lanjut) |
|---|---|---|---|
| **0 · Intake** | tulis ulang tugas; daftar AC; daftar non-goal | konteks + AC | AC bisa diubah jadi assert |
| **1 · Recon** | baca dokumen, kode terkait, tes yang ada | tabel fakta + daftar UNKNOWN | tidak ada UNKNOWN yang memblokir |
| **2 · Rencana** | isi template §4 | RENCANA berstatus `SIAP DIBANGUN` | §5 Definition of Ready ✅ |
| **3 · Implementasi** | ubah file sesuai rencana, satu unit logis | diff | diff hanya menyentuh file di rencana |
| **4 · Tes** | tambah/ubah tes; jalankan gate repo | output tes | semua wajib lulus; ada tes error path |
| **5 · Review error** | isi tabel failure mode | tabel error | setiap failure mode punya perilaku + tes |
| **6 · Build & verifikasi** | build, cek secret/ukuran, review diff | bukti build | §7 DoD ✅ |
| **7 · Serah terima** | perbarui dokumen, catat utang, laporan | laporan 5 baris | tidak ada klaim tanpa bukti |

**Fase 0 — Intake.** Tulis tujuan dalam 1–3 kalimat, minimal 2 acceptance criteria yang bisa diuji, dan minimal 1 non-goal. Kalau user tidak memberi AC, turunkan sendiri dan tulis sebagai asumsi.

**Fase 1 — Recon.** Baca dulu, jangan edit buta: `README`, `AGENTS_GUIDE`/`AGENTS.md`, `KNOWLEDGE_GRAPH.md`, file yang akan diubah, tes yang sudah ada. Cari dengan `rg`, bukan ingatan. Temuan tak terduga dicatat sebagai `UNKNOWN`/RISIKO — jangan diabaikan.

**Fase 2 — Rencana.** Tulis rencana dengan template §4. Status awal `DRAFT`; naik ke `SIAP DIBANGUN` hanya setelah DoR lolos. Rencana = kontrak: kalau berubah, versi baru, bukan diubah diam-diam.

**Fase 3 — Implementasi.** Satu unit logis = satu commit. Jangan mencampur refactor dengan fitur. Kalau di tengah jalan perlu file di luar rencana → perbarui rencana dulu, baru lanjut.

**Fase 4 — Tes.** Ikuti matriks §6. Jalankan gate repo (Lampiran A). Tes gagal tidak boleh dihapus/dilunakkan; perbaiki kode atau tes yang salah dan catat alasannya.

**Fase 5 — Review error.** Telusuri setiap input eksternal (user, file, jaringan, native, OS) dan tanya: "kalau ini gagal, apa yang terjadi?" Isi tabel §8. Perbaiki jalur yang belum punya penanganan.

**Fase 6 — Build & verifikasi.** Jalankan build penuh sesuai repo; cek `git diff --stat`; pastikan tidak ada secret (token, kredensial, path absolut) dan tidak ada file sampah. Bandingkan diff dengan rencana.

**Fase 7 — Serah terima.** Perbarui dokumentasi yang relevan (`README`, `CHANGELOG`, `HANDOFF`, `KNOWLEDGE_GRAPH`, `BUG_HUNT_LOG`). Catat sisa pekerjaan/utang dengan ID. Kirim laporan §10.

---

## 4. Template RENCANA (salin)

```markdown
# RENCANA — <judul singkat>

- Tanggal: YYYY-MM-DD
- Status: DRAFT | SIAP DIBANGUN | DIKERJAKAN | SELESAI | DIBATALKAN
- Ruang lingkup: <repo / modul / fitur>

## 1. Masalah & tujuan
<1–3 kalimat: apa yang salah/belum ada dan apa yang ingin dicapai.>

## 2. Acceptance criteria (bisa diuji)
- [ ] **AC-1** — <perilaku yang bisa di-assert>
- [ ] **AC-2** — ...

## 3. Non-goal
- <hal yang sengaja tidak dikerjakan>

## 4. Fakta & bukti (VERIFIED)
| # | Klaim | Bukti |
|---|---|---|
| F1 | <klaim> | `path/file:baris` / `<perintah>` → `<output>` |

## 5. Asumsi & UNKNOWN
| Item | Label | Cara memverifikasi |
|---|---|---|
| U1 | UNKNOWN | `<perintah/file yang akan dicek>` |

## 6. Perubahan yang direncanakan
| # | File | Perubahan | Alasan (AC) |
|---|---|---|---|
| 1 | `path/file` | <ringkas> | AC-1 |

## 7. Rencana tes
| Level | Skenario | Input | Hasil yang diharapkan |
|---|---|---|---|
| Unit | happy path | ... | ... |
| Boundary | ... | ... | ... |
| Error | ... | ... | ... |
| Regresi | ... | ... | ... |

## 8. Rencana penanganan error
| Failure mode | Perilaku | Pesan / log | Tes |
|---|---|---|---|
| <input kosong / file hilang / timeout / native absen> | <fallback / gagal jelas> | <pesan> | <nama tes> |

## 9. Risiko & rollback
- Risiko: ... → mitigasi: ...
- Rollback: `git revert <commit>` / <langkah lain>

## 10. Bukti selesai (diisi saat selesai)
- [ ] Tes: `<perintah>` → `<N passed, M failed>`
- [ ] Build: `<perintah>` → `<output ringkas>`
- [ ] Commit: `<hash>`
- [ ] Dokumen diperbarui: <file>
```

**Cara pakai:** simpan sebagai `RENCANA/<YYYY-MM-DD>-<slug>.md` (atau tempel di deskripsi PR). Satu tugas = satu rencana. Rencana yang sudah `SELESAI` tidak ditimpa — buat rencana baru dan tautkan.

---

## 5. Definition of Ready — kapan "siap dibangun"

Rencana boleh mulai dikerjakan hanya jika **semua** ini ✅:

- [ ] Tujuan & masalah tertulis 1 paragraf.
- [ ] ≥2 acceptance criteria yang bisa diuji.
- [ ] Non-goal tertulis.
- [ ] File yang akan disentuh terdaftar dari hasil baca (`path:line`), bukan tebakan.
- [ ] Setiap AC punya ≥1 tes; ada ≥1 tes jalur error/boundary.
- [ ] Failure mode utama terdaftar + perilaku yang diinginkan.
- [ ] Risiko + rollback ada.
- [ ] Dependency/tool/izin baru sudah dicek ada atau cara mendapatkannya.
- [ ] Tidak ada `UNKNOWN` yang memblokir.

> Rencana yang belum lolos DoR statusnya `DRAFT` — **jangan dikoding**.

---

## 6. Matriks tes minimum (tes lengkap)

| Level | Kapan wajib | Contoh wujud |
|---|---|---|
| **Unit** | setiap fungsi logika baru/diubah | `@Test` JUnit (Kotlin), `#[test]` (Rust) |
| **Boundary** | ada angka/ukuran/indeks | 0, 1, max, max+1, string kosong |
| **Error path** | ada input eksternal / operasi bisa gagal | input invalid, file hilang, timeout, native absen |
| **Kontrak / FFI** | JNI/FFI/API publik berubah | nama & signature Kotlin ↔ Rust sinkron |
| **Integrasi** | ada wiring antar modul | fungsi A memanggil B dengan data nyata |
| **Regresi** | setiap perbaikan bug | tes gagal sebelum fix, lulus sesudahnya |
| **Smoke / e2e** | alur utama berubah | perintah gate repo (Lampiran A) |
| **Manual device** | tidak bisa diotomasi (mis. HP arm64) | langkah + hasil, ditulis di laporan |

**Aturan T (wajib):**

- **T1 — Tidak ada perilaku baru tanpa tes.** Termasuk perbaikan bug.
- **T2 — Setiap fix bug wajib tes regresi** yang gagal sebelum fix dan lulus sesudahnya.
- **T3 — Deterministik.** Tanpa network/time/random tanpa seed; kalau tidak bisa, tandai sebagai tes lingkungan.
- **T4 — Nama tes = perilaku.** `validate_empty_input_returns_error`, bukan `test1`.
- **T5 — Tes error meng-assert error yang benar**, bukan sekadar "tidak crash".
- **T6 — Jangan melunakkan tes agar hijau.** Menghapus/menonaktifkan tes = utang ber-ID + alasan.
- **T7 — Laporkan angka nyata** dari output: `N passed, M failed`.

**Yang dianggap cukup per jenis perubahan:**

| Perubahan | Minimal tes |
|---|---|
| Fungsi murni baru | unit happy + boundary + error |
| Bug fix | regresi + seluruh tes lama tetap lulus |
| Layar/UI baru | unit state/ViewModel + smoke/manual checklist |
| Export JNI/FFI baru | kontrak signature + unit Rust + 1 smoke |
| Perubahan build/CI | jalankan perintah gate lokal + CI |
| Refactor tanpa perubahan perilaku | semua tes lama lulus + review diff |

**Contoh pola (ilustrasi, sesuaikan dengan API nyata repo):**

```rust
#[test]
fn parse_empty_input_returns_error() {
    let out = parse(&[]);
    assert!(out.is_err(), "input kosong harus error, bukan diam");
}
```

```kotlin
@Test
fun `empty argument line returns empty list`() {
    assertEquals(emptyList<String>(), ArgParser.split(""))
}
```

---

## 7. Definition of Done — kapan "selesai"

- [ ] Semua acceptance criteria terbukti (ada tes/output).
- [ ] Kode hanya melakukan apa yang direncanakan — tidak lebih tanpa catatan.
- [ ] Semua tes lulus; output ringkas dicatat.
- [ ] Ada tes baru untuk perilaku baru + jalur error.
- [ ] Error diurus (§8): tidak ada catch kosong, panic tak sengaja, atau silent default.
- [ ] Build bersih sesuai gate repo.
- [ ] `git diff` kecil, tidak ada file sampah/secret.
- [ ] Dokumen diperbarui (`CHANGELOG`/`HANDOFF`/`README`/`KNOWLEDGE_GRAPH` bila perlu).
- [ ] Commit sesuai konvensi repo; CI hijau (atau dijelaskan kenapa belum).
- [ ] Utang/bug baru tercatat dengan ID.

---

## 8. Kebijakan error — error diurus, bukan ditelan

**Aturan E:**

- **E1 — Fail loud.** Error tidak boleh hilang. Tidak ada `catch {}` kosong; tidak ada `let _ =` untuk hasil yang bisa gagal tanpa alasan.
- **E2 — Fail safe.** Saat gagal, state tetap konsisten: temp file dihapus, lock dilepas, proses di-stop.
- **E3 — Pesan error berguna.** Isi: apa yang gagal + konteks (nilai/path) + langkah berikut. Bukan sekadar "error".
- **E4 — Recoverable vs fatal.** Recoverable → fallback/retry dengan batas. Fatal → berhenti + pesan jelas.
- **E5 — Jangan ubah error jadi sukses palsu.** Default value yang menyesatkan = bug tersembunyi.
- **E6 — Validasi di boundary.** API publik, JNI/FFI, file, network, input user.
- **E7 — Bersihkan resource & batasi waktu.** Cleanup di semua jalur; timeout untuk I/O.
- **E8 — Jalur error ikut dites.**

**Tabel wajib per fitur:**

| Failure mode | Terjadi jika | Perilaku | Pesan ke user/log | Tes |
|---|---|---|---|---|
| Input kosong | ... | tolak dengan pesan | ... | ... |
| File tidak ada | ... | ... | ... | ... |
| Izin ditolak | ... | ... | ... | ... |
| Native / dependency absen | ... | degradasi terbatas atau gagal jelas | ... | ... |
| Timeout / tidak ada respons | ... | batas waktu + pesan | ... | ... |
| Resource habis (disk/memori) | ... | cek sebelum aksi | ... | ... |

**Pola per lapisan:**

| Lapisan | Pola yang benar | Anti-pola |
|---|---|---|
| Rust core | `Result<T, E>` + error enum deskriptif | `unwrap()` pada input user; `panic!` untuk input; `let _ = result;` |
| FFI / JNI | `catch_unwind`; error jadi nilai error untuk pemanggil | panic menyeberang FFI; error diabaikan |
| Kotlin / UI | state error eksplisit (`sealed`/`Result`); pesan terlihat | `runCatching {}.getOrNull()`; `catch {}` kosong |
| I/O | cek error, konteks path, cleanup | menelan error; tanpa timeout |
| CI/build | gagal dengan pesan + exit nonzero | `\|\| true` tanpa alasan |

**Anti-pola yang dicek sebelum selesai:** `catch {}` kosong · `runCatching {}.getOrNull()` · `unwrap()`/`expect()` di input user · `let _ =` membuang error · `println` debug tertinggal · retry tanpa batas · mengabaikan return code.

---

## 9. Manajemen bug — anti-numpuk

- **B1 — Setiap bug punya ID & baris di register.** Pakai `BUG_HUNT_LOG.md` bila repo sudah punya; kalau belum, buat register dengan format di bawah.
- **B2 — Catat saat ditemukan.** Jangan "nanti" — bug yang tidak tercatat akan hilang.
- **B3 — Perbaiki kalau murah, parkir kalau mahal.** Parkir wajib alasan + pemicu (mis. "butuh HP fisik").
- **B4 — WIP limit.** Maks 1 fitur + 1 bug aktif per sesi. Jangan buka 5 front sekaligus.
- **B5 — CI merah = stop the line.** Perbaiki dulu sebelum fitur baru.
- **B6 — Fix = tes regresi.**
- **B7 — Review register tiap akhir sesi.** Hitung OPEN, eskalasi yang tua.
- **B8 — Tidak ada bug diketahui yang tidak tercatat.**

**Template register:**

```markdown
| ID | Tanggal | Gejala | Reproduksi | Dampak | Status | Bukti | Fix |
|---|---|---|---|---|---|---|---|
| BUG-001 | YYYY-MM-DD | <yang terlihat> | <langkah> | <tinggi/rendah> | OPEN / FIXED / PARKED | `path:line` / log | `<commit>` |
```

**Status:** `OPEN` → dipilih → `FIXED` (wajib commit + tes regresi); `PARKED` wajib alasan + pemicu.

---

## 10. Laporan & komunikasi

Format laporan akhir (5 baris, jujur):

```
RENCANA: <judul> — <SELESAI / SEBAGIAN / BLOKIR>
UBAH: <file yang disentuh> — <ringkas>
TES: `<perintah>` → <N passed, M failed / belum dijalankan>
ERROR: <failure mode yang ditangani> (atau: belum ada)
SISA: <utang/bug baru + ID, atau: tidak ada>
```

Kalau ada yang gagal/belum, tulis di baris `TES`/`SISA` — jangan dikubur.

---

## 11. Lampiran A — gate per repo

### Tinker

| Gate | Perintah |
|---|---|
| Unit JVM | `./gradlew --no-daemon testDebugUnitTest` |
| Clippy Rust | `cd native/rust && cargo clippy --all-targets -- -D warnings` |
| Tes Rust | `cd native/rust && cargo test` |
| Build native | `cd native/rust && cargo ndk -t arm64-v8a build --release` |
| Build APK | `./gradlew --no-daemon assembleDebug` |
| CI | `.github/workflows/android.yml` — job `unit-test`, `build-native`, `build-apk` |

### ExeStart

| Gate | Perintah |
|---|---|
| Tes Rust | `cargo test --manifest-path native/rust/Cargo.toml --all-targets` |
| Clippy Rust | `cargo clippy --manifest-path native/rust/Cargo.toml --all-targets -- -D warnings` |
| PE compat (Python) | `python3 tests/test_pe_compat.py` |
| Unit JVM | `./gradlew --no-daemon testDebugUnitTest` |
| Audit ELF | `bash tools/check-arm-compat.sh app/src/main/jniLibs/arm64-v8a` |
| Smoke host | `bash tools/live-runtime-smoke.sh` (butuh `nonkernel-rs` di PATH) |
| CI | `.github/workflows/android.yml` — `unit-test` → `build-hangover` → `build-apk` |

### nonkernel-rs

| Gate | Perintah |
|---|---|
| Gate lengkap | `scripts/verify-sandbox.sh --proxy --smoke` (pertama kali: tambah `--fetch`) |
| Format | `cargo fmt --all -- --check` |
| Clippy | `cargo clippy --all-targets -- -D warnings` |
| Tes Rust | `cargo test --release --locked -- --test-threads=2` |
| Tes Python | `cd bindings/python && uv run --frozen pytest -q` |
| Smoke | `cargo run --release --locked -- exec --offline -- uname -a` |

> Perintah yang butuh perangkat (HP arm64), KVM, atau jaringan tidak boleh dianggap "lulus" tanpa hasil nyata — tulis `BELUM DIUJI (butuh perangkat)`.

---

## 12. Lampiran B — dokumen yang dibaca sebelum mulai

| Repo | Wajib dibaca |
|---|---|
| Tinker | `README.md`, `AGENTS_GUIDE.md`, `KNOWLEDGE_GRAPH.md`, `core/ui/theme/*`, tes yang ada (`app/src/test`, `native/rust/src`) |
| ExeStart | `README.md`, `AGENTS_GUIDE.md`, `HANDOFF.md`, `BUG_HUNT_LOG.md`, `INCONSISTENCY_LOG.md`, `KNOWLEDGE_GRAPH.md`, `docs/*` yang relevan |
| nonkernel-rs | `README.md`, `AGENTS.md`, `CHANGELOG.md`, `ideas.md`, `examples/SANDBOX_NOTES.md`, `KNOWLEDGE_GRAPH.md` |

---

## 13. Checklist 60 detik (sebelum bilang "selesai")

1. Semua AC ada tesnya?
2. Output tes tertempel (angka nyata)?
3. Ada tes untuk jalur error?
4. Ada `catch {}` kosong / `unwrap()` di input user?
5. Diff hanya menyentuh file di rencana?
6. Dokumen & utang tercatat?
7. Ada klaim tanpa bukti di laporan?

Kalau ada satu saja yang "tidak", statusnya belum selesai.
