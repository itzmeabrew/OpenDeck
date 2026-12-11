# OpenDeck metrics page

The current CPU/RAM dialog offers limited visibility while flying. Open a full-screen landscape dashboard from the deck so the phone can show Windows load during Microsoft Flight Simulator (MSFS). Scope is one authenticated controller and live readings. History, background recording, fan control, and elevated sensor services are out of scope.

## Layout and behavior

| Row | Left | Center | Right |
| --- | --- | --- | --- |
| Top | CPU usage and optional package temperature | Busiest-engine GPU usage, optional temperature and fan speed | RAM used / total in GiB and usage percent |
| Bottom | Network receive / send | Disk read / write | Cooling with CPU/case fan RPM when supported |

Reuse the deck theme, Back behavior, and USB status icon. Use compact usage bars and labeled rates. The five core cards fit without scrolling at default Galaxy A5 landscape settings. Permit vertical scrolling for larger text and extra GPU rows. Keep Cooling hidden unless the agent reports at least one supported fan. Keep the card visible on temporary sensor failure.

When visible, foregrounded and authenticated, request immediately and then every three seconds. On reconnect or foreground resume, restart immediately. Allow one tracked request, with a five-second timeout. A timeout clears readings to Unavailable and retries on the next eligible tick. Disconnect clears readings and shows Disconnected. Leaving or backgrounding stops polling and discards pending replies. A request already sent can finish. State precedence is Disconnected, request failure, then each reading's own state. Show confirmed zero as zero.

## Design choice and risks

Use Compose because the deck and mixer already use it. An XML screen would add separate layout and navigation work. Keep request/reply polling so closing the page stops sampling without a subscription or stop frame. Continuous push would need subscription state and agent timers. Start with bounded inline reads. The single blocking session also handles actions and heartbeats, so a slow collector must pass the timing gate below before shipping.

CPU and RAM ship first. Add network, disk, and GPU usage in independently measurable increments. GPU temperatures and fans depend on vendor support. CPU package temperature and motherboard fans require a confirmed source on this PC. Defer any provider that requires elevation, a new service, continual sampling, or fails the benchmark gate.

## Detailed Implementation Plan

### 1. Wire contract and legacy behavior

Keep the inbound JSON exactly unchanged: v=1, type=metrics, id. Older parsers reject unknown fields. Preserve the documented paired-upgrade requirement for pre-metrics agents. The app can still use CPU/RAM-only replies from existing metrics agents. The extended agent keeps cpu_percent (number or null), memory_used_bytes and memory_total_bytes (integers when available). Omit the memory pair on memory read failure. Preserve metrics_unavailable when all collectors fail. Keep unsupported_version unchanged.

Add optional readings in the same response: cpu_temperature_c, network_rx_bytes_per_second, network_tx_bytes_per_second, disk_read_bytes_per_second, disk_write_bytes_per_second. Each is an object with state set to ready, measuring, unsupported, or unavailable. Include a finite nonnegative numeric value only when ready, except temperature may be signed. An omitted extended field means unsupported. A legacy null CPU means measuring. Extended responses use optional cpu_state and memory_state with the same state values to distinguish warm-up and failures.

Add optional gpus (array of up to eight rows with id, name, utilization_percent, temperature_c, and optional fans) and cooling_fans (array). Fan rows carry id, label, speed and unit (rpm or percent), plus kind (measured or target). Speed and GPU values use the same reading object. Omitted cooling_fans means no supported fans. Include known fan rows with unavailable speed on a failed read. Cap each fan array at eight and labels at 64 UTF-8 bytes. Check the complete frame against the existing limit. Prefer core readings if extended rows exceed it.

### 2. Windows collectors

- Keep GetSystemTimes and GlobalMemoryStatusEx, with separate failure handling. Use GetIfTable2 and FreeMibTable for supported operational non-loopback adapters keyed by interface LUID. Sum matched RX/TX changes over monotonic elapsed time. USB tethering is included. Label these adapter totals because virtual adapters can include overlapping traffic.
- Evaluate native Windows PDH PhysicalDisk read/write throughput and GPU Engine utilization. For disks use the PhysicalDisk total instance, with rates for the sample interval. For GPUs group engine values by adapter LUID, sum contributing process values for the same physical engine and report that adapter's maximum engine value, capped at 100%. Treat missing counters or invalid samples as unsupported or unavailable. Verify the driver exposes the required counter instances before shipping.
- Keep numeric baselines and timestamps per connection. Discard on reconnect, invalid delta, counter reset, identity change, or sample gap over 10 seconds. New series warm up rather than reporting false zero. Open and release native handles within each request. Prototype how to obtain raw counter samples across request-scoped PDH queries before enabling disk/GPU readers. Defer providers that require persistent queries or cannot deliver valid samples without sleeping in a request.
- For supported GPUs, evaluate NVIDIA NVML or AMD ADLX on the target hardware. Label intended speed as target and retain vendor units. Admit motherboard sensors only after confirming a user-session API. Release provider resources after each request. Remove routine per-sample console output.

### 3. Android implementation and scope

- Modify android/app/src/main/java/dev/opendeck/DeckActivity.kt and DeckViewModel.kt. Add android/app/src/main/java/dev/opendeck/ui/MetricsScreen.kt. Follow the mixer route and BackHandler pattern. Save the selected page across activity recreation. Activity owns visible/foreground polling, ViewModel owns typed readings, request IDs, socket identity and timeout.
- Cancel the previous polling callback and pending metrics tracking when the screen stops. Reopening, activity recreation, or authenticated socket replacement starts with a fresh ID when eligible. Reject old socket and old request replies before writing any state. A timeout never closes a working connection.
- Modify desktop-agent/src/main.rs, desktop-agent/src/metrics.rs, desktop-agent/Cargo.toml (and Cargo.lock if dependencies change), protocol/v1.md and docs/architecture.md. Enable only required Windows bindings. Update existing android/app/src/test/java/dev/opendeck/DeckActivityTest.kt and VisualBaselineTest.kt for the Compose route and landscape layout.

### 4. Build checkpoints and verification

1. Build the Android route with legacy CPU/RAM. Run the Android unit suite with `gradle :app:testDebugUnitTest` from android. Check navigation, five-card default landscape fit, larger-text scrolling, reconnect, background/exit, five-second timeout, and late reply rejection on the Galaxy A5.
2. Build the Rust release with `cargo build --release --manifest-path desktop-agent/Cargo.toml` from the root. Add collectors one at a time. Check old app with new agent and new app with CPU/RAM-only agent. Cover first sample, zero, wrap/reset, interface changes, partial failure, configured bounds, and unsupported readings. Compare against Task Manager/vendor tools using comparable sample intervals.
3. Run the existing release benchmark in docs/plan.md. Include agent and console host separately. Compare agent stopped, connected with page closed, and connected with page open. Use at least five-minute resource traces and three matched MSFS runs per condition. Keep route, scenery, weather, traffic and graphics fixed. Time 100 comparable tap acknowledgements with page closed and open over USB.
4. Proposed admission gates for this PC: closed-page metrics calls and timers must be zero after any in-progress request completes. Retain repository RAM and executable targets. Connected page-open CPU delta should be at most 0.5 percentage points of total CPU, private-byte delta at most 2 MiB, ETW wake-up delta at most two per second, and tap-to-ack p95 increase at most 25 ms with zero timeouts. Target collection p95 at most 25 ms and no observed sample over 100 ms. Require MSFS median frame time and 1% lows to remain within matched baseline variation. These are proposed checks, not measured results. Defer the failing optional provider before considering a worker. Native calls have no guaranteed cancellation deadline in this design.
