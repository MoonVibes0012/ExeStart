//! State machine app — aturan transisi (rev B, dipanggil dari Kotlin via JNI
//! `stateTransition` bila dibutuhkan; logika utama tetap testable murni).

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AppState {
    Idle,
    Ready,
    Running,
    Done,
    Failed,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum AppEvent {
    ImportOk,
    ValidateFail,
    Start,
    ExitCode(i32),
    Stop,
    Reset,
}

pub const STATE_IDLE: i32 = 0;
pub const STATE_READY: i32 = 1;
pub const STATE_RUNNING: i32 = 2;
pub const STATE_DONE: i32 = 3;
pub const STATE_FAILED: i32 = 4;

impl AppState {
    pub fn code(&self) -> i32 {
        match self {
            AppState::Idle => STATE_IDLE,
            AppState::Ready => STATE_READY,
            AppState::Running => STATE_RUNNING,
            AppState::Done => STATE_DONE,
            AppState::Failed => STATE_FAILED,
        }
    }

    pub fn name(&self) -> &'static str {
        match self {
            AppState::Idle => "IDLE",
            AppState::Ready => "READY",
            AppState::Running => "RUNNING",
            AppState::Done => "DONE",
            AppState::Failed => "FAILED",
        }
    }
}

#[derive(Debug)]
pub struct StateMachine {
    pub state: AppState,
}

impl Default for StateMachine {
    fn default() -> Self {
        StateMachine { state: AppState::Idle }
    }
}

impl StateMachine {
    /// Transisi dengan validasi — Err untuk kombinasi tidak sah (pesan + state).
    pub fn transition(&mut self, ev: AppEvent) -> Result<AppState, String> {
        let next = match (&self.state, &ev) {
            (AppState::Idle, AppEvent::ImportOk) => AppState::Ready,
            (AppState::Idle, AppEvent::ValidateFail) => AppState::Idle, // ditolak, tetap Idle
            (AppState::Ready, AppEvent::Start) => AppState::Running,
            (AppState::Ready, AppEvent::ValidateFail) => AppState::Failed,
            (AppState::Ready, AppEvent::Reset) => AppState::Idle,
            (AppState::Running, AppEvent::ExitCode(0)) => AppState::Done,
            (AppState::Running, AppEvent::ExitCode(n)) if *n != 0 => AppState::Failed,
            (AppState::Running, AppEvent::Stop) => AppState::Done,
            (AppState::Done, AppEvent::Reset) => AppState::Idle,
            (AppState::Done, AppEvent::ImportOk) => AppState::Ready,
            (AppState::Failed, AppEvent::Reset) => AppState::Idle,
            (AppState::Failed, AppEvent::ImportOk) => AppState::Ready,
            (s, e) => {
                return Err(format!(
                    "invalid transition: {} + {:?}",
                    s.name(),
                    e
                ))
            }
        };
        self.state = next;
        Ok(next)
    }

    pub fn is_running(&self) -> bool { self.state == AppState::Running }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn happy_path_console_run() {
        let mut sm = StateMachine::default();
        assert_eq!(sm.transition(AppEvent::ImportOk).unwrap(), AppState::Ready);
        assert_eq!(sm.transition(AppEvent::Start).unwrap(), AppState::Running);
        assert!(sm.is_running());
        assert_eq!(sm.transition(AppEvent::ExitCode(0)).unwrap(), AppState::Done);
        assert_eq!(sm.transition(AppEvent::Reset).unwrap(), AppState::Idle);
    }

    #[test]
    fn failure_paths() {
        let mut sm = StateMachine::default();
        sm.transition(AppEvent::ImportOk).unwrap();
        sm.transition(AppEvent::Start).unwrap();
        assert_eq!(sm.transition(AppEvent::ExitCode(127)).unwrap(), AppState::Failed);
        assert_eq!(sm.transition(AppEvent::Reset).unwrap(), AppState::Idle);
    }

    #[test]
    fn validate_fail_from_idle_stays_idle() {
        let mut sm = StateMachine::default();
        assert_eq!(sm.transition(AppEvent::ValidateFail).unwrap(), AppState::Idle);
    }

    #[test]
    fn invalid_transitions_rejected() {
        let mut sm = StateMachine::default();
        assert!(sm.transition(AppEvent::Start).is_err(), "Idle + Start tidak sah");
        let mut sm2 = StateMachine::default();
        sm2.transition(AppEvent::ImportOk).unwrap();
        sm2.transition(AppEvent::Start).unwrap();
        sm2.transition(AppEvent::ExitCode(0)).unwrap();
        assert!(sm2.transition(AppEvent::Start).is_err(), "Done + Start tidak sah");
    }

    #[test]
    fn stop_from_running_is_done() {
        let mut sm = StateMachine::default();
        sm.transition(AppEvent::ImportOk).unwrap();
        sm.transition(AppEvent::Start).unwrap();
        assert_eq!(sm.transition(AppEvent::Stop).unwrap(), AppState::Done);
    }

    #[test]
    fn reimport_after_done() {
        let mut sm = StateMachine::default();
        sm.transition(AppEvent::ImportOk).unwrap();
        sm.transition(AppEvent::Start).unwrap();
        sm.transition(AppEvent::ExitCode(0)).unwrap();
        assert_eq!(sm.transition(AppEvent::ImportOk).unwrap(), AppState::Ready);
    }

    #[test]
    fn codes_stable_for_jni() {
        assert_eq!(STATE_IDLE, 0);
        assert_eq!(STATE_READY, 1);
        assert_eq!(STATE_RUNNING, 2);
        assert_eq!(STATE_DONE, 3);
        assert_eq!(STATE_FAILED, 4);
    }
}
