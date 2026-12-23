//! Batas FFI — semua ekspor JNI. Aturan rev B:
//! - signature backward-compat dengan rev A C (Kotlin TIDAK berubah)
//! - catch_unwind di setiap batas (panic Rust tidak boleh crash VM)
//! - zero-copy: slice langsung dari GetArrayElements (NoCopyBack = JNI_ABORT)

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::atomic::{AtomicI32, Ordering};
use std::sync::{Mutex, OnceLock};

use jni::objects::{JByteArray, JClass, JObjectArray, JString, JValue};
use jni::sys::{jboolean, jint, jintArray, jlong, jlongArray, jobject, jobjectArray};
use jni::JNIEnv;

use crate::gamepad_state::GamepadState;
use crate::mem_trainer::{MemTrainer, NarrowMode};
use crate::pe_validator;
use crate::state::{StateMachine, AppEvent};

// ---------------- gamepad global state ----------------

static GAMEPAD: OnceLock<Mutex<GamepadState>> = OnceLock::new();
static STATE_MACHINE: OnceLock<Mutex<StateMachine>> = OnceLock::new();
static TRAINER: OnceLock<Mutex<MemTrainer>> = OnceLock::new();
static ACTIVE_CHILD_PID: AtomicI32 = AtomicI32::new(0);

fn trainer() -> &'static Mutex<MemTrainer> {
    TRAINER.get_or_init(|| Mutex::new(MemTrainer::default()))
}

fn gamepad() -> &'static Mutex<GamepadState> {
    GAMEPAD.get_or_init(|| Mutex::new(GamepadState::default()))
}

fn state_machine() -> &'static Mutex<StateMachine> {
    STATE_MACHINE.get_or_init(|| Mutex::new(StateMachine::default()))
}

fn lock_ok<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

// ---------------- PeValidator.validate (kontrak rev A) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_PeValidator_validate(
    mut env: JNIEnv,
    _class: JClass,
    data: JByteArray,
) -> jobject {
    catch_unwind(AssertUnwindSafe(|| validate_impl(&mut env, &data)))
        .unwrap_or(std::ptr::null_mut())
}

