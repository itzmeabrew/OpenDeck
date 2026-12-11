# OpenDeck dashboard plan review

**Verdict: revise before implementation.** The current Android app already has the core dashboard. The plan needs to define the visual improvements, state behavior and layout limits before code changes begin.

| Priority | Finding and proposed change | Evidence |
| --- | --- | --- |
| Blocker | Make the plan self-contained. Remove the reference to prior answers. Record Compose and on-demand metrics as current baseline and distinguish assumptions from approved choices. Describe what the existing dashboard makes hard to see or use. | [Plan](dashboard-plan-review-input.md), “Create a landscape control deck” and “Your answers above.” [DeckActivity.kt](../android/app/src/main/java/dev/opendeck/DeckActivity.kt#L43), [DeckScreen.kt](../android/app/src/main/java/dev/opendeck/ui/DeckScreen.kt#L61). |
| Major | Separate connection status, action readiness and last execution outcome. Keep request ID correlation. Define when results clear and how concurrent actions display. Use an explicit unknown outcome if acknowledgement times out or the connection drops. Never replay automatically. A positive acknowledgement means Windows accepted the input batch. | [Plan](dashboard-plan-review-input.md), “Show connection status clearly” and “success and failure states.” [DeckViewModel.kt](../android/app/src/main/java/dev/opendeck/DeckViewModel.kt#L87), [protocol](../protocol/v1.md#L16). |
| Major | Define grid behavior for dense profiles. Use the saved column count as a maximum, reduce visible columns where necessary and keep the grid scrollable. Aim for at least 48 dp touch targets. Make full labels accessible and define font scaling and wrapping behavior. Give tiles unique keys even when two tiles share an action ID. | [Plan](dashboard-plan-review-input.md), “large, readable action tiles” and “configured column count.” [DeckConfiguration.kt](../android/app/src/main/java/dev/opendeck/DeckConfiguration.kt#L40), [DeckScreen.kt](../android/app/src/main/java/dev/opendeck/ui/DeckScreen.kt#L107). |
| Major | Define on-demand metrics as sampling only while the metrics dialog is visible and the agent is connected. Keep Metrics and Settings discoverable alongside profile selection. | [Plan](dashboard-plan-review-input.md), “Keep settings and metrics easy to reach” and “metrics remain on demand.” [DeckActivity.kt](../android/app/src/main/java/dev/opendeck/DeckActivity.kt#L30), [DeckViewModel.kt](../android/app/src/main/java/dev/opendeck/DeckViewModel.kt#L116). |
| Major | Make the phone acceptance checks observable. Cover unpaired, connecting, reconnecting, terminal errors, ready, pending, acknowledgement, rejection and unknown outcomes. Check long labels, enlarged text, eight columns, duplicate action IDs and a large scrolling profile. Verify TalkBack labels and status announcements. Assign build and Galaxy A5 checks explicitly. | [Plan](dashboard-plan-review-input.md), “Verify the design on the phone.” [DeckActivityTest.kt](../android/app/src/test/java/dev/opendeck/DeckActivityTest.kt#L24). |

Record a short rationale for the Compose and metrics defaults. Keeping the current Compose screen avoids a UI rewrite. Keeping telemetry in its dialog reduces requests and leaves more room for controls. Treat either default as open if the user has not approved it.

## Traceability

| Consolidated action | Stage findings |
| --- | --- |
| Make the brief self-contained | Z1, C1, D1, S1, S2, W1, W2, I1 |
| Separate connection and action feedback | Z2, C2, D2, S3, W1, I2 |
| Define layout and tile identity | Z3, C4, D3, S3, W1, I3 |
| Specify metrics behavior | Z1, C3, D4, I4 |
| Set verification criteria and ownership | Z4, C5, S4, W2, I5 |

Stages 5–8 completed with independent reviewers. Stage 9 was not run because the target has no detailed implementation section. This was a source review. No build, rendered UI inspection or Galaxy A5 test ran.

[Initial zoom out](zoom_out_report.md) · [Comprehension](comprehension_report.md) · [Critics](critic_report.md) · [Intermediate zoom out](intermediate_zoom_out_report.md)
