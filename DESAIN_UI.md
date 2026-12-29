# DESAIN_UI — Dari Vibe Coding ke Kelas Desainer

**Fungsi:** mengubah tampilan aplikasi hasil vibe coding yang terlihat "murahan/acak" menjadi tampilan yang **konsisten, hierarkis, dan disengaja** — seperti buatan desainer sungguhan, bukan selera per layar.

**Cara pakai:** jangan tanggal gaya satu layar sekaligus. Ikuti urutan §10 (token → layar → state → polish). Satu langkah = satu commit.

---

## 0. Kenali "vibe coding look" (diagnosa 2 menit)

| Ciri | Kenapa terlihat murah | Perbaikan |
|---|---|---|
| 4+ warna aksen | tidak ada fokus | 1 aksen + netral + error/success |
| Warna default framework (ungu Material) | tidak ada identitas | palet brand dari token |
| Semua teks sama besar / semua bold | tidak ada hierarki | maks 3 level per layar, 2 weight |
| Padding 6, 10, 13, 18, 22 | acak | grid 4dp: 4/8/12/16/24/32 |
| Radius campur 4, 8, 12, 20, pill | bentuk tidak konsisten | skala radius 2–3 nilai |
| Teks rata tengah di mana-mana | sulit dipindai | left-aligned; center hanya hero/empty |
| Emoji sebagai ikon | terlihat main-main | ikon garis 1 set, 24dp |
| Shadow tebal + gradient dekoratif | berat, "2010" | flat: surface beda + border 1px |
| Pure black `#000` / pure white `#fff` | menusuk mata | off-black/off-white dari token |
| Tombol default, gaya acak | aksi utama tidak jelas | 1 primary per layar |
| Spacing mepet di sekeliling | sesak | 16/24 breathing room |
| Empty/loading/error tidak ada | terasa rusak | 3 state wajib (§4.4) |
| Animasi bouncy di semua tempat | mabuk | 150–260 ms ease-out |
| Touch target < 44dp | susah dipakai | ≥44dp (ideal 48dp) |
| Placeholder "Lorem ipsum"/"TODO" | belum jadi | copy nyata |
| Semua kartu sama penting | tidak ada prioritas | 1 hero card, sisanya secondary |

---

## 1. Tujuh hukum

1. **Satu layar, satu fokus.** Tentukan aksi utama; sisanya bobot lebih rendah.
2. **Hierarki lewat 2 dari 3: ukuran, bobot, warna.** Jangan ketiganya sekaligus untuk hal yang sama.
3. **Spacing dari grid 4dp.** Semua jarak kelipatan 4; margin layar 16; jarak antarsection 24–32.
4. **Warna hemat.** 1 aksen · 3–5 netral · 2 fungsi (error/success). Komposisi 60% kanvas / 30% surface / 10% aksen.
5. **Konsistensi > kreativitas per layar.** Kalau layar lain pakai kartu radius 20, layar ini juga.
6. **Setiap state didesain:** default, pressed, disabled, loading, empty, error, success.
7. **Detail mengikuti token** — radius, shadow, motion, ikon — bukan selera.

---

## 2. Audit cepat (15 menit)

1. Screenshot semua layar utama.
2. Hitung: warna unik ___ · ukuran font unik ___ · radius unik ___ · nilai padding unik ___.
3. Batas sehat: aksen 1–2 · ukuran font ≤5 total · radius ≤3 · spacing hanya dari skala.
4. Tandai pelanggaran per layar.
5. Tetapkan token final di satu file (theme) — layar tidak boleh punya warna/dp mentah.

> Kalau angka temuan di atas batas: **jangan tambah fitur dulu** — rapikan token & komponen.

---

## 3. Token — fondasi tampilan konsisten

### 3.1 Warna (roles, bukan nama warna)

| Role | Fungsi | Tinker | ExeStart |
|---|---|---|---|
| background | kanvas | `Paper #FBF8F3` | `surface #0a0c10` |
| surface | kartu/panel | `Paper2 #F4EEE4` | `surface2 #141820` |
| border | garis 1px | `Line #E7E1D8` | `border #2a3040` |
| text | teks utama | `Ink #1F2933` | `text #e6e9ef` |
| muted | caption/sekunder | `Muted #8C99A6` | `muted #8a93a4` |
| accent | CTA/fokus | `Accent #E76F51` | `accent #4ba3a3` |
| accentContainer | tint lembut | `AccentTint #FBE7DF` | `surface2` |
| error / success | status | `#B3261E` | `#d95757` / `#4ba36c` |

