//! Integration test — gamepad state (rev B): event mapping + queue + snapshot.
//! Jalankan: cargo test --manifest-path native/rust/Cargo.toml (termasuk tests/)

use exestart_jni::gamepad_state::*;

#[test]
fn event_types_contract() {
    assert_eq!(EVENT_KEY, 0x01);
    assert_eq!(EVENT_AXIS, 0x02);
    assert_eq!(EVENT_BUTTON, 0x03);
}

#[test]
fn xbox_a_press_release_queue() {
    let mut g = GamepadState::default();
    g.event(EVENT_BUTTON, 0x1000, 1);
    g.event(EVENT_BUTTON, 0x1000, 0);
    assert_eq!(g.buttons, 0);
    assert_eq!(g.drain().len(), 2);
}

#[test]
fn axis_xy_and_triggers() {
    let mut g = GamepadState::default();
    g.event(EVENT_AXIS, 0, -32767); // LX kiri penuh
    g.event(EVENT_AXIS, 1, 16000);  // LY bawah
    g.event(EVENT_AXIS, 4, 255);    // LT penuh
    let s = g.snapshot();
    assert_eq!(s[0], -32767);
    assert_eq!(s[1], 16000);
    assert_eq!(s[4], 255);
}

#[test]
fn queue_drop_oldest_contract() {
    let mut g = GamepadState::default();
    for i in 0..300 {
        g.event(EVENT_BUTTON, 0x1000, i % 2);
    }
    assert_eq!(g.queue_len(), QUEUE_CAP);
    let drained = g.drain();
    assert_eq!(drained.first().unwrap().2, (300 - QUEUE_CAP as i32) % 2);
}
