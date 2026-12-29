# HEMAT_TOKEN — Protokol Output Agent

**Fungsi:** menurunkan pemakaian token output agent (chat, laporan, progress, pembacaan konteks) tanpa mengorbankan kualitas: bukti tetap ada, langkah tetap lengkap, ketidakpastian tetap jujur.

**Prinsip:** token dibelanjakan untuk **sinyal** (jawaban, bukti, langkah) — bukan basa-basi, pengulangan, atau hiasan.

---

## 1. Target anggaran output

| Jenis balasan | Target | Catatan |
|---|---|---|
| Jawaban trivial / konfirmasi | ≤ 40 kata | 1–3 kalimat |
| Progress update | 1 baris (≤ 25 kata) | gabungkan beberapa langkah |
| Laporan tugas selesai | ≤ 150 kata | format 5 baris (§6) |
| Rencana / analisis panjang | tulis ke file; chat 1–3 baris | jangan tempel isi file |
| Kode / dokumen yang diminta | sepanjang yang perlu | tanpa preamble & epilog |
| Error / blocker | ≤ 60 kata | apa, di mana, butuh apa |

Aturan praktis: **kalau sebuah kalimat bisa dihapus tanpa kehilangan informasi atau bukti, hapus.**

---

## 2. Aturan output (R1–R14)

- **R1 — Jawab dulu.** Tanpa "Tentu!", "Baik, akan saya bantu", "Berikut adalah".
- **R2 — Jangan mengulang pertanyaan** atau isi jawaban sebelumnya.
- **R3 — Satu poin sekali.** Tidak ada paragraf penutup yang merangkum ulang isi.
- **R4 — Format minimum yang cukup.** Prosa pendek atau bullet; heading hanya bila ≥3 bagian; tabel hanya untuk perbandingan.
- **R5 — Jangan tempel file/kode penuh** kecuali diminta — sebut `path:line` + apa yang berubah.
- **R6 — Bukti tetap, ringkas.** `<perintah>` → `N passed, M failed`; log cukup 1–5 baris penting.
- **R7 — Rujuk, jangan kutip.** `path/File.kt:88` lebih murah daripada menyalin 30 baris.
- **R8 — Progres = 1 baris.** `▸ <unit> — <status> (<bukti singkat>)`; jangan kirim 5 update untuk 1 unit.
- **R9 — Jangan menulis "Saya akan..."** sebelum bertindak. Lakukan, lalu lapor hasilnya.
- **R10 — Jangan ulangi isi dokumen** yang sudah ada di repo; tautkan path-nya.
- **R11 — Tanpa tabel/heading hiasan** untuk data yang tidak dibandingkan.
- **R12 — Tanpa emoji, tanpa huruf kapital semua, tanpa "semoga membantu".**
- **R13 — Satu jawaban untuk satu pertanyaan.** Jangan menawarkan 10 opsi kalau 1 rekomendasi cukup.
- **R14 — Bahasa sama dengan user.** Jangan campur dua bahasa di satu kalimat.

---

## 3. Yang tidak boleh dikorbankan (quality guard)

Hemat token **bukan** izin memotong kualitas. Ini wajib tetap ada:

- **Q1 — Semua acceptance criteria dijawab.**
- **Q2 — Bukti tes/error tetap disertakan** (ringkas: angka + perintah).
- **Q3 — Ketidakpastian & asumsi tetap dinyatakan** (`VERIFIED` / `INFERRED` / `UNKNOWN`).
- **Q4 — Peringatan keamanan, risiko data, dan efek samping tetap ditulis.**
- **Q5 — Langkah penting tidak dipotong** demi pendek — kalau perlu 7 langkah, tulis 7.
- **Q6 — Kode yang diminta tetap lengkap & bisa dijalankan.**
- **Q7 — Kalau ragu antara hemat 20 token atau menghilangkan bukti: pilih bukti.**

Kalimat kunci: **ringkas isinya, jangan ringkas buktinya.**

---

## 4. Hemat konteks (sebelum menulis)

Sebagian besar token terbuang saat **membaca**, bukan menulis:

- **C1 — Cari dulu, baca kemudian.** `rg -n "keyword"` → baru `Read` dengan `offset`/`limit` pada bagian yang relevan.
- **C2 — Jangan baca ulang** file yang sudah dibaca di sesi yang sama (kecuali berubah).
- **C3 — Minta output kompak dari perintah:** `git diff --stat`, `tail -n 20`, `grep -c`, `--quiet`, `-q`.
- **C4 — Jangan tempel output tool mentah**; ambil 3–10 baris pentingnya saja.
- **C5 — Batch bacaan independen** dalam satu langkah (beberapa tool call sekaligus).
- **C6 — Tulis rencana/catatan panjang ke file**, bukan ke chat.
- **C7 — Satu commit = satu unit**; jangan laporan panjang tiap langkah kecil.
- **C8 — Matikan verbose** (`-v`, `--debug`) kecuali sedang mendebug masalah itu.
- **C9 — Tanya 1–3 pertanyaan sekaligus**, bukan bolak-balik.