Aturan:
- Aksen hanya untuk aksi utama, status terpilih, dan penanda kecil — bukan untuk teks panjang.
- Kontras: teks normal ≥ 4.5:1, teks ≥24sp ≥ 3:1.
- Dark mode: surface bertingkat (`#0a0c10` → `#141820`) + border tipis; jangan pure black.
- Matikan dynamic color (Material You) kalau mau identitas brand tetap — warna tidak boleh berubah per perangkat.

### 3.2 Tipografi

| Peran | Ukuran / line-height | Weight | Tinker |
|---|---|---|---|
| Display / wordmark | 32 / 38 | 600 | Fraunces |
| H1 | 28 / 34 | 600 | Fraunces |
| H2 | 22 / 28 | 500 | Fraunces |
| Body | 15 / 22.5 | 400 | Inter |
| Label / tombol | 15 / 20 | 500 | Inter |
| Caption | 12 / 16 | 400 | Inter |
| Mono / data | 13 / 19 | 400 | JetBrains Mono |

Aturan:
- Maks **2 family + 1 mono**; maks 3 weight.
- Body line-height ±1.5×; baris 50–75 karakter.
- ALL CAPS hanya untuk section label kecil (11–12sp + letter-spacing 0.4–1).
- Jangan memakai 3 ukuran berbeda untuk hal yang sama di layar berbeda.

### 3.3 Spacing

| Token | Nilai | Pemakaian |
|---|---|---|
| `xxs` | 4dp | jarak ikon–teks kecil |
| `xs` | 8dp | dalam komponen |
| `sm` | 12dp | gap antar komponen |
| `md` | 16dp | padding layar & kartu |
| `lg` | 24dp | jarak antarsection |
| `xl` | 32dp | top header / hero |

Aturan: margin layar 16 · padding kartu 16–20 · gap antarkartu 16 · antarsection 24–32 · tidak ada angka di luar skala. **Ragu? Tambah ruang kosong sebelum menambah garis/ornamen.**

### 3.4 Radius, border, elevasi

- Pilih satu gaya: **lembut** (Tinker: tombol 14, kartu 20, chip 999) atau **tegas** (ExeStart: ≤4dp).
- Jangan campur dua gaya dalam satu layar.
- Elevasi: beda surface + border 1px sudah cukup; hindari drop shadow >2dp; tanpa gradient dekoratif.
- Divider 1px warna border, jangan tebal.

### 3.5 Motion

- Standar 180ms ease-out; masuk/enter 260ms `cubic-bezier(0.22, 1, 0.36, 1)` (token `Motion` Tinker).
- Animasi hanya untuk perubahan state yang bermakna: navigasi, expand, appear.
- Press feedback: ripple / scale 0.98.
- Tanpa animasi loop kecuali indikator loading. Hormati pengaturan "reduce motion".

### 3.6 Ikon & target sentuh

- Satu set ikon garis, 24dp, stroke 1.5–2.
- Target sentuh ≥ 44dp (ideal 48dp); jarak antar target ≥ 8dp.
- Aksi penting tidak boleh ikon sendiri tanpa label.
- Jangan emoji sebagai ikon.

### 3.7 Grid & layout

- Android: margin 16dp, gutter 16dp, list item 56–72dp, tombol 48–52dp.
- Semua konten left-start; center hanya untuk hero/empty state.
- Edge-to-edge: hormati status bar & navigation inset.

---

## 4. Hierarki & layout

### 4.1 Struktur layar

1. **Top bar:** judul kiri (H1/H2), maksimal 1 aksi kanan. Tidak center-align.
2. **Hero/featured:** 1 konten utama; sisanya daftar sekunder.
3. **Section header:** caption 11–12sp + spacing 8–12.
4. **Isi:** kartu/list dengan jarak 16.
5. **Primary CTA:** 1 per layar, di posisi yang mudah dijangkau.
6. **Bottom nav:** maks 3–5 item.

### 4.2 Anatomi list item

`ikon 24 · title 15/500 · subtitle 12 muted · trailing chevron` — padding vertikal 12–16, divider mulai sejajar judul (inset 56).

### 4.3 Hierarki tombol

| Gaya | Kapan | Contoh |
|---|---|---|
| Primary filled | aksi utama, 1 per layar | `TButton(variant = TButtonVariant.Primary)` |
| Secondary outline/tonal | aksi pendukung | `TButton(variant = TButtonVariant.Ghost)` |
| Tertiary text | aksi ringan | link/teks |
| Destructive | hapus/keluar | warna error + konfirmasi |

State: default · pressed · disabled (opacity ±0.38) · loading. Label = kata kerja, sentence case ("Simpan", "Mulai").

