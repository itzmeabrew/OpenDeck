mod gpu;
mod actions;
mod audio;
mod metrics;

use std::{
    collections::{BTreeMap, HashSet},
    error::Error,
    fs,
    net::{TcpListener, TcpStream},
    path::{Path, PathBuf},
    sync::Arc,
    time::Duration,
};

use actions::{Action, Shortcut, Terminal};
use rustls::{
    pki_types::{CertificateDer, PrivateKeyDer},
    ServerConfig, ServerConnection, StreamOwned,
};
use serde::Deserialize;
use serde_json::json;
use tungstenite::{
    accept_hdr_with_config,
    handshake::server::{ErrorResponse, Request, Response},
    http::StatusCode,
    protocol::WebSocketConfig,
    Message,
};

type Result<T> = std::result::Result<T, Box<dyn Error>>;
const MESSAGE_LIMIT: usize = 8192;

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
// The local configuration controls the listener, pairing credentials and action allowlist.
struct Config {
    listen: String,
    token: String,
    certificate: PathBuf,
    private_key: PathBuf,
    shortcuts: BTreeMap<String, Vec<u16>>,
    #[serde(default)]
    terminal: bool,
}

#[derive(Deserialize)]
#[serde(tag = "type", rename_all = "snake_case", deny_unknown_fields)]
// Each request carries a protocol version and an ID for correlating the response.
enum RequestMessage {
    Execute {
        v: u32,
        id: String,
        action_id: String,
    },
    Metrics {
        v: u32,
        id: String,
    },
    VolumeMasterGet { v: u32, id: String },
    VolumeMasterSet { v: u32, id: String, output_id: String, percent: u8 },
    VolumeMixerGet { v: u32, id: String },
    VolumeMixerSet { v: u32, id: String, snapshot_id: u64, row_id: u32, percent: u8 },
}

fn valid_id(id: &str) -> bool {
    (1..=64).contains(&id.len())
        && id
            .bytes()
            .all(|byte| byte.is_ascii_alphanumeric() || matches!(byte, b'-' | b'_'))
}

fn token_matches(expected: &[u8], actual: &[u8]) -> bool {
    if expected.len() != actual.len() {
        return false;
    }
    let difference = expected
        .iter()
        .zip(actual)
        .fold(0, |acc, (&a, &b)| acc | (a ^ b));
    std::hint::black_box(difference) == 0
}

