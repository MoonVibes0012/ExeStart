//! State + antrian event gamepad (virtual controller + fisik rev C).
//!
//! Kontrak event (dari Kotlin): type 0x01 KEY, 0x02 AXIS, 0x03 BUTTON —
//! konvensi kode di VirtualControllerMapping.kt (XInput bitmask).
//! Antrian: kapasitas 256, penuh → drop-oldest (event terbaru menang).
//! Konsumen rev C: Wine XInput/DirectInput bridge membaca drain().

use std::collections::VecDeque;

pub const EVENT_KEY: u8 = 0x01;
pub const EVENT_AXIS: u8 = 0x02;
pub const EVENT_BUTTON: u8 = 0x03;

pub const QUEUE_CAP: usize = 256;

#[derive(Debug, Clone)]
pub struct GamepadState {
    /// LX, LY, RX, RY, LT, RT
    pub axes: [i16; 6],
    /// bitmask XInput (A=0x1000 ...)
    pub buttons: u16,
    pub queue: VecDeque<(u8, i32, i32)>,
}

impl Default for GamepadState {
    fn default() -> Self {
        GamepadState { axes: [0; 6], buttons: 0, queue: VecDeque::with_capacity(QUEUE_CAP) }
    }
}

impl GamepadState {
    /// Push event. Return panjang antrian setelah push.
    pub fn event(&mut self, etype: u8, code: i32, value: i32) -> usize {
        match etype {
            EVENT_AXIS => {
                if (0..=5).contains(&code) {
                    let idx = code as usize;
                    let v = if idx >= 4 {
                        // trigger 0..255
                        value.clamp(0, 255) as i16
                    } else {
                        value.clamp(-32768, 32767) as i16
                    };
                    self.axes[idx] = v;
                }
            }
            EVENT_BUTTON => {
                if code > 0 && code <= 0xFFFF {
                    let bit = code as u16;
                    if value != 0 { self.buttons |= bit } else { self.buttons &= !bit }
                }
            }
            EVENT_KEY => { /* keyboard: queue saja */ }
            _ => { /* tipe tidak dikenal: queue saja (maju ke rev C) */ }
        }
        if self.queue.len() >= QUEUE_CAP {
            self.queue.pop_front();
        }
        self.queue.push_back((etype, code, value));
        self.queue.len()
    }

    /// Snapshot [LX, LY, RX, RY, LT, RT, buttons, queueLen] (untuk test screen).
    pub fn snapshot(&self) -> [i32; 8] {
        [
            self.axes[0] as i32,
            self.axes[1] as i32,
            self.axes[2] as i32,
            self.axes[3] as i32,
            self.axes[4] as i32,
            self.axes[5] as i32,
            self.buttons as i32,
            self.queue.len() as i32,
        ]
    }

    /// Kosongkan antrian → event terurut.
    pub fn drain(&mut self) -> Vec<(u8, i32, i32)> {
        self.queue.drain(..).collect()
    }

    pub fn queue_len(&self) -> usize { self.queue.len() }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn button_press_release_sets_bitmask() {
        let mut g = GamepadState::default();
        g.event(EVENT_BUTTON, 0x1000, 1); // A
        g.event(EVENT_BUTTON, 0x0100, 1); // LB
        assert_eq!(g.buttons, 0x1100);
        g.event(EVENT_BUTTON, 0x1000, 0);
        assert_eq!(g.buttons, 0x0100);
    }

    #[test]
    fn axis_clamps_signed() {
        let mut g = GamepadState::default();
        g.event(EVENT_AXIS, 0, 40000);  // LX > max
        assert_eq!(g.axes[0], 32767);
        g.event(EVENT_AXIS, 0, -40000);
        assert_eq!(g.axes[0], -32768);
    }

    #[test]
    fn trigger_clamps_to_unsigned_byte() {
        let mut g = GamepadState::default();
        g.event(EVENT_AXIS, 4, -5);   // LT
        assert_eq!(g.axes[4], 0);
        g.event(EVENT_AXIS, 4, 300);
        assert_eq!(g.axes[4], 255);
        g.event(EVENT_AXIS, 5, 128);  // RT
        assert_eq!(g.axes[5], 128);
    }

    #[test]
    fn axis_code_out_of_range_ignored_in_state_but_queued() {
        let mut g = GamepadState::default();
        let len = g.event(EVENT_AXIS, 99, 123);
        assert_eq!(len, 1);
        assert_eq!(g.axes, [0; 6]);
    }

    #[test]
    fn queue_order_and_drain() {
        let mut g = GamepadState::default();
        g.event(EVENT_BUTTON, 0x1000, 1);
        g.event(EVENT_AXIS, 0, 123);
        g.event(EVENT_KEY, 51, 1);
        let drained = g.drain();
        assert_eq!(drained, vec![
            (EVENT_BUTTON, 0x1000, 1),
            (EVENT_AXIS, 0, 123),
            (EVENT_KEY, 51, 1),
        ]);
        assert_eq!(g.queue_len(), 0);
    }

    #[test]
    fn queue_overflow_drops_oldest() {
        let mut g = GamepadState::default();
        for i in 0..(QUEUE_CAP as i32 + 10) {
            g.event(EVENT_AXIS, 0, i);
        }
        assert_eq!(g.queue_len(), QUEUE_CAP);
        let drained = g.drain();
        assert_eq!(drained.first().unwrap().2, 10); // 0..9 ter-drop
        assert_eq!(drained.last().unwrap().2, QUEUE_CAP as i32 + 9);
    }

    #[test]
    fn snapshot_layout_stable() {
        let mut g = GamepadState::default();
        g.event(EVENT_AXIS, 0, 1000);
        g.event(EVENT_BUTTON, 0x1000, 1);
        let s = g.snapshot();
        assert_eq!(s[0], 1000);       // LX
        assert_eq!(s[6], 0x1000);     // buttons
        assert_eq!(s[7], 2);          // queue len
    }

    #[test]
    fn invalid_button_code_ignored() {
        let mut g = GamepadState::default();
        g.event(EVENT_BUTTON, -1, 1);
        g.event(EVENT_BUTTON, 0x10000, 1);
        assert_eq!(g.buttons, 0);
    }
}
