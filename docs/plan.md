# Implementation plan

1. Define module boundaries, transport, authentication, acknowledgement and failure semantics.
2. Build the TLS keyboard shortcut MVP with local profile editing, reconnection and a native allowlist. Verify it with Notepad before attempting game bindings.
3. Add native mouse, media, volume, microphone and lock actions. Add local application and preconfigured script launching, then bounded macros referring to allowlisted action IDs. Review cancellation and failure semantics before macros ship.
4. Benchmark a release build on the gaming PC. Establish an idle baseline, test the paired case and repeat gaming runs. Optimize based on measurements.
5. Evaluate USB tethering, SimConnect, OBS, on-demand telemetry, foreground profile switching, plugins and an optional configuration editor as independent extensions.

## Benchmark procedure

Build in release mode on the target Windows PC. Record executable size with `(Get-Item .\desktop-agent\target\release\opendeck-agent.exe).Length`. Record Windows version, hardware, build, and network conditions. Use PerfMon or Windows Performance Recorder from outside the agent.

- Sample process working set, private bytes and CPU time for at least five minutes with the agent listening and no client. Repeat with the phone connected and untouched. Report median and peak memory, total CPU time, duration and wake-ups per second from an ETW CPU trace. Compare against the 3–10 MB RAM and 1–5 MB size targets, and report connected and disconnected numbers separately.
- Record tap-to-acknowledgement times for 100 presses on Wi-Fi and report median, p95 and failed or timed-out requests.
- Run the same MSFS flight scenario at least three times with the agent stopped and three times with the phone connected. Alternate the order. Keep aircraft, route, weather, traffic and graphics settings fixed. Compare median frame times and 1% lows against baseline variation before claiming no measurable impact.

Record measured values with the build and hardware. The targets are acceptance criteria and require measurements.
