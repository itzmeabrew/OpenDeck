# Stage 7 · Critic review

- D1 · Blocker. Define the operator problem, scope, code boundaries and decision rationale. The draft lists UI changes and points to missing answers. Compare retaining Compose with restoring XML, and dialog sampling with always-visible telemetry, against the user's constraints.
- D2 · Major. Specify independent connection and action states, result lifetime, stale responses, pairing and TLS errors, unknown execution, and no automatic replay.
- D3 · Major. Define layout and accessible behavior for dense profiles, enlarged text, long names, and repeated action IDs. Keep rendering identity separate from execution identity.
- D4 · Major. Define metrics start and stop, loading, stale data and errors. Preserve existing profile data and validated pairing behavior.
- S1 · Major. Add problem, scope, proposed changes and risks sections so a reader can locate decisions and distinguish baseline from new work.
- S2 · Major. Record the Compose and metrics decisions or mark them open. Explain their trade-offs.
- S3 · Major. Include unknown execution and layout limits in the risk and acceptance sections.
- S4 · Nit. Separate observable verification from test ownership.
- W1 · Major. Use acknowledgement, rejection or execution failure, and execution unknown as distinct terms. Define whether configured columns are a maximum. Replace the reference to prior answers.
- W2 · Nit. Describe a refresh of the existing deck. Replace vague visual goals with observable checks and name the tests the user will run.