fn validate_impl(env: &mut JNIEnv, data: &JByteArray) -> jobject {
    let len = match env.get_array_length(data) { Ok(l) => l as usize, Err(_) => return std::ptr::null_mut() };
    let info = match read_bytes(env, data) {
        Some(bytes) => match pe_validator::parse(&bytes) {
            Ok(info) => info,
            Err(_) => return std::ptr::null_mut(), // rev A: null untuk rusak/<64
        },
        None => return std::ptr::null_mut(),
    };
    let _ = len;
    let valid = info.valid;
    let machine = info.machine as i32;
    let subsystem = info.subsystem as i32;
    let size = info.size as i32;
    let obj = env.new_object(
        "com/onisonge/exestart/PeValidator$Result",
        "(ZIII)V",
        &[
            JValue::Bool(valid as u8),
            JValue::Int(machine),
            JValue::Int(subsystem),
            JValue::Int(size),
        ],
    );
    match obj {
        Ok(o) => o.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

// ---------------- PeValidatorExt.validateExt (rev B) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_PeValidatorExt_validateExtNative(
    mut env: JNIEnv,
    _class: JClass,
    data: JByteArray,
) -> jobject {
    catch_unwind(AssertUnwindSafe(|| validate_ext_impl(&mut env, &data)))
        .unwrap_or(std::ptr::null_mut())
}

fn validate_ext_impl(env: &mut JNIEnv, data: &JByteArray) -> jobject {
    let bytes = match read_bytes(env, data) {
        Some(b) => b,
        None => return std::ptr::null_mut(),
    };
    // Kontrak ext: file rusak pun tetap kembalikan Result valid=false bila ≥64 byte
    let info = match pe_validator::parse(&bytes) {
        Ok(i) => i,
        Err(_e) => pe_validator::PeInfo {
            valid: false, machine: 0, subsystem: 0, size: bytes.len(),
            is64bit: false, is_dll: false, has_clr: false,
            has_anti_cheat: false, is_console: false, is_gui: false,
        },
    };
    let obj = env.new_object(
        "com/onisonge/exestart/PeValidatorExt$ExtResult",
        "(ZIIIZZZZZZ)V",
        &[
            JValue::Bool(info.valid as u8),
            JValue::Int(info.machine as i32),
            JValue::Int(info.subsystem as i32),
            JValue::Int(info.size as i32),
            JValue::Bool(info.is64bit as u8),
            JValue::Bool(info.is_dll as u8),
            JValue::Bool(info.has_clr as u8),
            JValue::Bool(info.has_anti_cheat as u8),
            JValue::Bool(info.is_console as u8),
            JValue::Bool(info.is_gui as u8),
        ],
    );
    match obj {
        Ok(o) => o.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn read_bytes<'local>(env: &mut JNIEnv, data: &JByteArray<'local>) -> Option<Vec<u8>> {
    let len = env.get_array_length(data).ok()? as usize;
    // SAFETY: elems dipin selama scope; baca-only; release NoCopyBack (JNI_ABORT).
    let elems = unsafe { env.get_array_elements(data, jni::objects::ReleaseMode::NoCopyBack).ok()? };
    let slice: &[u8] = unsafe { std::slice::from_raw_parts(elems.as_ptr() as *const u8, len) };
    Some(slice.to_vec()) // batas JNI: perlu owned agar guard release aman
}

// ---------------- ExeStartJni.execWine / stopPid (kontrak rev A) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_execWine(
    mut env: JNIEnv,
    _class: JClass,
    wine_path: JString,
    exe_path: JString,
    args: jobjectArray,
    prefix: JString,
    work_dir: JString,
    stdout_fd: jint,
    stderr_fd: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        exec_wine_impl(&mut env, ExecArgs { wine_path, exe_path, args, prefix, work_dir, stdout_fd, stderr_fd })
    }))
    .unwrap_or(-1)
}

struct ExecArgs<'local> {
    wine_path: JString<'local>,
    exe_path: JString<'local>,
    args: jobjectArray,
    prefix: JString<'local>,
    work_dir: JString<'local>,
    stdout_fd: jint,
    stderr_fd: jint,
}

