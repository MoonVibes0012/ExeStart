//! ExeStart native core (Rust) — pengganti exestart_jni.c (rev B).
//!
//! Modul:
//! - `pe_validator`   : parser PE murni (kontrak 0x8664/0x014C/0xAA64 + edge cases)
//! - `log_parser`     : baris log proses → struktur → JSON
//! - `state`          : state machine app (validation rules)
//! - `gamepad_state`  : state + antrian event virtual controller (→ Wine rev C)
//! - `jni_export`     : batas FFI (#[no_mangle], catch_unwind, backward-compat JNI)
//!
//! Semua logika murni testable di host (`cargo test`); JNI layer tipis.

pub mod gamepad_state;
pub mod jni_export;
pub mod log_parser;
pub mod mem_trainer;
pub mod pe_validator;
pub mod state;