### 4.4 State wajib (jangan hanya happy path)

| State | Isi |
|---|---|
| Loading | skeleton/spinner + label singkat |
| Empty | ikon 48 + 1 kalimat + 1 CTA |
| Error | apa yang gagal + kenapa + aksi ("Coba lagi") |
| Success | konfirmasi halus (snackbar/toast) |
| Long content | ellipsis 2 baris / scroll, jangan terpotong jelek |

### 4.5 Form

Label di atas (bukan placeholder-only) · helper text · error text di bawah field · tinggi field ≥48dp · satu kolom.

### 4.6 Dialog / bottom sheet

Title · 1–2 kalimat · 1 primary + 1 secondary ("Batal"). Destructive beda warna dan minta konfirmasi.

### 4.7 Copy / mikrocopy

- Sentence case; tanpa ALL CAPS.
- Tombol = kata kerja; error = penyebab + solusi.
- Tanpa istilah teknis di UI user; tanpa "Error 0x52" tanpa penjelasan.

---

## 5. Resep sebelum → sesudah

| Elemen | Sebelum (vibe coding) | Sesudah (desain) |
|---|---|---|
| Layar | padding 12 semua sisi, kartu tanpa judul | margin 16, top 24, gap 16; 1 judul; 1 hero card; section header |
| Kartu | radius 8, shadow 4dp, isi acak | radius token, surface, border 1px, padding 16–20, title 15/500 + body 12 muted |
| Judul | 24sp bold, center | H1 28 Fraunces 600, start, margin bawah 8 |
| Tombol | tinggi 40, radius 8, ungu, ALL CAPS | tinggi 48–52, radius token, accent, label 15/500 |
| Warna | 5 warna acak | 1 accent + netral + error/success dari token |
| Empty | layar kosong | ikon 48 + "Belum ada log" + CTA "Mulai" |
| Error | toast "Error" | "Tidak bisa membaca file — cek izin" + "Coba lagi" |
| Spacing | 6, 10, 14 | 8, 12, 16 |
| Ikon | emoji | ikon garis 24dp |
| Daftar | semua kartu sama | 1 hero + list item ringkas |

**Contoh Compose (token + primitives — bukan angka ajaib):**

```kotlin
// SEBELUM
Card(
    modifier = Modifier.padding(10.dp),
    shape = RoundedCornerShape(8.dp),
    elevation = CardDefaults.cardElevation(4.dp),
) {
    Text("Rustify", fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

// SESUDAH
TCard {
    Text("Rustify", style = MaterialTheme.typography.headlineMedium)
    Text("Analisis APK → blueprint Rust", style = MaterialTheme.typography.bodySmall)
}
```

**Contoh Views (ExeStart — token dari `docs/UI_TOKENS.md`):**

```kotlin
// SEBELUM: angka ajaib tersebar
btn.setBackgroundColor(Color.parseColor("#4ba3a3"))
btn.setPadding(10, 8, 10, 8)

// SESUDAH: token + ukuran sentuh
btn.background = GradientDrawable().apply {
    setColor(ACCENT); cornerRadius = 4 * density
}
btn.minHeight = dp(44)
btn.setPadding(dp(16), dp(12), dp(16), dp(12))
```

---

## 6. Komponen wajib (primitives)

Layar tidak boleh menulis ulang: `TButton`, `TCard`, `TChip`, `SectionHeader`, `ListRow`, `EmptyState`, `ErrorState`, `LoadingState`, `Badge`, `Divider`.

Aturan:
- Satu komponen = satu sumber; kalau tampilan sama dipakai 2 layar → jadikan primitive.
- Primitive membaca token; layar tidak hardcode warna/dp (Tinker: aturan keras AGENTS_GUIDE).
- Kalau butuh variasi → tambah `variant` di primitive, bukan bikin komponen baru.

---

## 7. Aksesibilitas minimum

- Kontras teks ≥ 4.5:1 (≥3:1 untuk teks besar).
- Target sentuh ≥ 44dp; label konten (`contentDescription`) untuk ikon aksi.
- Teks tetap terbaca pada font scale 200% — hindari lebar tetap.
- Jangan hanya warna untuk menandai status (tambah ikon/teks).
- Urutan fokus & semantik benar (Compose semantics / Views contentDescription).

---

## 8. Checklist "sudah tampak seperti buatan desainer"

