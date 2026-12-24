# KVM AUDIT — ExeStart (2026-12-25)

Pertanyaan sesi: **cari dan pasang KVM (Kernel-based Virtual Machine) yang paling cocok, atau audit saja bila tidak memungkinkan.**

Kesimpulan singkat: **KVM tidak bisa dijalankan di mesin build ini.** Tidak ada dukungan virtualisasi CPU yang diekspos, tidak ada `/dev/kvm`, dan mesin berupa container. Tidak ada paket KVM fungsional yang bisa "dipakai" di sini; audit di bawah mencatat fakta, batas, dan jalur uji yang tetap valid.

## 1. Fakta mesin (hasil cek langsung)

| Cek | Hasil | Arti |
|---|---|---|
| `uname -a` | Linux 6.6.95.bck.4-rc6-amd64 x86_64 (container sandbox) | Kernel container, bukan bare metal |
| `systemd-detect-virt` | `container-other` | Tidak ada akses ke hypervisor host |
| CPU model | Intel Xeon Platinum 8457C | Secara fisik mendukung VT-x, tetapi flag tidak diekspos ke tamu |
| `grep -cE 'vmx\|svm' /proc/cpuinfo` | `0` | Tanpa VT-x (Intel) / AMD-V (AMD) → KVM tak punya akses mode non-root |
| `/dev/kvm` | Tidak ada (`No such file or directory`) | Device node KVM tidak dibuat kernel |
| modul `kvm` / `kvm_intel` / `kvm_amd` | Tidak ter-load; `modprobe` tidak tersedia di container | `CONFIG_KVM` + izin device tidak bisa diaktifkan dari dalam |
| grup `kvm` | Tidak ada (`id kvm` gagal) | Tidak ada user group KVM |
| `qemu-kvm` (apt) | Candidate: **none** | Paket accelerator KVM tidak tersedia di sumber apt mesin ini |
| `qemu-system-x86` / `qemu-system-arm` | Candidate `1:6.2+dfsg-2ubuntu6.32` (userspace saja) | Hanya TCG emulasi perangkat lunak; tetap butuh `/dev/kvm` untuk akselerasi |
| `libvirt-daemon-system` | Candidate `8.0.0-1ubuntu7.21` | Daemon manajemen VM tak berguna tanpa device KVM |
| RAM / disk | 3.9 GiB · overlay 9.8 GiB (root); `/home/user` 10 TiB | TCG Android x86 berat (± butuh SDK image + RAM 2–4 GB) dan tetap tanpa percepatan |

## 2. Mengapa KVM tidak terpasang/dijalankan di sini

1. **Nested virtualization mati di container.** KVM butuh ring-0 CPU virtualization (`vmx`/`svm`); sandbox hanya mengekspos CPU tanpa flag tersebut dan memblokir `modprobe`.
2. **Tidak ada device node.** Bahkan memasang paket userspace (`qemu-system-*`) tidak menciptakan `/dev/kvm`; tanpa itu QEMU hanya jatuh ke TCG (emulasi murni, puluhan kali lebih lambat, tidak cocok untuk image Android).
3. **`qemu-kvm` candidate kosong** di apt mesin; `qemu-system-x86` yang ada bukan accelerator KVM.
4. Memasang libvirt/qemu userspace di sini **tidak menambah kemampuan uji ExeStart** (APK arm64; emulator Android x86 butuh KVM untuk wajar, dan emulator arm64 di host x86 tetap TCG/sangat lambat).

## 3. Kaitan dengan ExeStart (apakah app butuh KVM?)

- **Di HP fisik (arm64 Android 8+): tidak butuh KVM sama sekali.** Jalur utama: Box64 (`libbox64.so`) untuk PE x86/x86_64 + Wine/Hangover eksperimental untuk loader; keduanya proses userspace di dalam bionic. Sideload APK lalu uji sesuai checklist `HANDOFF.md`.
- **Build APK (CI maupun lokal): tidak butuh KVM.** `assembleDebug` hanya butuh JDK + Android SDK; Rust `.so` dibangun dengan NDK clang, bukan emulator.
- **KVM hanya relevan untuk menjalankan Android Emulator di PC** guna menggantikan HP fisik, dan itu bukan kebutuhan fungsional aplikasi.

## 4. Jalur uji yang direkomendasikan

### A. Utama — HP arm64 fisik (tanpa KVM)
1. Unduh artifact `exestart-debug-apk-*` dari Actions (atau APK lokal `app/build/outputs/apk/debug/app-debug.apk`).
2. Sideload di HP Android 8+ (arm64), izinkan unknown sources.
3. Import `tests/fixtures/exe/hello.exe` → Run → Start; amati log Box64/Wine dan breakdown guard storage.

### B. Alternatif — PC/VM dengan KVM untuk Android Emulator
Syarat minimum di mesin tujuan:
- CPU dengan VT-x/AMD-V aktif di BIOS/UEFI;
- `egrep -c '(vmx|svm)' /proc/cpuinfo` > `0`;
- `/dev/kvm` ada; `sudo modprobe kvm_intel` (Intel) atau `kvm_amd` (AMD) sukses;
- user masuk grup `kvm`;
- SDK: `sdkmanager "system-images;android-35;google_apis;arm64-v8a"` (atau x86_64 bila CPU x86) + emulator.

Verifikasi cepat:
```bash
egrep -c '(vmx|svm)' /proc/cpuinfo        # > 0
ls -l /dev/kvm                            # ada, grup kvm
sudo apt-get install -y qemu-kvm libvirt-daemon-system
```
Di cloud: pilih instance dengan **nested virtualization enabled** (instance type yang mengizinkan `/dev/kvm`); container sandbox seperti sesi ini tidak memenuhi syarat.

### C. TCG (bukan rekomendasi)
`qemu-system-x86` tanpa KVM hanya TCG; untuk image Android tidak praktis (boot ber menit-menit, sangat lambat). Dipakai hanya uji arsitektur Linux x86 ringan, bukan pengganti HP/emulator KVM.

## 5. Rekaman keputusan sesi

- Tidak ada paket KVM fungsional yang diunduh/dipasang di mesin ini (tidak ada candidate `qemu-kvm`, dan device node mustahil dibuat).
- Gate lokal tetap dijalankan tanpa emulator: `cargo test`, `test_pe_compat.py`, `:app:testDebugUnitTest`, `:app:assembleDebug`.
- Buka pekerjaan: uji runtime Box64/Wine tetap menunggu HP arm64 (lihat `HANDOFF.md` checklist perangkat); KVM bukan blocker untuk langkah itu.
