# Stage 8 · Intermediate zoom out

- I1 · Blocker. State the design goal and current Compose and metrics baseline. A short trade-off is enough. An XML migration or a new architecture would expand scope.
- I2 · Major. Fix result semantics before visual polish. Keep the current correlation and reconnect logic. Handle timeout, lost connection and pairing changes without implying an outcome or replaying actions. Use transient action feedback rather than persistent history.
- I3 · Major. Fit columns to available room, keep the stored preference and use placement keys for repeated action IDs. Specify readable label behavior and accessible touch and focus behavior.
- I4 · Major. Use the current dialog lifecycle for telemetry. Poll when shown, send only while connected and remove scheduled work on dismissal or backgrounding. Avoid a new scheduler.
- I5 · Major. Give the user clear build responsibilities. Assign the Galaxy A5 check and focus it on layout, accessibility, acknowledgement, rejection, disconnect and metrics lifecycle.

All assigned sources and earlier reports were readable.
