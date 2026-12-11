# OpenDeck volume controls and USB reconnect

## Confirmed scope

Keep the Compose dashboard and on-demand metrics. Add master volume for the default Windows multimedia playback device and an App mixer page with one row per process that has a controllable session on any active playback device. Include inactive sessions that Windows still exposes. Group sessions owned by the same process instance across outputs. Keep the current USB pairing and recover automatically when the same configured IP returns.

Both sliders preview the percentage on the phone during a drag and send one write on release. This avoids sending a stream of native volume calls while gaming. Keep the existing Console Host shortcut and USB-first default. Continue to support an explicit LAN config path.

## Step 1 · Windows USB launch and recovery

- Modify `desktop-agent/src/main.rs`. Preserve the no-argument default of `%USERPROFILE%\OpenDeckConfig-USB\agent.json`. Keep positional config override. Report the selected path and show missing or invalid config errors before entering the retry loop.
- Retry binding when Windows reports the configured local address is unavailable (WSAEADDRNOTAVAIL, 10049). Wait 1, 2, 4, then up to 5 seconds between attempts. Reset after a successful bind. Treat address-in-use, permission failures, and invalid config as actionable startup errors. Rate-limit repeated waiting messages and identify the expected IP and USB tethering step.
- Keep a healthy listener blocked in accept while no phone is present. When an active socket fails or times out, close it and return to accept. Recreate the listener only when a listener error indicates the local address or network disappeared. Retry interrupted accepts. Report other listener errors with context. Keep one authenticated phone and one serving thread.
- Modify `android/app/src/main/java/dev/opendeck/PinnedConnection.kt` and the paired-session timeout in Rust together. Proposed settings are a 10-second Android ping and a 25-second agent inactivity timeout. Keep the existing Android 1–30 second connection backoff and reset it on successful connect. A long outage can add up to 30 seconds before the next phone attempt. These timers are candidates to verify on hardware.
- Keep `desktop-agent/New-OpenDeckConsoleShortcut.ps1` as the shortcut generator. Document that it creates `OpenDeck Console.lnk` beside the selected executable and launches `conhost.exe`. Verify the shortcut and the explicit LAN config at this checkpoint. A changed USB IP requires restoring the configured IP or regenerating the certificate and pairing to the new address.

## Step 2 · Windows Core Audio and protocol

- Create `desktop-agent/src/audio.rs` and wire it into `desktop-agent/src/main.rs`. Use Core Audio COM interfaces through typed Rust Windows bindings. Retain existing windows-sys uses. If the current bindings lack the required interfaces, add only the required features of the windows crate to `desktop-agent/Cargo.toml` and update `Cargo.lock`. Typed interfaces avoid handwritten COM vtables and add no service or runtime thread.
- Initialize COM in the multithreaded apartment on the existing serving thread on the first audio request. Keep initialization balanced with cleanup, including early error exits. Release interface handles after each operation. Use `IAudioEndpointVolume` for the default multimedia render endpoint. Enumerate active render endpoints and their controllable, non-expired sessions with `IAudioSessionManager2` and `ISimpleAudioVolume`. Exclude sessions without a process owner, such as system sounds. Use executable name with PID as a fallback label. Round native scalar values to whole percentages and preserve mute state on writes.
- Update `protocol/v1.md`. After authentication, send an additive `capabilities` event with `audio_volume_v1` before action readiness. New Android waits for capability on the current socket before sending any volume request. Older Android ignores the event and keeps its current action flow.
- All volume requests carry `v`, `type`, and request `id`. Responses echo `id` and include either the authoritative state or an error. Keep existing handshake authentication and request-size limits.

| Request | Payload | Success response |
| --- | --- | --- |
| volume_master_get | None | volume_master with output_id, percent, muted |
| volume_master_set | output_id, percent | volume_master with updated state |
| volume_mixer_get | None | volume_mixer with a fresh snapshot_id and rows |
| volume_mixer_set | snapshot_id, row_id, percent | volume_mixer_row with snapshot_id and updated row |