fn exec_wine_impl(env: &mut JNIEnv, a: ExecArgs<'_>) -> jint {
    let ExecArgs { wine_path, exe_path, args, prefix, work_dir, stdout_fd, stderr_fd } = a;
    use std::ffi::CString;
    use std::os::raw::c_char;

    let wine = jstring_to_string(env, &wine_path);
    if wine.is_empty() || !std::path::Path::new(&wine).exists() {
        return 127;
    }
    let exe = jstring_to_string(env, &exe_path);
    let prefix = jstring_to_string(env, &prefix);
    let workdir = if work_dir.is_null() { None } else { Some(jstring_to_string(env, &work_dir)) };

    let args_arr = unsafe { JObjectArray::from_raw(args) };
    let argc = env.get_array_length(&args_arr).unwrap_or(0);
    let mut arg_strings: Vec<CString> = Vec::with_capacity(argc as usize + 2);
    arg_strings.push(CString::new(wine.clone()).unwrap_or_default());
    arg_strings.push(CString::new(exe).unwrap_or_default());
    for i in 0..argc {
        let obj = env.get_object_array_element(&args_arr, i).ok();
        if let Some(o) = obj {
            let s = jstring_to_string(env, &JString::from(o));
            arg_strings.push(CString::new(s).unwrap_or_default());
        }
    }
    let wine_c = CString::new(wine).unwrap_or_default();
    let prefix_c = CString::new(prefix).unwrap_or_default();
    let workdir_c = workdir.as_ref().and_then(|s| CString::new(s.clone()).ok());

    let mut argv: Vec<*const c_char> = arg_strings.iter().map(|s| s.as_ptr()).collect();
    argv.push(std::ptr::null());

    // Bangun envp SEBELUM fork() agar child hanya memanggil fungsi async-signal-safe (tanpa setenv).
    let prefix_str = prefix_c.to_string_lossy().into_owned();
    let wine_dir = std::path::Path::new(wine_c.to_string_lossy().as_ref())
        .parent()
        .map(|p| p.to_string_lossy().into_owned());
    let fallback_tmp = format!("{prefix_str}/drive_c/windows/temp");
    let has_tmpdir = std::env::var_os("TMPDIR").is_some();
    let has_home = std::env::var_os("HOME").is_some();
    let prev_ld = std::env::var("LD_LIBRARY_PATH").unwrap_or_default();

    let mut env_strings: Vec<CString> = std::env::vars()
        .filter(|(k, _)| {
            k != "WINEPREFIX"
                && k != "WINEDEBUG"
                && k != "WINEESYNC"
                && k != "WINEFSYNC"
                && k != "WINEDLLOVERRIDES"
                && k != "LD_LIBRARY_PATH"
        })
        .filter_map(|(k, v)| CString::new(format!("{k}={v}")).ok())
        .collect();
    if let Ok(s) = CString::new(format!("WINEPREFIX={prefix_str}")) {
        env_strings.push(s);
    }
    if let Ok(s) = CString::new("WINEDEBUG=-all") {
        env_strings.push(s);
    }
    // Android 8: hindari futex2/eventfd esync/fsync & menu builder hang
    if let Ok(s) = CString::new("WINEESYNC=0") { env_strings.push(s); }
    if let Ok(s) = CString::new("WINEFSYNC=0") { env_strings.push(s); }
    if let Ok(s) = CString::new("WINEDLLOVERRIDES=winemenubuilder.exe=d") { env_strings.push(s); }
    if !has_tmpdir {
        if let Ok(s) = CString::new(format!("TMPDIR={fallback_tmp}")) { env_strings.push(s); }
    }
    if !has_home {
        if let Ok(s) = CString::new(format!("HOME={prefix_str}")) { env_strings.push(s); }
    }
    // BH-33: kandidat tata letak runtime di filesDir/wine. Loader Wine mencari
    // ntdll.so di beberapa pola (bin, loader, dlls/ntdll, lib/wine/<arch>);
    // APK aset hanya diekstrak di filesDir, jadi LD_LIBRARY_PATH + WINEDLLPATH
    // harus mencakup seluruh pola tersebut, bukan hanya folder binary loader.
    let mut rt_paths: Vec<String> = Vec::new();
    if let Some(ref wd) = wine_dir {
        rt_paths.push(wd.clone());
        for rel in ["lib/wine/aarch64-unix", "lib/wine/aarch64-windows",
                    "../bin", "../loader", "../dlls/ntdll"] {
            let cand = std::path::Path::new(wd).join(rel);
            if cand.exists() {
                rt_paths.push(cand.to_string_lossy().into_owned());
            }
        }
    }
    if !prefix_str.is_empty() {
        for rel in [
            "wine",
            "wine/bin",
            "wine/loader",
            "wine/dlls/ntdll",
            "wine/aarch64-unix",
            "wine/aarch64-windows",
            "wine/lib/wine/aarch64-unix",
            "wine/lib/wine/aarch64-windows",
        ] {
            let cand = std::path::Path::new(&prefix_str).join("..").join(rel);
            if cand.exists() {
                rt_paths.push(cand.to_string_lossy().into_owned());
            }
        }
    }
    let mut seen: std::collections::BTreeSet<String> = std::collections::BTreeSet::new();
    rt_paths.retain(|p| seen.insert(p.clone()));

    let mut ld_parts = rt_paths.clone();
    if !prev_ld.is_empty() {
        ld_parts.push(prev_ld.clone());
    }
    let ld_val = ld_parts.join(":");
    if !ld_val.is_empty() {
        if let Ok(s) = CString::new(format!("LD_LIBRARY_PATH={ld_val}")) { env_strings.push(s); }
    }
    // Wiring runtime Wine (BH-22/BH-32/BH-33): wineserver berdampingan dengan loader
    // atau di filesDir/wine/bin; WINEDLLPATH mencakup semua pola arsitektur.
    if let Some(ref wd) = wine_dir {
        let ws = std::path::Path::new(wd).join("libwineserver.so");
        if ws.exists() && std::env::var_os("WINESERVER").is_none() {
            if let Ok(s) = CString::new(format!("WINESERVER={}", ws.to_string_lossy())) {
                env_strings.push(s);
            }
        }
    }
    if std::env::var_os("WINESERVER").is_none() && !prefix_str.is_empty() {
        for rel in ["wine/bin/wineserver", "wine/libwineserver.so",
                    "wine/aarch64-unix/libwineserver.so"] {
            let cand = std::path::Path::new(&prefix_str).join("..").join(rel);
            if cand.exists() {
                if let Ok(s) = CString::new(format!("WINESERVER={}", cand.to_string_lossy())) {
                    env_strings.push(s);
                }
                break;
            }
        }
    }
    if std::env::var_os("WINEDLLPATH").is_none() && !rt_paths.is_empty() {
        let merged = rt_paths.join(":");
        if let Ok(s) = CString::new(format!("WINEDLLPATH={merged}")) {
            env_strings.push(s);
        }
    }
    let mut envp: Vec<*const c_char> = env_strings.iter().map(|s| s.as_ptr()).collect();
    envp.push(std::ptr::null());

    let pid = unsafe { libc::fork() };
    if pid == 0 {
        // child — murni async-signal-safe (setpgid, chdir, dup2, execve, _exit)
        unsafe {
            // Process group terpisah supaya SIGTERM/SIGKILL ikut mematikan wineserver & child .exe
            libc::setpgid(0, 0);
            if let Some(wd) = &workdir_c {
                libc::chdir(wd.as_ptr());
            }
            if stdout_fd >= 0 && stderr_fd == libc::STDOUT_FILENO {
                // Hindari menimpa stderr_fd saat dup2 stdout_fd
                let saved_err = libc::dup(stderr_fd);
                if stdout_fd != libc::STDOUT_FILENO {
                    libc::dup2(stdout_fd, libc::STDOUT_FILENO);
                }
                if saved_err >= 0 {
                    libc::dup2(saved_err, libc::STDERR_FILENO);
                    libc::close(saved_err);
                }
            } else {
                if stdout_fd >= 0 && stdout_fd != libc::STDOUT_FILENO {
                    libc::dup2(stdout_fd, libc::STDOUT_FILENO);
                }
                if stderr_fd >= 0 && stderr_fd != libc::STDERR_FILENO {
                    libc::dup2(stderr_fd, libc::STDERR_FILENO);
                }
            }
            libc::execve(wine_c.as_ptr(), argv.as_ptr(), envp.as_ptr());
            libc::_exit(127);
        }
    }
    if pid < 0 {
        return -1;
    }
    ACTIVE_CHILD_PID.store(pid, Ordering::SeqCst);
    let mut status: i32 = 0;
    loop {
        let waited = unsafe { libc::waitpid(pid, &mut status, 0) };
        if waited >= 0 {
            break;
        }
        if std::io::Error::last_os_error().raw_os_error() != Some(libc::EINTR) {
            break;
        }
    }
    ACTIVE_CHILD_PID.store(0, Ordering::SeqCst);
    if libc::WIFEXITED(status) {
        return libc::WEXITSTATUS(status);
    }
    if libc::WIFSIGNALED(status) {
        return 128 + libc::WTERMSIG(status);
    }
    -2
}