fn serve(
    socket: TcpStream,
    tls: Arc<ServerConfig>,
    authorization: &str,
    actions: &BTreeMap<String, Box<dyn Action>>,
) -> Result<()> {
    let timeout = Some(Duration::from_secs(5));
    socket.set_read_timeout(timeout)?;
    socket.set_write_timeout(timeout)?;
    socket.set_nodelay(true)?;
    // Wrap the blocking TCP connection in TLS before accepting the WebSocket upgrade.
    let stream = StreamOwned::new(ServerConnection::new(tls)?, socket);
    let limits = WebSocketConfig::default()
        .read_buffer_size(MESSAGE_LIMIT)
        .write_buffer_size(0)
        .max_write_buffer_size(MESSAGE_LIMIT * 2)
        .max_message_size(Some(MESSAGE_LIMIT))
        .max_frame_size(Some(MESSAGE_LIMIT));
    // Require the protocol path and pairing token before accepting application messages.
    let mut fast_heartbeat = false;
    let mut websocket = accept_hdr_with_config(
        stream,
        |request: &Request, response: Response| {
            let status = if request.uri().path_and_query().map(|value| value.as_str())
                != Some("/opendeck/v1")
            {
                StatusCode::NOT_FOUND
            } else {
                let supplied = request
                    .headers()
                    .get("authorization")
                    .map(|value| value.as_bytes());
                if supplied.is_some_and(|value| token_matches(authorization.as_bytes(), value)) {
                    fast_heartbeat = request.headers().get("x-opendeck-heartbeat")
                        .is_some_and(|value| value.as_bytes() == b"10");
                    return Ok(response);
                }
                StatusCode::UNAUTHORIZED
            };
            let mut error = ErrorResponse::new(None);
            *error.status_mut() = status;
            Err(error)
        },
        Some(limits),
    )
    .map_err(|_| "TLS or WebSocket handshake failed")?;
    println!("Phone authenticated and connected.");
    // Older phones ping every 30 seconds and require the longer timeout.
    websocket
        .get_mut()
        .sock
        .set_read_timeout(Some(Duration::from_secs(if fast_heartbeat { 25 } else { 75 })))?;
    let mut metrics = metrics::Metrics::default();
    let mut audio = None;
    let mut mixer_generation = 0u64;
    let mut mixer_snapshot: BTreeMap<u32, Vec<String>> = BTreeMap::new();
    websocket.send(Message::Text(json!({
        "v": 1, "type": "capabilities", "master_volume_v1": true, "audio_mixer_v1": true
    }).to_string().into()))?;
    // Tell the phone which locally configured actions are ready.
    for action_id in actions.keys() {
        websocket.send(Message::Text(
            json!({
                "v": 1, "type": "state", "action_id": action_id, "state": "ready"
            })
            .to_string()
            .into(),
        ))?;
    }
    loop {
        match websocket.read()? {
            Message::Text(text) => {
                let Ok(request) = serde_json::from_str(text.as_str()) else {
                    websocket.close(None)?;
                    return Ok(());
                };
                let (v, id, action_id) = match request {
                    RequestMessage::Execute { v, id, action_id } => (v, id, action_id),
                    RequestMessage::VolumeMixerGet { v, id } => {
                        if !valid_id(&id) { websocket.close(None)?; return Ok(()); }
                        mixer_generation = mixer_generation.wrapping_add(1);
                        mixer_snapshot.clear();
                        if audio.is_none() { audio = audio::Audio::new().ok(); }
                        let result = if v != 1 { Err("unsupported_version") } else {
                            audio.as_ref().ok_or("audio_unavailable").and_then(|audio| audio.sessions())
                        };
                        match result {
                            Ok(rows) => {
                                for (pid, row) in rows {
                                    let (min, max) = match row.levels() { Ok(levels) => levels, Err(_) => continue };
                                    mixer_snapshot.insert(pid, row.ids());
                                    let response = json!({"v":1,"type":"volume_mixer_row","id":id,"snapshot_id":mixer_generation,"row_id":pid,"name":row.name(),"min":min,"max":max});
                                    websocket.send(Message::Text(response.to_string().into()))?;
                                }
                                websocket.send(Message::Text(json!({"v":1,"type":"volume_mixer_end","id":id,"snapshot_id":mixer_generation}).to_string().into()))?;
                            }
                            Err(error) => websocket.send(Message::Text(json!({"v":1,"type":"volume_mixer_end","id":id,"error":error}).to_string().into()))?,
                        }
                        continue;
                    }
                    RequestMessage::VolumeMixerSet { v, id, snapshot_id, row_id, percent } => {
                        if !valid_id(&id) { websocket.close(None)?; return Ok(()); }
                        let result = if v != 1 { Err("unsupported_version") }
                        else if percent > 100 { Err("invalid_volume") }
                        else if snapshot_id != mixer_generation { Err("stale_target") }
                        else if let (Some(expected), Some(audio)) = (mixer_snapshot.get(&row_id), audio.as_ref()) {
                            match audio.sessions() {
                                Ok(mut rows) => match rows.remove(&row_id) {
                                    Some(row) if row.ids() == *expected => {
                                        let mut failed = false;
                                        for session in &row.sessions {
                                            if unsafe { session.volume.SetMasterVolume(percent as f32 / 100.0, std::ptr::null()) }.is_err() { failed = true; }
                                        }
                                        if failed { Err("partial_write") } else { Ok(()) }
                                    }
                                    _ => Err("stale_target"),
                                },
                                Err(error) => Err(error),
                            }
                        } else { Err("stale_target") };
                        let response = match result {
                            Ok(()) => json!({"v":1,"type":"volume_mixer_ack","id":id}),
                            Err(error) => json!({"v":1,"type":"volume_mixer_ack","id":id,"error":error}),
                        };
                        websocket.send(Message::Text(response.to_string().into()))?;
                        continue;
                    }
                    RequestMessage::VolumeMasterGet { v, id } => {
                        if !valid_id(&id) { websocket.close(None)?; return Ok(()); }
                        let result = if v != 1 { Err("unsupported_version") } else {
                            if audio.is_none() { audio = audio::Audio::new().ok(); }
                            audio.as_ref().ok_or("audio_unavailable").and_then(|audio| audio.master(None, None))
                        };
                        let response = match result {
                            Ok((output_id, percent, muted)) => json!({"v":1,"type":"volume_master","id":id,"output_id":output_id,"percent":percent,"muted":muted}),
                            Err(error) => json!({"v":1,"type":"volume_master","id":id,"error":error}),
                        };
                        websocket.send(Message::Text(response.to_string().into()))?;
                        continue;
                    }
                    RequestMessage::VolumeMasterSet { v, id, output_id, percent } => {
                        if !valid_id(&id) { websocket.close(None)?; return Ok(()); }
                        let result = if v != 1 { Err("unsupported_version") } else {
                            if audio.is_none() { audio = audio::Audio::new().ok(); }
                            audio.as_ref().ok_or("audio_unavailable").and_then(|audio| audio.master(Some(&output_id), Some(percent)))
                        };
                        let response = match result {
                            Ok((output_id, percent, muted)) => json!({"v":1,"type":"volume_master","id":id,"output_id":output_id,"percent":percent,"muted":muted}),
                            Err(error) => json!({"v":1,"type":"volume_master","id":id,"error":error}),
                        };
                        websocket.send(Message::Text(response.to_string().into()))?;
                        continue;
                    }
                    RequestMessage::Metrics { v, id } => {
                        if !valid_id(&id) {
                            websocket.close(None)?;
                            return Ok(());
                        }
                        // Sample only when requested and return the same ID to the phone.
                        let response = if v != 1 {
                            json!({"v": 1, "type": "metrics", "id": id, "error": "unsupported_version"})
                        } else {
                            match metrics.sample() {
                                Ok((cpu, used, total)) => {
                                    { let network = metrics.network(); let disk = metrics.disk(); let gpu = gpu::sample(); let gpu_usage = metrics.gpu_usage(); let cpu_temperature = metrics.cpu_temperature(); json!({"v": 1, "type": "metrics", "id": id, "cpu_percent": cpu, "cpu_temperature_c": cpu_temperature, "memory_used_bytes": used, "memory_total_bytes": total, "network_rx_bytes_per_second": network.map(|n| n.0), "network_tx_bytes_per_second": network.map(|n| n.1), "disk_read_bytes_per_second": disk.map(|d| d.0), "disk_write_bytes_per_second": disk.map(|d| d.1), "gpu_percent": gpu_usage.or_else(|| gpu.as_ref().and_then(|g| g.utilization.map(f64::from))), "gpu_temperature_c": gpu.as_ref().and_then(|g| g.temperature), "gpu_fan_percent": gpu.as_ref().and_then(|g| g.fan)}) }
                                }
                                Err(_) => {
                                    json!({"v": 1, "type": "metrics", "id": id, "error": "metrics_unavailable"})
                                }
                            }
                        };

                        websocket.send(Message::Text(response.to_string().into()))?;
                        continue;
                    }
                };
                if !valid_id(&id) || !valid_id(&action_id) {
                    websocket.close(None)?;
                    return Ok(());
                }
                // Resolve IDs through the local allowlist; the phone does not supply key codes.
                let error = match actions.get(&action_id) {
                    _ if v != 1 => Some("unsupported_version"),
                    None => Some("unknown_action"),
                    Some(action) if action.execute().is_err() => Some("execution_failed"),
                    Some(_) => None,
                };
                // Acknowledge after execution so the phone can match the result to the tap.
                let mut ack = json!({"v": 1, "type": "ack", "id": id, "ok": error.is_none()});
                if let Some(error) = error {
                    ack["error"] = json!(error);
                    println!("Action {action_id} failed: {error}");
                } else {
                    println!("Action {action_id} executed.");
                }
                websocket.send(Message::Text(ack.to_string().into()))?;
            }
            Message::Ping(_) | Message::Close(_) => {
                websocket.flush()?;
            }
            Message::Pong(_) => {}
            _ => {
                websocket.close(None)?;
                return Ok(());
            }
        }
    }
}

