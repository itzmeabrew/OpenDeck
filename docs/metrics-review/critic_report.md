# Critic Review
- Design, Major: Protect command and heartbeat latency. Evidence: metrics-page-plan.md, Collection and scope, “Use read-only vendor APIs”; architecture.md, “one authenticated phone at a time”.
- Design, Major: Define wire states, timeout recovery, and behavior with agents that reject unknown requests. Evidence: metrics-page-plan.md, Layout, “Show Measuring”; protocol/v1.md, “Invalid messages close the connection”.
- Design, Nit: Define transport-neutral reconnect and clarify interface scope and physical disk interval rates. Evidence: metrics-page-plan.md, Collection and scope.
- Structural, Blocker under the feature-spec rubric: Record alternatives and trade-offs for Compose reuse and polling. Evidence: metrics-page-plan.md, opening paragraph; architecture.md, Android directory row.
- Structural, Major: State the user problem, non-goals, scaling bounds, and compatibility risks. Evidence: metrics-page-plan.md, opening paragraph and Collection and scope.
- Style, Major: Limit the closed-page guarantee to sampling and give sensor admission a measurable gate. Evidence: metrics-page-plan.md, opening paragraph and Collection and scope.
- Style, Nit: Name authenticated WebSocket reconnect and consolidate viewport-fit criteria. Evidence: metrics-page-plan.md, Layout and Collection and scope.