- [ ] 1 aksen, ≤5 netral, error/success konsisten.
- [ ] ≤4 ukuran teks per layar; ≤2 family + 1 mono; ≤3 weight.
- [ ] Semua jarak kelipatan 4; margin 16; antarsection 24–32.
- [ ] ≤2–3 nilai radius, 1 gaya.
- [ ] 1 primary CTA per layar.
- [ ] Tidak ada teks center untuk paragraf; tidak ada emoji; tanpa gradient dekoratif; shadow ≤2dp.
- [ ] State empty / loading / error ada.
- [ ] Touch target ≥ 44dp; kontras lolos.
- [ ] Ikon satu set; motion ≤ 260ms.
- [ ] Copy nyata: sentence case, tombol = kata kerja.

---

## 9. Anti-pola

- Menambah warna baru untuk "biar rame".
- Mengganti font tiap layar / memakai 4 weight.
- Menumpuk shadow + border + gradient sekaligus.
- Card berjejer tanpa hierarki; semua tombol primary.
- Center-align semua teks.
- Ikon emoji; emoji di judul.
- Menyembunyikan error dengan toast "Error".
- Animasi 500ms bouncy untuk hal sepele.
- Angka ajaib (`16.dp`, `#fff`) di file layar, bukan token.

---

## 10. Alur eksekusi (4 commit kecil)

1. **Token** — warna/tipe/spacing/radius/motion di satu file; hapus nilai liar dari layar.
2. **Komponen** — primitive (button, card, list row, header) dipakai semua layar.
3. **Hierarki & state** — 1 fokus per layar; hero; empty/loading/error.
4. **Polish** — ikon, motion, kontras, copy.

Setelah tiap langkah: screenshot sebelum/sesudah + commit (`[theme]`, `[home]`, `[settings]` …). Jangan lompat ke langkah 4 sebelum 1–3 selesai.

---

## 11. Token nyata di repo ini

### 11.1 Tinker (Compose + Material3)

Sumber: `app/src/main/java/com/tinker/app/core/ui/theme/` (`Color.kt`, `Type.kt`, `Shape.kt`, `TinkerTheme.kt`) dan `core/ui/primitives/` (`TCard`, `TButton`, `TChip`).

- Warna: `Paper #FBF8F3` · `Paper2 #F4EEE4` · `Ink #1F2933` · `Accent #E76F51` · `AccentSoft #F4A261` · `Mint #2A9D8F` · `Muted #8C99A6` · `Line #E7E1D8` · `AccentTint #FBE7DF` · error `#B3261E`.
- Tipe: Fraunces (display 32/38, H1 28/34, H2 22/28) · Inter (body 15/22.5, label 15/20, caption 12/16) · JetBrains Mono 13/19.
- Radius: `RadiusButton 14` · `RadiusCard 20` · `RadiusChip 999` · extraSmall 8 · extraLarge 28.
- Spacing: `Spacing.xxs..xl` = 4/8/12/16/24/32.
- Motion: `StandardMs 180` ease-out · `EnterMs 260` cubic-bezier(0.22,1,0.36,1).

Aturan keras Tinker: **jangan hardcode warna/dp di layar**; ubah token di satu tempat.

### 11.2 ExeStart (Views programatik, dark-only)

Sumber: `docs/UI_TOKENS.md`.

- Warna: `surface #0a0c10` · `surface2 #141820` · `border #2a3040` (1px) · `text #e6e9ef` · `muted #8a93a4` · `accent #4ba3a3` (satu-satunya aksen) · `error #d95757` · `success #4ba36c`.
- Tipe: mono; skala 11/12/13/15 px; section header 11px caps + tracking.
- Layout: margin 16 · gutter 16 · touch ≥ 44dp · radius ≤ 4dp · tanpa shadow · tanpa gradient · ikon garis (Lucide-style).
- State: idle · list · empty · config · running/log · toast · modal.

### 11.3 nonkernel-rs (CLI, tanpa GUI)

"Desain" di sini = keterbacaan output:
- Satu pesan per baris; error → penyebab + langkah; sukses → ringkas.
- Warna ANSI hanya untuk status (error/success/warn); jangan untuk dekorasi.
- `--json` / structured output untuk mesin; teks manusia untuk terminal.
- Konsisten: nama field, format tabel, satuan.

---

## 12. Definisi "selesai" untuk pekerjaan UI

- [ ] Token dipakai; tidak ada warna/dp ajaib di layar.
- [ ] Primitive dipakai ulang; tidak ada duplikasi komponen.
- [ ] Hierarki: 1 fokus, 1 primary CTA.
- [ ] State empty/loading/error ada.
- [ ] Checklist §8 lolos.
- [ ] Screenshot sebelum/sesudah dilampirkan di laporan.
