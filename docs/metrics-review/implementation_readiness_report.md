# Implementation Readiness Review

The reviewed draft fails readiness. Findings below refer to the draft before remediation.

- Blocker, readiness and codebase: Define exact v1 fields, statuses, legacy behavior, and cleanup. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “optional GPU, network, disk and sensor fields” and “idle timeout as fallback”; protocol/v1.md, “Invalid messages close the connection”.
- Blocker, readiness and codebase: Name native collectors, group identities, baseline rules, handle ownership, and a latency gate. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “Check collection duration”; architecture.md, “It sleeps in socket reads”.
- Major, readiness and codebase: Pin Android request ownership, foreground, recreation, timeout and late reply transitions. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “Cancel the refresh and request timeout”.
- Major, readiness and codebase: List file scope and buildable checkpoints. Existing dialog and visual baseline checks need updates. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “Replace the dialog”.
- Major, all reviewers: Define reproducible layout, behavior, and MSFS pass criteria, including console overhead and action latency. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “Measure release agent CPU, memory, and wake-ups”.
- Nit, style: Name legacy JSON fields exactly. Evidence: metrics-page-plan.md, Detailed Implementation Plan, “CPU field, and RAM fields”.
