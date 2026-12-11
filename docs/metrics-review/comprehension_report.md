### What this proposes

The Metrics button opens a full-screen landscape dashboard on the Galaxy A5 for the connected Windows PC, with six card positions and independent reading states. While that screen is visible, foregrounded, and authenticated, it requests metrics immediately and then every three seconds with one request in flight. The Android app will render typed readings, while the Windows agent will add optional collectors to the existing v1 reply and release collector handles when the dashboard closes or the link drops.

### How the existing system works, per this document

DeckActivity currently shows metrics in a dialog, and DeckViewModel holds formatted metrics strings. The authenticated v1 protocol already has a metrics request and reply with an ID, CPU and RAM fields, and the app already matches replies by request ID and socket. The plan also refers to existing Windows CPU and RAM queries, a deck theme, and a USB status icon.

### Findings

- Major, lines 3, 18, 24–26. The stop message, background cleanup, and behavior for a sample in progress are undefined.
- Major, lines 14, 18, 24–26, 28. Timeout display, retry timing, and the treatment of old values are undefined.
- Major, lines 12, 14, 20, 24. Missing fields cannot distinguish an unsupported Cooling card from a temporarily failed one.
- Major, lines 20, 25, 28. Sensor admission and idle overhead lack comparison baselines and decision thresholds.
- Nit, lines 20, 27. Define busiest engine precisely and label it as such.
- Nit, line 28. Expand Microsoft Flight Simulator and state which benchmark conditions to hold fixed.
