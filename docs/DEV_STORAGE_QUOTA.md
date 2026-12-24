# DEV · STORAGE QUOTA (BH-108)

Fitur pengembang untuk **uji lonjakan storage**: batas total pemakaian penyimpanan
app (1 / 2 / 3 / 4 GiB) yang bisa dimatikan sepenuhnya (OFF). Bila batas terlampaui,
proses exe dihentikan lebih awal dengan breakdown folder di log Running — menggantikan
tebakan "HP penuh" saat eksperimen Wine/Box64.

## Lokasi

- Settings → section **DEVELOPER · STORAGE QUOTA (DEV)** (di atas ABOUT).
- Panel Settings dibungkus `ScrollView`, sehingga section dev **bisa digulir**;
  penambahan fitur dev berikutnya cukup ditumpuk di `ui/StorageQuotaScreen.kt`.

## Kontrol UI

| Kontrol | Fungsi |
|---|---|
| Switch "Batasi total storage app" | ON = guard batas aktif; OFF = perilaku lama tanpa batas dev |
| Chip `OFF` | Matikan quota (preferensi disimpan 0) |
| Chip `1 GB` / `2 GB` / `3 GB` / `4 GB` | Pilih batas GiB (1024³ byte); chip non-OFF pudar saat switch OFF |
| Baris status | `terpakai X MB · batas N GB (… MB) · guard aktif` / `OFF (tanpa batas dev)` |
| Tombol `HITUNG ULANG PEMAKAIAN` | Hitung ulang `filesDir + cacheDir` tanpa membuka ulang Settings |

## Penegakan (3 titik)

1. **Preflight sebelum fork** (`MainActivity.launch`): bila `filesDir + cacheDir`
   sudah ≥ batas → modal "Storage quota · run dibatalkan", proses tidak di-fork.
2. **Pasca-staging aset** (`ensureRuntime`): aset Wine/Box64 ratusan MB disalin
   sebelum exec; cek ulang quota setelah staging → batal fork + prune artefak transient.
3. **Poll guard tiap 1 detik** saat exe berjalan: quota absolut dicek terpisah dari
   guard pertumbuhan +250 MB (BH-59/BH-105); saat trip, breakdown `files/cache/work/prefix`
   dicetak ke log lalu `stopActiveProcess()`.

Pengukuran memakai JNI `directorySizeBytes(path, depth=12)` (BH-37/BH-99); fallback
walk Kotlin bila native bridge tidak ada. Quota menghitung **total app** (termasuk
aset Wine statis), berbeda dari `volatileStorageBytes()` yang hanya pohon volatile.

## Penyimpanan preferensi

- SharedPreferences `dev_storage_quota`, key `quota_gib` (Int; `0` = OFF, `1..4` = GiB).
- Nilai liar (negatif / >4) dinormalisasi OFF oleh `StorageQuotaPolicy.normalize`.

## Kontrak unit test

`app/src/test/java/com/onisonge/exestart/dev/StorageQuotaPolicyTest.kt` (6 test JVM,
tanpa Android): OFF = 0 byte & tak pernah trip; 1..4 × 1 GiB; normalisasi nilai liar;
trip pada `usage >= quota` (tepat batas trip, di bawah tidak); label; daftar chip.

## Batas desain yang sengaja dipilih

- Batas dalam **GiB biner** agar konsisten dengan hitungan MB UI (`1_073_741_824` byte).
- Quota membatasi data app privat, bukan kartu SD/partisi bersama; preflight ruang
  kosong 1 GiB (BH-62) dan guard 512 MB pasca-staging (BH-100) tetap berjalan independen.
- Tidak ada penghapusan otomatis saat trip — proses dihentikan dan breakdown dicetak;
  pembersihan volatile tetap `cleanVolatileRuntime()`/`pruneTransientArtifacts()` yang ada.

## Roadmap fitur dev lanjutan (slot sudah disiapkan)

Section `StorageQuotaScreen` adalah kontainer vertikal; ide berikutnya tinggal tambah
baris/header baru di builder yang sama (mis. toggle DynaCache, level WINEDEBUG,
preset stress-test), tanpa mengubah struktur scroll Settings.