fn bind_listener(address: &str) -> Result<TcpListener> {
    let mut delay = 1;
    let mut waiting_reported = false;
    loop {
        match TcpListener::bind(address) {
            Ok(listener) => return Ok(listener),
            Err(error) if error.raw_os_error() == Some(10049) => {
                if !waiting_reported {
                    eprintln!("Waiting for {address}. Enable USB tethering with the configured address.");
                    waiting_reported = true;
                }
                std::thread::sleep(Duration::from_secs(delay));
                delay = (delay * 2).min(5);
            }
            Err(error) => return Err(error.into()),
        }
    }
}

fn run(config_path: &Path) -> Result<()> {
    // Resolve certificate and key paths relative to the selected configuration file.
    let config: Config = serde_json::from_slice(&fs::read(config_path)?)?;
    let directory = config_path.parent().unwrap_or(Path::new("."));
    if config.token.len() != 64 || !config.token.bytes().all(|byte| byte.is_ascii_hexdigit()) {
        return Err("configuration requires a 64-character hex pairing token".into());
    }
    // Validate shortcut IDs and virtual keys before accepting any connections.
    let mut actions: BTreeMap<String, Box<dyn Action>> = BTreeMap::new();
    for (id, keys) in config.shortcuts {
        if !valid_id(&id)
            || !(1..=8).contains(&keys.len())
            || keys.iter().any(|key| !(1..=254).contains(key))
            || keys.iter().collect::<HashSet<_>>().len() != keys.len()
        {
            return Err(format!("invalid shortcut configuration for {id}").into());
        }
        actions.insert(id, Box::new(Shortcut(keys)));
    }
    if config.terminal {
        if actions.contains_key("terminal") {
            return Err("terminal action conflicts with a configured shortcut".into());
        }
        actions.insert("terminal".into(), Box::new(Terminal));
    }
    let certificate = CertificateDer::from(fs::read(directory.join(config.certificate))?);
    let key = PrivateKeyDer::try_from(fs::read(directory.join(config.private_key))?)?;
    let tls = Arc::new(
        ServerConfig::builder()
            .with_no_client_auth()
            .with_single_cert(vec![certificate], key)?,
    );
    let authorization = format!("Bearer {}", config.token);
    loop {
    let listener = bind_listener(&config.listen)?;
    println!("OpenDeck listening on {}", listener.local_addr()?);
    println!("Waiting for a phone. Close this window to stop the agent.");
    // Serve one phone at a time; the listener waits for the next connection afterward.
    for socket in listener.incoming() {
        let socket = match socket {
            Ok(socket) => socket,
            Err(error) if error.kind() == std::io::ErrorKind::Interrupted => continue,
            Err(error) if matches!(error.raw_os_error(), Some(10049 | 10050 | 10051 | 10053 | 10054)) => {
                eprintln!("USB listener interrupted: {error}. Retrying.");
                std::thread::sleep(Duration::from_secs(1));
                break;
            }
            Err(error) => return Err(error.into()),
        };
        if let Ok(peer) = socket.peer_addr() {
            println!("Incoming connection from {peer}.");
        }
        match serve(socket, Arc::clone(&tls), &authorization, &actions) {
            Ok(()) => {}
            Err(error)
                if error
                    .downcast_ref::<tungstenite::Error>()
                    .is_some_and(|error| matches!(error, tungstenite::Error::ConnectionClosed)) => {
            }
            Err(error) => eprintln!("Connection ended: {error}"),
        }
        println!("Waiting for a phone.");
    }
    }
}

