# OpenDeck dashboard plan

## Problem and scope

During a flight, the operator needs to find a shortcut at a glance, tap it reliably, and see whether Windows accepted it. The current landscape deck already has profiles, a grid, Settings, Metrics and haptics. One status line mixes connection events and shortcut feedback. Tiles have fixed heights, and dense profiles can make labels and touch targets too small.

Keep the existing Compose activity, ViewModel and WebSocket client. Refresh the dashboard using the current profile data and secure pairing. Keep metrics on demand so they take no grid space and send no requests while closed. The Rust agent, protocol, stored profile format and pairing validation are outside this change.

## Dashboard behavior

- Use a dark, high-contrast landscape layout with a compact toolbar for profile selection, connection status, Metrics and Settings. Give the grid most of the screen. Allow the status to wrap below the toolbar when space is tight. Keep long profile names from crowding out utility controls.
- Show unpaired, connecting, connected, reconnecting and connection errors independently of tile feedback. Direct unpaired users and users with token, certificate or address errors to Settings. Keep connection status legible without color.
- Enable a tile only when connected, the agent reports its action ready, and the action has no pending request. Show unavailable and sending distinctly. Show the last result as acknowledged, rejected or failed, or execution unknown. An acknowledgement means Windows accepted the input batch. Timeout or a lost connection before acknowledgement leaves execution unknown and never triggers automatic replay.
- Treat the saved column count as an upper limit. Reduce visible columns as needed to preserve readable labels and at least 48 dp touch targets. Let tiles grow with text and scroll the grid vertically. Preserve full accessible labels and expose state through text or semantics. Duplicate placements of one action share its execution state.
- Open Metrics on tap. Request an immediate sample and refresh every three seconds while the dialog is visible and connected. Show waiting, CPU sampling, unavailable and disconnected states. Stop on dismissal or when the app leaves the foreground.

## Detailed Implementation Plan

1. **Separate connection state from execution state in `DeckViewModel.kt`.** Give the dashboard a typed connection status and an action-keyed map for the latest result. Keep readiness and pending requests independent. Map the existing connection and failure callbacks to connection states. Preserve the existing retry schedule and stale-socket checks.
2. **Resolve results through the existing request map.** On send, clear the previous result for that action and mark it pending. On acknowledgement, remove the matching request and record the outcome against its action ID. Ignore unknown or late acknowledgements. On the existing five-second timeout or a connection drop, mark unresolved sends as execution unknown before clearing pending. When changed pairing replaces a live socket, discard old completed feedback and mark its outstanding sends unknown. Keep at most the latest result per configured action, prune removed actions on profile save, and clear feedback when the ViewModel is recreated. Allow different actions to be pending independently.
3. **Update the Compose screen in `ui/DeckScreen.kt`.** Create a compact profile control, persistent connection status and visible utility controls. Use shared surface, text and state colors. Render icon, label and feedback separately with readable contrast, a pressed state, and enough room for enlarged text. Preserve haptics for accepted taps. Add descriptive labels to icon-only controls and polite announcements for connection changes and new action results. Confirm status can be read without relying on color.
4. **Size the lazy grid from usable width.** Include gutters and padding in the available-width calculation. Limit the visible columns by both the saved preference and the width needed for a usable tile. Keep a single-column fallback and vertical scrolling. Use profile and placement identity for grid keys, so repeated action IDs do not collide. Continue to use action ID for readiness, send gating and feedback.
5. **Wire the refreshed toolbar through `DeckActivity.kt`.** Keep the existing Settings flow and metrics dialog. Reuse the metrics lifecycle, including dismissal and background cleanup. Keep waiting and unavailable states explicit and avoid displaying a stale sample as current after a disconnect. Confirm that closed metrics sends no requests.
6. **Review the Compose preview and existing smoke coverage.** Preview a dense landscape profile with long labels and mixed states. Keep the Settings and Metrics entry-point assertions aligned with the final labels. Use the checks below for the runtime behavior.

## Build and Galaxy A5 checks

The user runs the build, existing tests, and device checks. From `android/` on Windows, use `.\gradlew.bat assembleDebug testDebugUnitTest`, or run the equivalent from Android Studio.

| Check | Pass condition |
| --- | --- |
| First run and reconnect | Settings is reachable when unpaired. Connecting, reconnecting and terminal pairing errors remain distinguishable. Eligible tiles become available again after reconnect and readiness updates. |
| Normal shortcut | An eligible tap gives haptic feedback, enters sending, and shows acknowledgement or an explicit failure on that action. A second tap on the pending action cannot send again. Different actions update independently. |
| Lost or delayed reply | Disconnect with a request pending, or test a delayed acknowledgement if available. The tile shows execution unknown, a late reply cannot change that result, and reconnect sends no replay. |
| Dense or repeated controls | Test an eight-column profile, long labels, repeated IDs, large text and a profile long enough to scroll. The toolbar stays reachable. Tiles remain usable with at least 48 dp targets. Repeated placements mirror state and the grid does not crash. Saved columns remain intact. |
| TalkBack and contrast | Controls announce their names and states, action results are understandable without color, and large text does not hide Settings or Metrics. |
| Metrics lifecycle | Metrics opens and shows waiting or current readings. Dismissing or backgrounding stops requests. Disconnect shows disconnected rather than an old reading. |

Review basis: [consolidated EGM report](consolidated_review_report.md). The [original review input](dashboard-plan-review-input.md) records what the reviewers evaluated.
