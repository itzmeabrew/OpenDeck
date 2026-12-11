# Intermediate Zoom Out Review
Keep the authenticated v1 request/reply, existing Compose mixer-style route, ViewModel socket and ID checks, and request-scoped reads. Retain baseline values only where possible. Remove mandatory stop frames, cleanup timers, and workers from the first design. Define baseline expiry or reset on reopening. Gate slow providers on measured command latency and simulator overhead before adding concurrency.

- Major: CPU and RAM currently fail together (desktop-agent/src/metrics.rs, Metrics::sample; desktop-agent/src/main.rs, Metrics request arm). Preserve legacy types and all-failure behavior while giving usable readings independent status.
- Major: The initial review's latency and resource concerns remain. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “Check collection duration” and “Measure release agent CPU”.
- Major: Keep transport, timeout, and wire state fixes from the comprehension and critic reviews. Avoid solving them with unsolicited agent sampling. Evidence: metrics-page-plan.md, Collection and scope, “Allow one request in flight”.
