use std::{collections::BTreeMap, io, mem::size_of, time::Instant};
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
    previous_network: Option<(Instant, BTreeMap<u32, (u64, u64)>)>,
    previous_disk: Option<(Instant, i64, i64)>,
    previous_gpu: Option<(Instant, BTreeMap<String, i64>)>,
    temperature_request: Option<std::sync::mpsc::Receiver<Option<f64>>>,
}

fn ticks(value: FILETIME) -> u64 {
    (u64::from(value.dwHighDateTime) << 32) | u64::from(value.dwLowDateTime)
}

impl Metrics {
    // Run sensor discovery away from the socket thread, with at most one request in flight.
    pub fn cpu_temperature(&mut self) -> Option<f64> {
        if let Some(receiver) = &self.temperature_request {
            match receiver.try_recv() {
                Ok(value) => {
                    self.temperature_request = None;
                    return value.filter(|value| value.is_finite());
                }
                Err(std::sync::mpsc::TryRecvError::Empty) => return None,
                Err(std::sync::mpsc::TryRecvError::Disconnected) => {
                    self.temperature_request = None;
                }
            }
        }
        let (sender, receiver) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            let temperature = all_smi::AllSmi::new().ok().and_then(|smi| {
                smi.get_cpu_info().into_iter().find_map(|cpu| cpu.temperature.map(f64::from))
            });
            let _ = sender.send(temperature);
        });
        self.temperature_request = Some(receiver);
        None
    }
    pub fn network(&mut self) -> Option<(f64, f64)> {
        use windows_sys::Win32::NetworkManagement::IpHelper::{FreeMibTable, GetIfTable2, MIB_IF_TABLE2};
        let mut table: *mut MIB_IF_TABLE2 = std::ptr::null_mut();
        if unsafe { GetIfTable2(&mut table) } != 0 || table.is_null() {
            self.previous_network = None;
            return None;
        }
        let rows = unsafe {
            std::slice::from_raw_parts((*table).Table.as_ptr(), (*table).NumEntries as usize)
        };
        let current: BTreeMap<_, _> = rows.iter()
            .filter(|row| row.OperStatus == 1 && row.Type != 24)
            .map(|row| (row.InterfaceIndex, (row.InOctets, row.OutOctets)))
            .collect();
        unsafe { FreeMibTable(table.cast()); }
        let now = Instant::now();
        let result = self.previous_network.as_ref().and_then(|(then, previous)| {
            let elapsed = now.duration_since(*then).as_secs_f64();
            if elapsed <= 0.0 || elapsed > 10.0 || previous.keys().ne(current.keys()) {
                return None;
            }
            let mut received = 0u64;
            let mut sent = 0u64;
            for (index, (rx, tx)) in &current {
                let (old_rx, old_tx) = previous.get(index)?;
                received = received.checked_add(rx.checked_sub(*old_rx)?)?;
                sent = sent.checked_add(tx.checked_sub(*old_tx)?)?;
            }
            Some((received as f64 / elapsed, sent as f64 / elapsed))
        });
        self.previous_network = Some((now, current));
        result
    }
    pub fn disk(&mut self) -> Option<(f64, f64)> {
        use windows_sys::Win32::System::Performance::{
            PdhAddEnglishCounterW, PdhCloseQuery, PdhCollectQueryData,
            PdhGetRawCounterValue, PdhOpenQueryW, PDH_RAW_COUNTER,
        };
        let mut query = 0;
        if unsafe { PdhOpenQueryW(std::ptr::null(), 0, &mut query) } != 0 {
            self.previous_disk = None;
            return None;
        }
        let read: Vec<u16> = r"\PhysicalDisk(_Total)\Disk Read Bytes/sec".encode_utf16().chain(Some(0)).collect();
        let write: Vec<u16> = r"\PhysicalDisk(_Total)\Disk Write Bytes/sec".encode_utf16().chain(Some(0)).collect();
        let mut read_counter = 0;
        let mut write_counter = 0;
        let mut read_raw: PDH_RAW_COUNTER = unsafe { std::mem::zeroed() };
        let mut write_raw: PDH_RAW_COUNTER = unsafe { std::mem::zeroed() };
        let ok = unsafe {
            PdhAddEnglishCounterW(query, read.as_ptr(), 0, &mut read_counter) == 0
                && PdhAddEnglishCounterW(query, write.as_ptr(), 0, &mut write_counter) == 0
                && PdhCollectQueryData(query) == 0
                && PdhGetRawCounterValue(read_counter, std::ptr::null_mut(), &mut read_raw) == 0
                && PdhGetRawCounterValue(write_counter, std::ptr::null_mut(), &mut write_raw) == 0
                && read_raw.CStatus <= 1 && write_raw.CStatus <= 1
        };
        unsafe { PdhCloseQuery(query); }
        if !ok {
            self.previous_disk = None;
            return None;
        }
        let now = Instant::now();
        let result = self.previous_disk.and_then(|(then, read, write)| {
            let seconds = now.duration_since(then).as_secs_f64();
            if seconds <= 0.0 || seconds > 10.0 { return None; }
            let read_delta = read_raw.FirstValue.checked_sub(read)?;
            let write_delta = write_raw.FirstValue.checked_sub(write)?;
            if read_delta < 0 || write_delta < 0 { return None; }
            Some((read_delta as f64 / seconds, write_delta as f64 / seconds))
        });
        self.previous_disk = Some((now, read_raw.FirstValue, write_raw.FirstValue));
        result
    }
    // Windows exposes per-process GPU engine counters. Keep raw values between requests.
    pub fn gpu_usage(&mut self) -> Option<f64> {
        use windows_sys::Win32::System::Performance::{
            PdhAddEnglishCounterW, PdhCloseQuery, PdhCollectQueryData,
            PdhGetRawCounterArrayW, PdhOpenQueryW, PDH_MORE_DATA, PDH_RAW_COUNTER_ITEM_W,
        };
        let mut query = 0;
        if unsafe { PdhOpenQueryW(std::ptr::null(), 0, &mut query) } != 0 {
            self.previous_gpu = None;
            return None;
        }
        let path: Vec<u16> = r"\GPU Engine(*)\Utilization Percentage"
            .encode_utf16().chain(Some(0)).collect();
        let mut counter = 0;
        let mut size = 0u32;
        let mut count = 0u32;
        let ok = unsafe {
            PdhAddEnglishCounterW(query, path.as_ptr(), 0, &mut counter) == 0
                && PdhCollectQueryData(query) == 0
                && PdhGetRawCounterArrayW(counter, &mut size, &mut count, std::ptr::null_mut()) == PDH_MORE_DATA
        };
        if !ok || size == 0 || size > 4 * 1024 * 1024 {
            unsafe { PdhCloseQuery(query); }
            self.previous_gpu = None;
            return None;
        }
        // u64 storage provides the alignment required by the PDH item structure.
        let mut storage = vec![0u64; (size as usize + 7) / 8];
        let status = unsafe {
            PdhGetRawCounterArrayW(counter, &mut size, &mut count, storage.as_mut_ptr().cast())
        };
        let mut current = BTreeMap::new();
        if status == 0 && (count as usize) <= storage.len() * 8 / std::mem::size_of::<PDH_RAW_COUNTER_ITEM_W>() {
            let items = unsafe {
                std::slice::from_raw_parts(storage.as_ptr().cast::<PDH_RAW_COUNTER_ITEM_W>(), count as usize)
            };
            for item in items {
                if item.szName.is_null() || item.RawValue.CStatus > 1 { continue; }
                let mut length = 0usize;
                while length < 1024 && unsafe { *item.szName.add(length) } != 0 { length += 1; }
                if length == 1024 { continue; }
                let name = String::from_utf16_lossy(unsafe {
                    std::slice::from_raw_parts(item.szName, length)
                });
                current.insert(name, item.RawValue.FirstValue);
            }
        }
        unsafe { PdhCloseQuery(query); }
        if current.is_empty() {
            self.previous_gpu = None;
            return None;
        }
        let now = Instant::now();
        let result = self.previous_gpu.as_ref().and_then(|(then, previous)| {
            let elapsed = now.duration_since(*then).as_secs_f64();
            if elapsed <= 0.0 || elapsed > 10.0 { return None; }
            let mut engines = BTreeMap::<String, f64>::new();
            for (name, value) in &current {
                let Some(old) = previous.get(name) else { continue };
                let Some(delta) = value.checked_sub(*old).filter(|delta| *delta >= 0) else { continue };
                let Some((_, engine)) = name.split_once("_luid_") else { continue };
                *engines.entry(engine.to_owned()).or_default() += delta as f64 / (elapsed * 100_000.0);
            }
            engines.values().copied().reduce(f64::max).map(|value| value.clamp(0.0, 100.0))
        });
        self.previous_gpu = Some((now, current));
        result
    }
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



