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

## 6. Audit saran pengguna: `krunbox` (teismar/krunbox)

Repo: `https://github.com/teismar/krunbox` (Python 3.10+, Apache-2.0, rilis awal 2026-11, 1 bintang).

| Aspek | Fakta |
|---|---|
| Fungsi sebenarnya | Sandbox **microVM Linux** untuk AI agent/skrip tidak tepercaya: Podman + `crun-krun`/`libkrun` + egress firewall (nftables/pasta) + snapshot/diff + console GTK4/Libadwaita |
| Dependency KVM | Wajib `/dev/kvm` terbaca/terpakai user; `krunbox doctor` mengeceknya lebih dulu; engine `crun-krun` butuh kernel KVM |
| Dependency lain | `podman`, `crun-krun`, `passt`, desktop GTK4/Libadwaita (mode `krunbox ui`), instalasi via `pipx install .` |
| Bukan emulator Android/Windows | Image yang tersedia: Debian Bookworm + Node/Python/Reversing; tidak ada image Android arm64/x86 dan tidak menjalankan PE `.exe` lewat Wine/Box64 |

### Kesesuaian dengan ExeStart (mesin sesi ini)

| Prasyarat krunbox | Status mesin ini |
|---|---|
| `/dev/kvm` rw | Tidak ada device; CPU tanpa `vmx/svm` → gagal `doctor` |
| `podman` | Tidak terpasang (dan container tak punya socket/privileged mount) |
| `crun-krun` / `libkrun` | Tidak terpasang; butuh KVM untuk boot microVM |
| `passt` | Tidak terpasang |
| GTK4 display | Headless sandbox tanpa server X/Wayland → `krunbox ui` tak bisa dirender |
| Sumber daya | 2 vCPU · 3.9 GiB RAM; microVM plus image Debian berat kurang ideal |

Kesimpulan audit: **krunbox layak dipakai di PC Linux fisik ber-VT-x/AMD-V untuk mengisolasi sesi agent, tetapi tidak berguna untuk menguji ExeStart di sini** — ia tidak menjalankan APK Android maupun runtime Wine/Box64 arm64. Tidak dipasang pada sesi ini karena semua prasyarat inti (KVM) mustahil dipenuhi; memasang CLI Python saja tanpa KVM hanya menghasilkan `doctor` gagal tanpa jalur uji.

Bila di PC yang memenuhi syarat: `sudo apt install podman crun passt` (atau paket distro setara), `pipx install git+https://github.com/teismar/krunbox`, lalu `krunbox doctor`. Pengujian ExeStart tetap lewat HP arm64 atau emulator Android KVM (§4.B), bukan krunbox.

## 7. Smoke `hello.exe` di host (tanpa KVM; bukan bukti perangkat)

Pesan host wine64 6.0.3 dipasang untuk mengulang kontrak fixture (sesuai `docs/HELLO_EXE_SMOKE.md`):

```
WINEDEBUG=-all WINEDLLOVERRIDES="mscoree,mshtml=" WINEPREFIX=$HOME/wine-smoke WINEARCH=win64 \
/usr/lib/wine/wine64 tests/fixtures/exe/hello.exe
# Hello from Win32!
# argv[0]: Z:\...\tests\fixtures\exe\hello.exe
# rc=0
```

- `hello.exe` (PE32+ x86-64 console) → output `Hello from Win32!` + `argv[0]`, **exit 0**.
- `hello32.exe` (PE32 i386) → **exit 123** (paket `wine64` host tanpa dukungan 32-bit; sesuai catatan lama).
- Catatan jujur: ini Wine **x86_64 Linux host**, bukan Wine/Box64 **AArch64 bionic di APK**; tidak membuktikan jalur perangkat. Nilainya hanya regresi kontrak PE fixture.

## 8. Audit statis APK `with-wine` (unduh artifact CI terbaru)

Artifact `exestart-debug-apk-with-wine` (ID `17774980910`, run `51599266555` @ `710d531`, zip 357 MB) diunduh; isi `app-debug.apk` 383.284.815 byte. Eksekusi tetap mustahil di x86_64 container tanpa Android runtime dan tanpa KVM, sehingga audit di level isi/biner:

| Entri | Ukuran | Identitas `file` |
|---|---|---|
| `lib/arm64-v8a/libbox64.so` | 20.087.928 B | ELF 64-bit LSB PIE, **ARM aarch64**, interpreter `/system/bin/linker64` |
| `lib/arm64-v8a/libwine64.so` | 20.384 B | ELF 64-bit LSB PIE, ARM aarch64, bionic |
| `lib/arm64-v8a/libwineserver.so` | 824.296 B | ELF 64-bit LSB PIE, ARM aarch64, bionic |
| `lib/arm64-v8a/libexestart_jni.so` | 491.960 B | ELF 64-bit LSB shared object, ARM aarch64, stripped |
| `assets/wine/aarch64-unix/ntdll.so` | 580.232 B | ELF 64-bit LSB shared object, ARM aarch64, not stripped |
| `assets/wine/TIER.txt` | 7 B | isi: `loader` |
| aset `assets/wine/**` | — | **1.409 entri** Wine; total 2.306 file dalam APK |

Catatan eksekusi: seluruh native lib adalah **AArch64 bionic** (`/system/bin/linker64`); host ini x86_64 dan tidak menyediakan linker bionic Android. Tidak ada `qemu-user-aarch64` yang bisa menjalankan bionic ELF secara wajar, dan Box64 menerjemahkan x86→ARM, bukan sebaliknya. APK juga butuh framework Android (Activity/SharedPreferences/JNI) yang hanya ada di emulator (butuh KVM, §2) atau HP fisik. Jalur uji tetap: sideload di HP arm64 Android 8+.

