# VIRTUAL_CONTROLLER — ExeStart rev B

Virtual controller (on-screen touch controls) — **prioritas #1 rev B**. Fondasi
penuh siap untuk Wine (rev C): event gamepad mengalir Kotlin → JNI (Rust) →
antrian native; rev C tinggal menghubungkan drain() ke XInput/DirectInput Wine.

![mockup](img/virtual_controller_mockup.jpg)
*(mockup ilustrasi — render riil di app lebih flat: border 1-2px tanpa glow)*

## 1. Arsitektur

```
Jendela overlay (TYPE_APPLICATION_OVERLAY, API 26+)
├── Knob window (selalu tampil, draggable)
│   VirtualControllerKnobView — CTRL (collapse) · KB · EDIT · EXIT
│   └── EditText tersembunyi ← keyboard sistem (IME) → event TYPE_KEY
└── Controls window (bbox otomatis semua kontrol, FLAG_NOT_TOUCH_MODAL
    → sentuhan di luar box tetap sampai ke app di bawah)
    VirtualControllerOverlayView
    ├── ControllerRenderer (gambar: circle/rrect/arrow/stick + ripple + pressed)
    ├── TouchRouter (logika murni: pointer → event gamepad; testable JVM)
    └── GameControllerBridge (JNI) → gamepad_state.rs (Rust, antrian 256)
```

Aliran event (kontrak rev C):

```
Touch (pointerId, x, y)
  → TouchRouter.onDown/onMove/onUp  [controller/TouchRouter.kt]
  → sink(type, code, value)         [VirtualControllerMapping konvensi]
  → GameControllerBridge.gamepadEvent(type, code, value)  [JNI]
  → GamepadState.event()            [native/rust/src/gamepad_state.rs]
  → antrian (drop-oldest @256)      ← rev C: Wine XInput/DInput membaca drain()
```

## 2. File

| File | Isi |
|---|---|
| `controller/VirtualControllerMapping.kt` | Konstanta XInput/axis/keycode + `describe()` |
| `controller/VirtualControllerLayout.kt` | `ControlSpec`/`ControllerLayout` + `resolve()` + `LayoutJson` (parser JSON sendiri, tanpa org.json) |
| `controller/TouchRouter.kt` | Logika touch murni: hit-test, multi-pointer, stick drag+deadzone, tap-LS/RS |
| `controller/ControllerRenderer.kt` | Gambar kontrol (palet UI_TOKENS, mono, radius ≤4dp) |
| `controller/ControllerPrefs.kt` | Persistensi (preset/opacity/scale/haptics/override JSON/knob) + `PresetCatalog` |
| `controller/GameControllerBridge.kt` | JNI: `gamepadEvent`, `gamepadSnapshot`, `drainGamepadEvents` |
| `controller/VirtualControllerOverlayView.kt` | View kontrol + mode edit (long-press/drag/pinch/SAVE/RESET/CANCEL) |
| `controller/VirtualControllerKnobView.kt` | Knob mini + KB + EXIT + drag posisi |
| `controller/VirtualControllerService.kt` | Service overlay 2 jendela + ACTION_APPLY/EDIT/STOP |
| `ui/ControllerSettingsScreen.kt` | Section Settings (10 entri — lihat §5) |
| `ui/ControllerTestScreen.kt` | Test mode live (pad mini + state + native drain) |
| `assets/controller_presets.json` | Preset Xbox/PS/Switch/Generic |

## 3. Mapping (kontrak rev C — JANGAN berubah tanpa sinkron native)

| Kontrol | type | code | value |
|---|---|---|---|
| A / B / X / Y | 0x03 BUTTON | 0x1000 / 0x2000 / 0x4000 / 0x8000 | 0/1 |
| DPAD U/D/L/R | 0x03 BUTTON | 0x0001 / 0x0002 / 0x0004 / 0x0008 | 0/1 |
| START / SELECT | 0x03 BUTTON | 0x0010 / 0x0020 | 0/1 |
| LS / RS (tap stick) | 0x03 BUTTON | 0x0040 / 0x0080 | 0/1 |
| LB / RB | 0x03 BUTTON | 0x0100 / 0x0200 | 0/1 |
| GUIDE | 0x03 BUTTON | 0x0400 | 0/1 |
| Stick kiri/kanan | 0x02 AXIS | 0 LX · 1 LY · 2 RX · 3 RY | -32768..32767 (deadzone 2600 ≈ 8%) |
| LT / RT | 0x02 AXIS | 4 / 5 | 0..255 |
| Keyboard | 0x01 KEY | Android keycode (W=51, SPACE=62, dst.) | 0/1 |

Preset hanya mengubah **label + posisi** (slot kode tetap — konsisten antar preset:
selatan selalu 0x1000 dst.). Switch: A/B & X/Y tukar label sesuai fisik Nintendo.

## 4. Layout & editor