fn jstring_to_string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s)
        .map(|j| j.to_string_lossy().into_owned())
        .unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_directorySizeBytes(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    max_depth: jint,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        let root = jstring_to_string(&mut env, &path);
        directory_size_bytes(&root, max_depth.max(0) as u32)
    }))
    .unwrap_or(-1)
}

fn directory_size_bytes(root: &str, max_depth: u32) -> i64 {
    let mut total: i64 = 0;
    let mut stack: Vec<(std::path::PathBuf, u32)> = vec![(std::path::PathBuf::from(root), 0)];
    while let Some((dir, depth)) = stack.pop() {
        if depth > max_depth {
            continue;
        }
        let entries = match std::fs::read_dir(dir) {
            Ok(entries) => entries,
            Err(_) => continue,
        };
        for entry in entries.flatten() {
            let file_type = match entry.file_type() {
                Ok(ft) => ft,
                Err(_) => continue,
            };
            if file_type.is_dir() {
                if depth < max_depth {
                    stack.push((entry.path(), depth + 1));
                }
            } else if file_type.is_file() {
                total += entry.metadata().map(|m| m.len() as i64).unwrap_or(0);
            }
            // Symlink dilewati: mencegah loop dan double-count prefix Wine.
        }
    }
    total
}

fn terminate_pid_group(pid: i32, sig: i32) -> i32 {
    if pid <= 0 {
        return -1;
    }
    let rc_grp = unsafe { libc::kill(-pid, sig) };
    if rc_grp == 0 {
        return 0;
    }
    unsafe { libc::kill(pid, sig) }
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_activePid(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    ACTIVE_CHILD_PID.load(Ordering::SeqCst)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_stopActive(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let pid = ACTIVE_CHILD_PID.load(Ordering::SeqCst);
        if pid <= 0 {
            return 0;
        }
        let rc = terminate_pid_group(pid, libc::SIGTERM);
        // Tunggu hingga 1 detik; jika masih hidup kirim SIGKILL ke seluruh process group
        for _ in 0..10 {
            let alive = unsafe { libc::kill(-pid, 0) == 0 || libc::kill(pid, 0) == 0 };
            if !alive {
                ACTIVE_CHILD_PID.store(0, Ordering::SeqCst);
                return 0;
            }
            std::thread::sleep(std::time::Duration::from_millis(100));
        }
        let killed = terminate_pid_group(pid, libc::SIGKILL);
        ACTIVE_CHILD_PID.store(0, Ordering::SeqCst);
        if killed == 0 || rc == 0 { 0 } else { -1 }
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_stopPid(
    _env: JNIEnv,
    _class: JClass,
    pid: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let rc = terminate_pid_group(pid, libc::SIGTERM);
        if rc == 0 { 0 } else { -1 }
    }))
    .unwrap_or(-1)
}

