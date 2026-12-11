# Android Open Accessory probe

Unlock the Galaxy A5 (2016), connect it over USB and select File transfer. The probe targets the Samsung USB ID observed in this mode, `04e8:6860`. Disconnect any other Samsung devices with that ID.

Run from the repository root with a Rust MSVC toolchain and C++ build tools.

```powershell
cargo run --manifest-path desktop-agent/tools/aoa-probe/Cargo.toml
```

The probe sends only the AOA version query. It does not switch USB modes, install drivers or issue OpenDeck commands. It uses vendored libusb in a separate test executable. The production agent does not depend on it.

- **Phone answered with version 1 or 2.** The stock firmware answered the probe. The next test is entering accessory mode and exchanging bytes with a test APK.
- **Windows USB open failed.** The current Windows driver or permissions may block user-mode access. This result does not establish whether the phone supports AOA. Leave the working File transfer binding in place until the driver path is understood.
- **AOA GET_PROTOCOL failed.** Windows opened the device, but the query did not complete. The reported error distinguishes a timeout or rejected transfer from a successful response.
