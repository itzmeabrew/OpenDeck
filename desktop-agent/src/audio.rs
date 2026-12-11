use std::collections::BTreeMap;
use windows::core::Interface;
use windows::Win32::{
    Media::Audio::{
        eMultimedia, eRender, Endpoints::IAudioEndpointVolume, IMMDeviceEnumerator,
        MMDeviceEnumerator, IAudioSessionControl2, IAudioSessionManager2, ISimpleAudioVolume,
        AudioSessionStateExpired, DEVICE_STATE_ACTIVE,
    },
    System::Com::{CoCreateInstance, CoInitializeEx, CoTaskMemFree, CoUninitialize, CLSCTX_ALL, COINIT_MULTITHREADED},
};

pub struct Audio;

pub struct Session {
    pub instance: String,
    pub volume: ISimpleAudioVolume,
}

pub struct MixerRow {
    pub pid: u32,
    pub sessions: Vec<Session>,
}

impl MixerRow {
    pub fn name(&self) -> String {
        use windows_sys::Win32::{Foundation::CloseHandle, System::Threading::{OpenProcess, QueryFullProcessImageNameW, PROCESS_QUERY_LIMITED_INFORMATION}};
        unsafe {
            let process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, 0, self.pid);
            if process.is_null() { return format!("Process {}", self.pid); }
            let mut path = [0u16; 1024];
            let mut length = path.len() as u32;
            let ok = QueryFullProcessImageNameW(process, 0, path.as_mut_ptr(), &mut length);
            CloseHandle(process);
            if ok == 0 { return format!("Process {}", self.pid); }
            String::from_utf16_lossy(&path[..length as usize]).rsplit('\\').next().unwrap_or("Process").to_string()
        }
    }

    pub fn levels(&self) -> Result<(u8, u8), &'static str> {
        let mut min = 100;
        let mut max = 0;
        for session in &self.sessions {
            let level = unsafe { session.volume.GetMasterVolume() }.map_err(|_| "audio_unavailable")?;
            let value = (level * 100.0).round().clamp(0.0, 100.0) as u8;
            min = min.min(value);
            max = max.max(value);
        }
        Ok((min, max))
    }

    pub fn ids(&self) -> Vec<String> {
        let mut ids: Vec<_> = self.sessions.iter().map(|s| s.instance.clone()).collect();
        ids.sort();
        ids
    }
}

impl Audio {
    pub fn sessions(&self) -> Result<BTreeMap<u32, MixerRow>, &'static str> {
        unsafe {
            let devices: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)
                .map_err(|_| "audio_unavailable")?;
            let endpoints = devices.EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE).map_err(|_| "audio_unavailable")?;
            let mut rows: BTreeMap<u32, MixerRow> = BTreeMap::new();
            for index in 0..endpoints.GetCount().map_err(|_| "audio_unavailable")? {
                let device = endpoints.Item(index).map_err(|_| "audio_unavailable")?;
                let manager: IAudioSessionManager2 = device.Activate(CLSCTX_ALL, None).map_err(|_| "audio_unavailable")?;
                let sessions = manager.GetSessionEnumerator().map_err(|_| "audio_unavailable")?;
                for index in 0..sessions.GetCount().map_err(|_| "audio_unavailable")? {
                    let control = sessions.GetSession(index).map_err(|_| "audio_unavailable")?;
                    if control.GetState().map_err(|_| "audio_unavailable")? == AudioSessionStateExpired { continue; }
                    let info: IAudioSessionControl2 = control.cast().map_err(|_| "audio_unavailable")?;
                    let pid = info.GetProcessId().map_err(|_| "audio_unavailable")?;
                    if pid == 0 { continue; }
                    let raw = info.GetSessionInstanceIdentifier().map_err(|_| "audio_unavailable")?;
                    let instance = raw.to_string().map_err(|_| "audio_unavailable");
                    CoTaskMemFree(Some(raw.0 as _));
                    let volume: ISimpleAudioVolume = control.cast().map_err(|_| "audio_unavailable")?;
                    rows.entry(pid).or_insert_with(|| MixerRow { pid, sessions: Vec::new() })
                        .sessions.push(Session { instance: instance?, volume });
                }
            }
            Ok(rows)
        }
    }
    pub fn new() -> windows::core::Result<Self> {
        unsafe { CoInitializeEx(None, COINIT_MULTITHREADED).ok()? };
        Ok(Self)
    }

    pub fn master(&self, target: Option<&str>, value: Option<u8>) -> Result<(String, u8, bool), &'static str> {
        unsafe {
            let devices: IMMDeviceEnumerator = CoCreateInstance(&MMDeviceEnumerator, None, CLSCTX_ALL)
                .map_err(|_| "audio_unavailable")?;
            let device = devices.GetDefaultAudioEndpoint(eRender, eMultimedia)
                .map_err(|_| "audio_unavailable")?;
            let raw_id = device.GetId().map_err(|_| "audio_unavailable")?;
            let id = raw_id.to_string().map_err(|_| "audio_unavailable");
            CoTaskMemFree(Some(raw_id.0 as _));
            let id = id?;
            if target.is_some_and(|target| target != id) {
                return Err("stale_target");
            }
            let volume: IAudioEndpointVolume = device.Activate(CLSCTX_ALL, None)
                .map_err(|_| "audio_unavailable")?;
            if let Some(value) = value {
                if value > 100 {
                    return Err("invalid_volume");
                }
                volume.SetMasterVolumeLevelScalar(value as f32 / 100.0, std::ptr::null())
                    .map_err(|_| "audio_unavailable")?;
            }
            let percent = (volume.GetMasterVolumeLevelScalar().map_err(|_| "audio_unavailable")? * 100.0).round() as u8;
            let muted = volume.GetMute().map_err(|_| "audio_unavailable")?.as_bool();
            Ok((id, percent, muted))
        }
    }
}

impl Drop for Audio {
    fn drop(&mut self) {
        unsafe { CoUninitialize() };
    }
}