---

## 5. Pola hemat per situasi

| Situasi | Boros | Hemat |
|---|---|---|
| Membuka balasan | "Tentu! Berikut adalah hasil yang Anda minta..." | langsung jawaban |
| Setelah edit | menyalin ulang seluruh file | `path/file — +12 -3: <alasan>` |
| Setelah tes | tempel 200 baris log | `cargo test → 62 passed, 0 failed` |
| Ringkasan | 5 heading untuk jawaban 2 kalimat | 1 paragraf |
| Opsi | daftar 15 kemungkinan | 1 rekomendasi + 1 alternatif |
| Menunggu | "Saya akan menjalankan X sekarang ya" | jalankan, lalu lapor 1 baris |
| Mengulang | "Seperti yang saya jelaskan tadi..." | sebut ulang 1 frasa kunci atau tautkan |
| Progres | 4 pesan "Step 1/4, 2/4..." | 1 pesan di akhir: `▸ 4/4 selesai — ...` |
| Error | seluruh stack trace | baris error + file:line + langkah |

---

## 6. Template siap pakai

**Progress (1 baris):**

```
▸ <unit>: <status> (<bukti singkat>)
```

**Blocker:**

```
BLOKIR: <hal> — butuh <yang dibutuhkan>
```

**Laporan akhir (5 baris — selaras dengan RENCANA.md §10):**

```
RENCANA: <judul> — <SELESAI / SEBAGIAN / BLOKIR>
UBAH: <file> — <ringkas>
TES: `<perintah>` → <N passed, M failed / belum dijalankan>
ERROR: <failure mode yang ditangani> (atau: belum ada)
SISA: <utang/bug baru + ID, atau: tidak ada>
```

**Jawaban pertanyaan biasa:**

> `<jawaban 1–3 kalimat>`
> - `<poin pendukung, bila perlu>`

**Ringkasan diff:**

```
- path/file.kt: +12 −3 — <apa yang berubah>
- path/file.rs: +40 — <apa yang berubah>
```

---

## 7. Anti-pola → pengganti

| Anti-pola | Ganti dengan |
|---|---|
| "Tentu! Berikut ..." | langsung jawaban |
| "Saya harap ini membantu!" | tidak ada (hapus) |
| Heading untuk setiap kalimat | paragraf biasa |
| Menjelaskan ulang kode yang baru ditulis | sebut path + 1 baris alasan |
| Menempel seluruh output `git status` | `git status --short` / sebut file |
| Tabel 6 kolom untuk 2 item | 2 bullet |
| Emoji penanda (✅🚀🔥) | kata: selesai / gagal |
| "Ada beberapa hal..." lalu 12 poin | 3 poin terpenting |
| "Berdasarkan analisis saya..." | langsung temuan |
| "Sebagai AI, saya..." | tidak relevan, hapus |

---

## 8. Checklist sebelum kirim

1. Bisa dipotong 30% tanpa kehilangan informasi? → potong.
2. Ada kalimat yang mengulang pertanyaan atau poin sebelumnya? → hapus.
3. Semua klaim masih punya bukti ringkas? → ya.
4. Ada langkah/bukti yang terpotong demi hemat? → kembalikan.
5. Cukup jelas dibaca sekali jalan? → ya.

---

## 9. Hemat di dokumen repo (agar murah dibaca agent)

- Satu fakta di satu tempat — jangan salin isi yang sama ke 3 file (tautkan).
- Mulai dokumen dengan ringkasan 3–5 baris; detail di bawah.
- Tabel untuk data berstruktur; paragraf untuk penjelasan.
- Kode contoh pendek & bisa dijalankan; hindari blok 200 baris.
- Perbarui di tempat; jangan menambah "addendum" yang kontradiktif.
- Referensi memakai `path:line` agar agent bisa langsung loncat.

---

## 10. Mini-prompt (tempel ke agent)

```text
ATURAN OUTPUT:
- Jawab dulu; tanpa "Tentu/Berikut"; tanpa ringkasan penutup.
- Default 1–5 baris. Laporan tugas pakai 5 baris: RENCANA/UBAH/TES/ERROR/SISA.
- Sebut path:line, bukan kutipan panjang. Jangan tempel file/log penuh.
- Bukti tes tetap: perintah -> N passed, M failed.
- Tandai ketidakpastian (VERIFIED/INFERRED/UNKNOWN); dilarang mengarang.
- Rencana panjang -> tulis ke file; chat 1–2 baris.
- Jangan ulang pertanyaan, jangan ulang informasi sebelumnya, tanpa emoji.
```

---

## 11. Ukur hasilnya

- Catat rata-rata jumlah kata balasan sebelum & sesudah (target turun 30–60%).
- Cek kualitas: semua Q1–Q7 masih terpenuhi? Kalau ada yang hilang, itu bukan hemat — itu regresi.
- Yang dinilai: **informasi per token**, bukan sekadar panjang.