fn main() -> std::process::ExitCode {
    // Keep the existing ring provider while dependencies enable multiple providers.
    #[allow(deprecated)]
    let provider = rustls::crypto::ring::default_provider();
    if provider.install_default().is_err() {
        eprintln!("OpenDeck: unable to select the TLS crypto provider.");
        return std::process::ExitCode::FAILURE;
    }
    // An explicit path overrides the default used when the executable is double-clicked.
    let argument = std::env::args_os().nth(1);
    let default_path = argument.is_none();
    let path = match argument {
        Some(path) => PathBuf::from(path),
        None => match std::env::var_os("USERPROFILE") {
            Some(profile) => PathBuf::from(profile)
                .join("OpenDeckConfig-USB")
                .join("agent.json"),
            None => {
                eprintln!("USERPROFILE is missing. Run opendeck-agent <agent.json>.");
                return std::process::ExitCode::FAILURE;
            }
        },
    };
    println!("Loading configuration from {}", path.display());
    match run(Path::new(&path)) {
        Ok(()) => std::process::ExitCode::SUCCESS,
        Err(error) => {
            eprintln!("OpenDeck: {error}");
            if default_path {
                eprintln!("Press Enter to close.");
                let mut input = String::new();
                let _ = std::io::stdin().read_line(&mut input);
            }
            std::process::ExitCode::FAILURE
        }
    }
}





