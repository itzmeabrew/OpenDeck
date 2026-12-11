use std::{io, mem::size_of};
use windows_sys::Win32::{
    Foundation::FILETIME,
    System::{
        SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX},
        Threading::GetSystemTimes,
    },
};

#[derive(Default)]
pub struct Metrics {
    // CPU usage needs a previous sample; the first request returns no percentage.
    previous_cpu: Option<(u64, u64)>,
}

fn ticks(value: FILETIME) -> u64 {
    (u64::from(value.dwHighDateTime) << 32) | u64::from(value.dwLowDateTime)
}

impl Metrics {
    pub fn sample(&mut self) -> io::Result<(Option<f64>, u64, u64)> {
        let mut idle = FILETIME { dwLowDateTime: 0, dwHighDateTime: 0 };
        let mut kernel = idle;
        let mut user = idle;
        let mut memory: MEMORYSTATUSEX = unsafe { std::mem::zeroed() };
        memory.dwLength = size_of::<MEMORYSTATUSEX>() as u32;
        // Win32 fills the initialized output structures during these calls.
        if unsafe { GetSystemTimes(&mut idle, &mut kernel, &mut user) } == 0
            || unsafe { GlobalMemoryStatusEx(&mut memory) } == 0
        {
            return Err(io::Error::last_os_error());
        }
        // Kernel time includes idle time, so subtract idle from the elapsed total.
        let current = (ticks(idle), ticks(kernel).saturating_add(ticks(user)));
        let cpu = self.previous_cpu.and_then(|previous| {
            let total = current.1.checked_sub(previous.1)?;
            let idle = current.0.checked_sub(previous.0)?;
            (total > 0 && idle <= total).then(|| 100.0 * (total - idle) as f64 / total as f64)
        });
        self.previous_cpu = Some(current);
        Ok((cpu, memory.ullTotalPhys - memory.ullAvailPhys, memory.ullTotalPhys))
    }
}