Regresi PE di host (§7) membuktikan fixture `hello.exe` valid dan keluar `Hello from Win32!` rc=0, tetapi bukan bukti `libbox64.so`/`libwine64.so` di perangkat.

## 9. Audit saran kedua: TakoVM (`Tako-Research/TakoVM`)

| Aspek | Fakta hasil coba |
|---|---|
| Fungsi sebenarnya | PyPI `tako-vm` 0.3.1: filesystem aman + antrian eksekusi **kode Python** untuk AI agent; history, retry, idempotency, replays; isolasi tiap job lewat **Docker container** (seccomp), opsional gVisor. Bukan hypervisor KVM, bukan emulator Android/PE/Wine. |
| Prasyarat resmi | Docker daemon + Python 3.10+ (`tako-vm setup` menarik executor image Docker lalu menjalankan server di `localhost:8000`). |
| Upaya di mesin ini | `pip install --user "tako-vm[server]"` → CLI terpasang (`tako-vm 0.3.1`). `tako-vm setup` → `Error: Docker is not installed. Install Docker: https://docs.docker.com/get-docker/`; `tako-vm status` → `Cannot connect to http://localhost:8000`. |
| Status mesin | `docker`/`podman` tidak ada; `/var/run/docker.sock` tidak ada; container tanpa privilege/cgroup yang dibutuhkan dockerd; tetap tanpa `/dev/kvm`. |

Kesimpulan: TakoVM tidak dapat dipakai dan tidak relevan untuk menjalankan ExeStart (tidak ada image Android arm64 dan tidak menjalankan PE `.exe`). Tidak dilanjutkan ke pemasangan Docker (mustahil di sandbox ini dan tidak mengubah jalur uji aplikasi).

## 10. Audit saran ketiga: OpenShell (`ai-openshell/openshell`, NVIDIA)

| Aspek | Fakta hasil coba |
|---|---|
| Fungsi sebenarnya | Runtime sandbox untuk agent otonom: gateway + sandbox + policy engine (jaringan/berkas/proses, egress allowlist); bukan emulator aplikasi. |
| Prasyarat resmi | Linux, macOS Apple Silicon, atau Windows WSL2 **plus Docker, Podman, atau host virtualization**; microVM butuh KVM. |
| Upaya di mesin ini | `install.sh` v0.1.14 → `error: v0.1.14 publishes no Debian package for amd64; deb and rpm packages are no longer published`; bahkan bila CLI terpasang, tidak ada Docker/Podman dan tidak ada `/dev/kvm` untuk gateway/sandbox. |
| Kesesuaian ExeStart | Tidak ada jalur untuk APK Android atau Wine/Box64 arm64; berguna untuk mengisolasi sesi agent di desktop Linux ber-KVM/Podman, bukan untuk QA aplikasi ini. |

Kesimpulan: kedua saran (TakoVM, OpenShell) gagal pada prasyarat container runtime/KVM yang sama dengan §1–§2; pekerjaan dilanjutkan pada jalur yang memang bisa dijalankan di mesin ini (build, test, fitur, audit statis).

## 11. Ringkas keputusan uji VM sesi ini

| Kandidat | Butuh | Hasil di sandbox |
|---|---|---|
| KVM/QEMU accelerator | `/dev/kvm` + flag `vmx/svm` | Gagal (§1–§2) |
| `qemu-kvm` apt | package + device KVM | Candidate none; device mustahil (§2) |
| krunbox | `/dev/kvm`, podman, crun-krun, passt, GTK4 | Gagal semua inti (§6) |
| TakoVM | Docker daemon + Python 3.10+ | CLI terpasang; `setup` gagal: Docker absent (§9) |
| OpenShell | Docker/Podman/host virt; package rilis terbaru | Installer gagal amd64 + runtime absent (§10) |
| Jalur valid tetap | HP arm64 Android 8+ (sideload APK), atau PC ber-KVM untuk emulator Android | Sesuai §4 |

## 12. Audit keempat: `unkernel-rs` (`NJannasch/unkernel-rs`)

| Aspek | Fakta hasil coba |
|---|---|
| Fungsi sebenarnya | Host Rust + Wasmtime untuk kernel Linux 7.x yang dikompilasi ke WebAssembly; microVM tanpa Docker/KVM/Node; guest userspace **aarch64 via emulasi Cranelift JIT**; citra Alpine/Debian arm64; fokus script agent/MCP, bukan emulator OS lengkap. |
| Distribusi | PyPI wheel `unkernel-rs` 0.15.0 terpasang, tetapi hanya entry point `unkernel-mcp` (stdio MCP server) + `_native.abi3.so`; CLI `unkernel-rs exec` adalah binari Cargo (`cargo install unkernel-rs`). |
| Kelemahan untuk ExeStart | Guest = Linux arm teremulasi di dalam Wasm; tidak ada bionic Android, tidak ada Wine/x86 PE loader, Box64 justru penerjemah x86→ARM dan tidak berperan di sini; CPU-bound (termasuk Wine) jauh lebih lambat dari native. README sendiri menyarankan `/dev/kvm` microVM untuk beban berat. |
| Status mesin | Tidak butuh `/dev/kvm` (nilai plus dibanding sebelumnya), tapi tetap tidak menyediakan jalur eksekusi APK/PE; instalasi CLI penuh (wasmtime) tidak mengubah kesimpulan uji aplikasi ini. |

Kesimpulan: unkernel-rs berguna untuk sandbox skrip Linux ringan (zera~51 MiB, boot cepat),
bukan untuk QA ExeStart. Jalur uji tetap HP arm64 fisik atau emulator Android ber-KVM (§4.B).
