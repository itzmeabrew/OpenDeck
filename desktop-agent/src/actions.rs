use std::io;
use std::os::windows::process::CommandExt;

use windows_sys::Win32::System::Threading::CREATE_NEW_CONSOLE;
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    SendInput, INPUT, INPUT_KEYBOARD, KEYBDINPUT, KEYEVENTF_EXTENDEDKEY, KEYEVENTF_KEYUP,
};

// Dispatchers can execute any locally configured action through this interface.
pub trait Action {
    fn execute(&self) -> io::Result<()>;
}

// The configured virtual keys are pressed in order and released in reverse order.
pub struct Shortcut(pub Vec<u16>);

pub struct Terminal;

impl Action for Terminal {
    fn execute(&self) -> io::Result<()> {
        let root = std::env::var_os("SystemRoot")
            .ok_or_else(|| io::Error::new(io::ErrorKind::NotFound, "SystemRoot is not set"))?;
        std::process::Command::new(std::path::PathBuf::from(root).join("System32").join("cmd.exe"))
            .creation_flags(CREATE_NEW_CONSOLE)
            .spawn()?;
        Ok(())
    }
}

fn key_event(key: u16, release: bool) -> INPUT {
    // Extended virtual keys need the E0 prefix to distinguish them from keypad keys.
    let extended = matches!(key, 0x21..=0x28 | 0x2c..=0x2e | 0x5b..=0x5d | 0x6f | 0x90 | 0xa3 | 0xa5 | 0xa6..=0xb7);
    let mut input: INPUT = unsafe { std::mem::zeroed() };
    input.r#type = INPUT_KEYBOARD;
    input.Anonymous.ki = KEYBDINPUT {
        wVk: key,
        wScan: 0,
        dwFlags: (if extended { KEYEVENTF_EXTENDEDKEY } else { 0 })
            | (if release { KEYEVENTF_KEYUP } else { 0 }),
        time: 0,
        dwExtraInfo: 0,
    };
    input
}

fn send(events: &[INPUT]) -> usize {
    // The slice stays alive for the call and contains exactly the stated number of INPUTs.
    unsafe { SendInput(events.len() as u32, events.as_ptr(), size_of::<INPUT>() as i32) as usize }
}

impl Action for Shortcut {
    fn execute(&self) -> io::Result<()> {
        let releases: Vec<_> = self.0.iter().rev().map(|&key| key_event(key, true)).collect();
        let mut events: Vec<_> = self.0.iter().map(|&key| key_event(key, false)).collect();
        events.extend_from_slice(&releases);
        // SendInput reports how many input events Windows accepted.
        let sent = send(&events);
        if sent == events.len() {
            return Ok(());
        }
        // Best effort release of keys pressed by the accepted prefix.
        let held = sent.min(events.len() - sent);
        if held > 0 {
            send(&releases[releases.len() - held..]);
        }
        Err(io::Error::other("Windows did not accept the complete input batch"))
    }
}