// ---------------- GameControllerBridge (rev B) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_controller_GameControllerBridge_gamepadEvent(
    _env: JNIEnv,
    _class: JClass,
    etype: jint,
    code: jint,
    value: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let mut g = lock_ok(gamepad());
        g.event(etype as u8, code, value) as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_controller_GameControllerBridge_gamepadSnapshot(
    env: JNIEnv,
    _class: JClass,
) -> jintArray {
    // return IntArray (bukan jobjectArray) — signature JNI tetap jintArray
    catch_unwind(AssertUnwindSafe(|| {
        let snap: [i32; 8] = lock_ok(gamepad()).snapshot();
        let arr = match env.new_int_array(8) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        if env.set_int_array_region(&arr, 0, &snap).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_controller_GameControllerBridge_drainGamepadEvents(
    env: JNIEnv,
    _class: JClass,
) -> jintArray {
    catch_unwind(AssertUnwindSafe(|| {
        let drained = lock_ok(gamepad()).drain();
        let n = drained.len() * 3;
        let arr = match env.new_int_array(n as i32) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        let mut buf = Vec::with_capacity(n);
        for (t, c, v) in drained {
            buf.push(t as i32); buf.push(c); buf.push(v);
        }
        if env.set_int_array_region(&arr, 0, &buf).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    }))
    .unwrap_or(std::ptr::null_mut())
}

// ---------------- state machine exports (rev B, opsional dari Kotlin) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_ExeStartJni_stateTransition(
    _env: JNIEnv,
    _class: JClass,
    event: jint,
    code: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let ev = match event {
            0 => AppEvent::ImportOk,
            1 => AppEvent::ValidateFail,
            2 => AppEvent::Start,
            3 => AppEvent::ExitCode(code),
            4 => AppEvent::Stop,
            5 => AppEvent::Reset,
            _ => return -1,
        };
        let mut sm = lock_ok(state_machine());
        match sm.transition(ev) {
            Ok(s) => s.code(),
            Err(_) => -1,
        }
    }))
    .unwrap_or(-1)
}