- Validate integer percentages from 0–100 on the agent. Return explicit errors for invalid_volume, stale_target, audio_unavailable, partial_write, and unsupported_version. Master writes recheck that output_id still identifies the current default endpoint. A mixer row carries row_id, display_name, percent or null for Mixed, and mute state. When displayed levels differ, send the minimum and maximum as well. Show an explicitly labeled Mixed row with midpoint thumb as a starting position.
- Issue IDs per authenticated connection. Replace the mixer snapshot on refresh and discard it on disconnect or re-pair. Revalidate row membership using process instance identity, endpoint identity and session instance IDs before a group write. If identity or membership changed, reject before writing and request a fresh snapshot. If a native call fails halfway, report partial_write and re-read actual values. If readback fails, show Unavailable until refreshed. Split large snapshots into bounded response frames with the same request ID and publish on Android only when the complete snapshot arrives.
- Keep enumeration and writes on demand in the existing agent. Benchmark command responsiveness during mixer requests before considering separate execution. Verify old and new peer compatibility at this checkpoint.

## Step 3 · Android volume controls and reconnect state

- Modify `android/app/src/main/java/dev/opendeck/DeckViewModel.kt`. Own capability and volume state, correlate replies by request and current socket, and reject superseded snapshot replies. Use a five-second proposed request deadline. After a timeout, re-read state when connected because Windows may already have applied the write. On disconnect or re-pair, clear volume capability, snapshots, pending writes, and any unfinished gesture. Never replay a write.
- Fetch master volume when the current socket advertises capability. Fetch the mixer on opening, explicit Refresh, stale row rejection, or reconnect while the mixer is open. Reuse action readiness messages to re-enable deck buttons. Disable volume sliders until the new connection returns values. On older agents, keep deck controls working and show that Windows volume requires an agent update.
- Modify `android/app/src/main/java/dev/opendeck/DeckActivity.kt` and `android/app/src/main/java/dev/opendeck/ui/DeckScreen.kt`. Put a labeled Master volume slider and percentage below the toolbar. Keep the square button grid independently scrollable. Add an App mixer toolbar entry and keep existing settings and metrics entry points.
- Create `android/app/src/main/java/dev/opendeck/ui/VolumeMixerScreen.kt`. Use a lazy column with one row per process, accessible labels for each slider, Back and Refresh, and clear loading, empty, disconnected and error states. Preserve space for touch targets in landscape. Commit once on release, including accessible slider adjustments. Disable a row while its write is pending. Update the existing DeckScreen preview for changed arguments.

## User build and Galaxy A5 verification

1. Build the Rust agent and Android app. Launch the shortcut with tethering off. Confirm it waits for the configured USB IP. Enable tethering. Verify the phone pairs and a view button executes. Check an explicit LAN config path separately.
2. On a connected deck, unplug USB for about two seconds and reconnect. Repeat after a two-minute outage. Take timings from when the configured IP returns. Proposed targets are within 60 seconds for quick replug and 40 seconds after the long outage. Confirm buttons and volume recover, the agent stays running, and no pending action or write replays.
3. Compare the dashboard slider with Windows master volume. Drag and hold, then release. Confirm only release changes Windows. Repeat with two apps playing, including one routed to another output. Confirm a process with multiple sessions has one row and partial updates show actual values or Unavailable.
4. Close a listed app before dragging its old row, change the default output before releasing the master slider, and unplug during a pending write. Confirm stale targets do not update a replacement app or output. Test both old/new app-agent pairings and malformed or out-of-range writes.
5. Compare release builds before and after under the same Microsoft Flight Simulator scenario and Console Host setup. Warm up, then measure five minutes with the phone paired and untouched, followed by active mixer use. Record agent private working set, average CPU, and Console Host memory separately. Proposed targets are agent private working set at or below 10 MiB, no more than 2 MiB above baseline, and idle CPU averaging below 0.1% of total machine capacity. Record reconnect and command latency alongside the measurements.