- Koordinat kontrol = **fraksi layar** (tahan rotasi/resolusi); ukuran dasar dp ×
  sizeFactor × scale global.
- Ukuran dasar: tombol lingkaran 52dp · LB/RB 64×30dp · stick 64dp (thumb 24dp) ·
  d-pad 44dp · aksi 46dp. **Touch target ≥44dp** dijaga `ResolvedControl.hitW/hitH`.
- **Editor**: long-press kontrol → mode edit → drag (pindah), pinch (ukuran
  0.6–1.8×), SAVE (persist JSON per preset: `override_<preset>`), RESET (kembali
  default), CANCEL (buang perubahan). Toolbar edit digambar di atas overlay.
- **Knob** bisa didrag kapan pun; posisi (fraksi layar) tersimpan.
- Preset: Xbox | PS | Switch | Generic | Custom (slot override terpisah).

## 5. Settings (panel Settings → section CONTROLLER)

1. ENABLE VIRTUAL CONTROLLER — toggle service (minta izin overlay bila belum)
2. LAYOUT PRESET — segmented 5 pilihan (langsung apply)
3. OPEN EDITOR — masuk mode edit (service harus jalan)
4. OPACITY — slider 20–100% (default 60, apply saat lepas jari)
5. SIZE SCALE — slider 80–150% (default 100)
6. HAPTIC FEEDBACK — toggle (VibrationEffect, API 26)
7. TEST MODE — panel live (pad mini + drain native)
8. RESET LAYOUT TO DEFAULT
9. EXPORT (file + clipboard/share) / IMPORT (SAF pick JSON) — requestCode 43
10. PHYSICAL GAMEPAD — secondary, disabled note rev C (XInput bridge)

## 6. Keyboard virtual

Tombol KB di knob → window sementara focusable → `InputMethodManager.showSoftInput`
(keyboard sistem — sesuai rekomendasi spec rev B: simple dulu). Tiap keycode
diteruskan ke native (TYPE_KEY) DAN tetap diketik ke EditText. Keyboard mini
overlay QWERTY custom = opsional rev C.

## 7. Test

### Unit test JVM (lulus — 32 test total app)
- `VirtualControllerTest` (13): tombol A press/release via sink (pengganti mock
  MotionEvent: input sintetis down/move/up pada koordinat resolved), trigger
  AXIS 255/0, d-pad, stick drag→AXIS max + kembali 0, deadzone, tap→LS,
  multi-pointer (A + stick serentak), anti-slide antar tombol, aksi KB/EXIT ke
  action-sink (bukan game-sink), cancel, pressedIds, lastEvents log.
- `LayoutSerializationTest` (8): round-trip JSON, JSON rusak → null, field tak
  dikenal ditoleransi, koordinat clamp, resolve ≥44dp, scale memperbesar, file
  preset assets parse (4 preset), fallback tanpa assets.
- `MappingTest` (7): kontrak kode XInput/axis/key + describe().

### Rust (native/rust — 38 test lulus)
- `gamepad_state.rs`: bitmask, clamp axis/trigger, antrian drop-oldest, snapshot.

### Manual di HP (WAJIB — tidak bisa di-automasi; Playwright tidak berlaku Android)
1. Settings → ENABLE → izin overlay → overlay muncul (default Xbox).
2. Tap A → ripple teal + border teal + vibrate (haptic on).
3. Drag stick kiri → Test Mode: LX/LY berubah; lepas → 0.
4. Tap stick → event LS press+release.
5. Long-press A → mode edit → drag → pinch → SAVE → buka ulang → posisi tersimpan.
6. RESET → default kembali.
7. KB → keyboard sistem muncul → ketik → event KEY di Test Mode.
8. CTRL (knob) → collapse → hanya knob; EXIT → overlay hilang.
9. Rotasi landscape: posisi fraksi tetap proporsional.
10. Sentuh area di luar bbox kontrol → sampai ke app di bawah (NOT_TOUCH_MODAL).

Batas jujur: tidak ada emulator di sandbox — checklist di atas dijalankan user;
screenshot riil menyusul dari HP.

## 8. Rev C — integrasi Wine (jembatan)

1. `drainGamepadEvents()` dipanggil thread Wine bridge (rev C) → translasi ke
   XInput (`XINPUT_GAMEPAD_*` sudah kontrak) atau DirectInput `DIJOYSTATE2`
   (lX=AXIS_LX×(65535/2)+…, tombol array).
2. Keyboard event → wine `SendInput`/VK map (keycode Android → VK: tambah tabel
   di native rev C).
3. Gamepad fisik (`InputManager.registerInputDeviceListener` + `InputDevice`
   source GAMEPAD) → pipeline `gamepadEvent` yang sama (secondary rev C).
4. Overlay saat game jalan: Landscape lock + immersive (sudah ada di Config rev B)
   + exit button menghentikan wine (stopPid).
