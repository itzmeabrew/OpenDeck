# OpenDeck metrics page

The Metrics button opens a full-screen Compose dashboard for the Windows PC. Fit the default dashboard on the Galaxy A5 in landscape. Keep collection on demand so the agent does no metrics work while the page is closed.

## Layout

| Row | Left | Center | Right |
| --- | --- | --- | --- |
| Top | CPU usage and optional package temperature | GPU usage, optional temperature and fan speed | RAM used / total in GiB and usage percent |
| Bottom | Network receive and send rates | Disk read and write rates | Cooling with CPU and case fan RPM when available |

Use the deck theme, a Back button, a Metrics title, and the existing USB status icon. Use compact bars for CPU, GPU, and RAM. Label network and disk rates and format them consistently in bytes per second with scaled units. Keep cards within the landscape viewport at default text size. Allow vertical scrolling for larger text or multiple GPUs. If no CPU or case fans are supported, leave the sixth slot empty.

Show Measuring while a counter needs a baseline, Unavailable for an unsupported or failed reading, and Disconnected after link loss. Clear readings on disconnect and distinguish a confirmed zero from a missing value. Keep working cards visible when an unrelated collector fails.

## Collection and scope

Request immediately on opening the page or after USB reconnect, then every three seconds while the page is visible, the activity is foregrounded, and the session is authenticated. Allow one request in flight. Stop scheduling on exit or backgrounding and ignore late replies.

Use existing Windows CPU and RAM queries. Aggregate network receive and send across active non-loopback interfaces, including USB tethering. Report physical disk read and write totals. For each GPU, report busiest-engine utilization where available. Use read-only vendor APIs for optional GPU sensors and preserve their units. Label target fan speed as target if that is all the API exposes. CPU package temperature and motherboard fan RPM depend on hardware support. Add those readings only after confirming a suitable source for this PC that fits the agent's resource budget.

## Detailed Implementation Plan

1. Extend the authenticated v1 metrics reply in desktop-agent/src/main.rs and protocol/v1.md. Keep the existing request type, ID, CPU field, and RAM fields. Add optional GPU, network, disk and sensor fields with documented units and reading states. Older replies leave missing cards unavailable.
2. Extend desktop-agent/src/metrics.rs with independent collectors. Retain only required baselines and calculate rates over actual elapsed time. Rebaseline on counter reset, device change, or reconnect. Initialize counter and sensor handles only after a metrics request. Release them on page exit or disconnect, with an idle timeout as fallback when the stop message cannot arrive. Any cleanup timer should be armed only while handles exist. Check collection duration before introducing worker threads.
3. Replace formatted metrics strings in DeckViewModel with typed state. Reuse request ID and socket matching. Cancel the refresh and request timeout on exit, backgrounding, or disconnect. Clear pending state so reconnect starts a fresh request.
4. Replace the dialog in DeckActivity with a Compose MetricsScreen. Route the toolbar button and system Back action to the new page. Render each card independently and keep device labels and units visible when multiple GPUs are present.
5. Validate on the Galaxy A5 and Windows PC. Check landscape fit, larger text, first sample, timeout recovery, unsupported sensors, and USB unplug/replug. Compare readings with Task Manager or vendor tools under load. Measure release agent CPU, memory, and wake-ups with the page closed and open during comparable MSFS runs. Confirm leaving the page stops requests and releases collectors.
