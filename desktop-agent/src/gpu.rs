use std::{ffi::c_void, mem::transmute};

use windows_sys::Win32::{
    Foundation::FreeLibrary,
    System::LibraryLoader::{GetProcAddress, LoadLibraryExW, LOAD_LIBRARY_SEARCH_SYSTEM32},
};

#[repr(C)]
#[derive(Default)]
struct Utilization {
    gpu: u32,
    memory: u32,
}

pub struct GpuReading {
    pub utilization: Option<u32>,
    pub temperature: Option<u32>,
    pub fan: Option<u32>,
}

// NVML is loaded only for a metrics request, and the driver owns the sensor data.
pub fn sample() -> Option<GpuReading> {
    unsafe {
        let name: Vec<u16> = "nvml.dll".encode_utf16().chain(Some(0)).collect();
        let module = LoadLibraryExW(name.as_ptr(), std::ptr::null_mut(), LOAD_LIBRARY_SEARCH_SYSTEM32);
        if module.is_null() {
            return None;
        }
        let result = (|| {
            let init = GetProcAddress(module, b"nvmlInit_v2\0".as_ptr())?;
            let shutdown = GetProcAddress(module, b"nvmlShutdown\0".as_ptr())?;
            let get_device = GetProcAddress(module, b"nvmlDeviceGetHandleByIndex_v2\0".as_ptr())?;
            let get_util = GetProcAddress(module, b"nvmlDeviceGetUtilizationRates\0".as_ptr());
            let get_temp = GetProcAddress(module, b"nvmlDeviceGetTemperature\0".as_ptr());
            let get_fan = GetProcAddress(module, b"nvmlDeviceGetFanSpeed\0".as_ptr());
            let init: unsafe extern "C" fn() -> i32 = transmute(init);
            let shutdown: unsafe extern "C" fn() -> i32 = transmute(shutdown);
            let get_device: unsafe extern "C" fn(u32, *mut *mut c_void) -> i32 = transmute(get_device);
            if init() != 0 {
                return None;
            }
            let mut device = std::ptr::null_mut();
            let reading = if get_device(0, &mut device) == 0 {
                let utilization = get_util.and_then(|f| {
                    let f: unsafe extern "C" fn(*mut c_void, *mut Utilization) -> i32 = transmute(f);
                    let mut value = Utilization::default();
                    (f(device, &mut value) == 0).then_some(value.gpu)
                });
                let temperature = get_temp.and_then(|f| {
                    let f: unsafe extern "C" fn(*mut c_void, u32, *mut u32) -> i32 = transmute(f);
                    let mut value = 0;
                    (f(device, 0, &mut value) == 0).then_some(value)
                });
                let fan = get_fan.and_then(|f| {
                    let f: unsafe extern "C" fn(*mut c_void, *mut u32) -> i32 = transmute(f);
                    let mut value = 0;
                    (f(device, &mut value) == 0).then_some(value)
                });
                Some(GpuReading { utilization, temperature, fan })
            } else {
                None
            };
            shutdown();
            reading
        })();
        FreeLibrary(module);
        result
    }
}
