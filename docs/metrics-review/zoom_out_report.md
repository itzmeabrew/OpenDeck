# Initial Zoom Out Review
- Major: Inline native calls can block action acknowledgements and heartbeats. Set a responsiveness budget and defer slow providers. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “Check collection duration”; architecture.md, “It sleeps in socket reads”.
- Major: The stop frame and idle cleanup are undefined. Prefer tightly scoped reads where practical. Retained handles need capability negotiation and a deadline independent of heartbeats. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “idle timeout as fallback”; protocol/v1.md, “Metrics are sampled once per request”.
- Nit: Reuse the existing Compose mixer routing pattern. Correct stale Android architecture text during implementation.

## Inventive Catalyst
Segment slow providers into one lazy worker with a bounded queue and partial fallback only if required. Scoped handles avoid lifecycle signaling when setup costs allow. Retained handles require a separate lease. No false compromise detected.
