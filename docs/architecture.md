/# Architecture

OpenDeck runs in the logged-in Windows user's interactive session. The Android app renders a locally configured landscape grid. A button press sends an action ID over TLS WebSocket. The agent authenticates the connection, looks up the ID in its local configuration, invokes the action through a Rust trait and acknowledges the result.

| Directory | Responsibility |
| --- | --- |
| android/ | Kotlin app with XML views, profiles, local settings and connection state |
| desktop-agent/ | Windows console executable, local allowlist, TLS and native action dispatch |
| protocol/ | Versioned wire contract |
| docs/ | Architecture, setup and release plan |

The desktop agent uses a blocking TCP listener and serves one authenticated phone at a time. It sleeps in socket reads between events. Handshakes have an inactivity timeout. Android advertises a 10-second heartbeat and sends WebSocket pings at that interval. The agent closes an inactive advertised connection after 25 seconds. Older phones retain the 75-second timeout. Android retries with capped backoff. Actions are never queued across reconnections. The Android ViewModel owns connection and profile state and keeps it across activity recreation.

The metrics screen requests a CPU and physical memory sample every three seconds while visible. The agent uses Windows APIs to collect each sample and maintains the preceding CPU counters for the connection. No metrics are collected while requests stop. The first CPU result is unavailable until another sample arrives.

Rustls uses the ring backend for TLS without OpenSSL or an async runtime. Tungstenite handles framing and the upgrade, Serde handles JSON, and windows-sys supplies Win32 SendInput bindings. The APK uses RecyclerView, AndroidX ViewModel and OkHttp. The certificate is pinned using the platform TLS trust manager interface, and OkHttp still verifies the hostname. No extra pairing service or certificate-parser dependency is required.

## Shortcut execution

```mermaid
sequenceDiagram
    actor User
    participant Phone as Android app
    participant Agent as Rust Windows agent
    participant Windows as Windows input queue

    User->>Phone: Enter agent URL, certificate fingerprint, and pairing token
    Phone->>Agent: Verify TLS pin and hostname, then upgrade with bearer token
    Agent-->>Phone: Accept connection and publish ready action IDs
    User->>Phone: Tap Insert A
    Phone->>Agent: Execute insert-a with request ID
    Agent->>Agent: Look up action ID in local allowlist
    Agent->>Windows: SendInput key-down and key-up events
    Windows-->>Agent: Return number of accepted events
    Agent-->>Phone: Send execution acknowledgement with same request ID
    Phone-->>User: Show execution result
```

## Setup

For USB tethering, enable it on the phone and identify the Windows USB network adapter's IPv4 address using `ipconfig`. Use that address as the listen address and certificate IP when creating the configuration below. The phone must connect to that same address. After enabling tethering, check that Windows still uses its intended internet connection for MSFS. If the adapter address changes after reconnecting, recreate the certificate and update the URL and fingerprint on the phone. Tethering persistence and routing depend on the device and Windows configuration.

1. On Windows, install a Rust toolchain with the MSVC C++ build tools. In PowerShell 7.2 or later, create a new private folder and run `desktop-agent/New-OpenDeckConfig.ps1 -Directory <folder> -DnsName <pc-hostname> -ListenAddress <pc-lan-ip>:8765`. Use a hostname the phone can resolve. The script also puts the IPv4 address in the certificate, so connecting directly to that address works.
2. Build using `cargo build --release --manifest-path desktop-agent/Cargo.toml`. Run `desktop-agent/target/release/opendeck-agent.exe <folder>/agent.json` in the interactive session. If Windows Firewall blocks it, allow the chosen TCP port for the private network and restrict the rule to the local network or phone.
3. Open `android/` in Android Studio with JDK 17 and Android SDK 35, or run `gradle :app:assembleDebug` from that directory with Gradle 8.9 installed. Install the debug APK from `android/app/build/outputs/apk/debug/` via USB debugging. The app supports API 24 and higher.
4. On the phone, enter the printed wss URL, certificate fingerprint and pairing token, then save. Transfer these values privately. Open Notepad on the PC and tap **View 1** to check that `1` appears and the phone displays an acknowledgement. Then focus MSFS to use your view bindings.
5. For optional startup, add a shortcut to the executable with the absolute configuration path as its argument in `shell:startup`. To revoke a phone, replace the token in agent.json, restart the agent and update only the intended phone.

For an existing Windows configuration, merge these entries into `shortcuts` in your active `agent.json` and restart the agent. Keep your existing certificate and pairing token. The values are top-row digit keys.

```json
{
  "view-1": [49],
  "view-2": [50],
  "view-3": [51],
  "view-4": [52],
  "view-5": [53],
  "view-9": [57],
  "view-0": [48]
}
```

The agent is a Windows console executable. With no arguments it loads `%USERPROFILE%\OpenDeckConfig-USB\agent.json`. Pass a configuration path as an argument to use a different location. The console reports connections, action results and metrics requests. Closing the window stops the agent. A console window and its output consume some memory and CPU, especially when metrics are displayed. Measure the complete process and console overhead using the benchmark procedure.

To open the agent in Windows Console Host, run `.\desktop-agent\New-OpenDeckConsoleShortcut.ps1` from the repository root after building the release EXE. Double-click `OpenDeck Console.lnk` beside the EXE. The shortcut starts `conhost.exe` explicitly. Opening the EXE itself uses your Windows default terminal.

The script generates a random bearer token and a self-signed certificate with a one-year lifetime. Keep the configuration and private key in a folder accessible only to the logged-in user. Regenerating the certificate requires updating the phone's pin. The app stores the token in its private preferences with backups disabled and does not log it. The MVP assumes a trusted physical pairing channel and one paired controller. Actions use local virtual-key definitions. Windows integrity rules can block input to elevated apps and games may handle synthetic keyboard input differently.