// kontrak dokumentasi: event key 0x01 = gamepad_state::EVENT_KEY (dipakai rev C)

// ---------------- GameTrainerBridge (offline single-player cheat mode) ----------------

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerAttach(
    _env: JNIEnv,
    _class: JClass,
    pid: jint,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let ok = lock_ok(trainer()).attach(pid).is_ok();
        ok as jboolean
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerScanExactI32(
    _env: JNIEnv,
    _class: JClass,
    value: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).scan_exact_i32(value).map(|n| n as jint).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerNarrowI32(
    _env: JNIEnv,
    _class: JClass,
    mode: jint,
    value: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let m = match NarrowMode::from_i32(mode) {
            Some(m) => m,
            None => return -1,
        };
        lock_ok(trainer()).narrow_i32(m, value).map(|n| n as jint).unwrap_or(-1)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerMatches(
    env: JNIEnv,
    _class: JClass,
    limit: jint,
) -> jlongArray {
    catch_unwind(AssertUnwindSafe(|| {
        let cap = limit.max(0) as usize;
        let addrs: Vec<jlong> = lock_ok(trainer())
            .matches
            .iter()
            .take(cap)
            .map(|m| m.addr as jlong)
            .collect();
        let arr = match env.new_long_array(addrs.len() as i32) {
            Ok(a) => a,
            Err(_) => return std::ptr::null_mut(),
        };
        if !addrs.is_empty() && env.set_long_array_region(&arr, 0, &addrs).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerWriteI32(
    _env: JNIEnv,
    _class: JClass,
    addr: jlong,
    value: jint,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let ok = lock_ok(trainer()).write_i32(addr as u64, value).is_ok();
        ok as jboolean
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerFreezeSet(
    _env: JNIEnv,
    _class: JClass,
    addr: jlong,
    value: jint,
    enabled: jboolean,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).set_freeze(addr as u64, value, enabled != 0) as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerFreezeTick(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).freeze_tick() as jint
    }))
    .unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onisonge_exestart_cheat_GameTrainerBridge_trainerClear(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        lock_ok(trainer()).clear();
    }));
}

#[cfg(test)]
mod dir_size_tests {
    use super::directory_size_bytes;
    use std::fs;

    #[test]
    fn counts_regular_files_with_depth_limit() {
        let root = std::env::temp_dir().join(format!(
            "exestart-dir-size-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        fs::create_dir_all(root.join("a/b")).unwrap();
        fs::write(root.join("root.bin"), [1u8, 2, 3, 4]).unwrap();
        fs::write(root.join("a/f1.bin"), [1u8, 2, 3]).unwrap();
        fs::write(root.join("a/b/f2.bin"), [1u8, 2]).unwrap();

        assert_eq!(directory_size_bytes(root.to_string_lossy().as_ref(), 0), 4);
        assert_eq!(directory_size_bytes(root.to_string_lossy().as_ref(), 1), 7);
        assert_eq!(directory_size_bytes(root.to_string_lossy().as_ref(), 2), 9);

        let _ = fs::remove_dir_all(&root);
    }

    #[test]
    fn missing_directory_returns_zero() {
        assert_eq!(directory_size_bytes("/exestart/no-such-dir-xyz", 4), 0);
    }
}
