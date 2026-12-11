# Notibridge

Mirrors Android notifications between phones and Android TV over your local network
(mDNS + TCP), falling back to Bluetooth (RFCOMM) when no shared network is reachable.
Everything is AES-256-GCM encrypted with a key derived from a passphrase you share between
your devices. No servers, no accounts, no analytics.

## Features
- One universal APK (phone and Android TV launcher). Android 8.0+ (minSdk 26)
- Four tabs (Home, Notifications, Connection, About), per-device toggles, per-app choice, notification or on-screen pop-up display with configurable position (for TVs that block notifications)
- Test-notification button, live LAN peer count, and per-app choice of what gets shared
- Small, minified release build

## Install
Download the latest APK from the **Releases** page and install it on each device.
Official releases are signed with one permanent key, so updates install over older versions.
Verify yours in the app under **About** against this fingerprint:

```
SHA-256: 78:E0:B4:1F:AD:6C:BA:75:3E:3C:F5:16:06:63:A2:F0:5C:58:B5:D5:D3:59:04:A4:EB:0D:34:99:9A:F6:3C:21
```

## Use
1. Open the app on each device and set the same passphrase (use **Generate** on the first one).
2. Grant notification access, then notification/Bluetooth permissions (see the checklist).
3. Turn on **Bridge on** and press **Send test notification**.
For Bluetooth fallback, pair the devices in system settings first.

## Build from source
```
gradle assembleRelease
```
Needs JDK 17 and the Android SDK. Without the maintainer's keystore the build is signed with
the standard debug key, so your build installs as a separate-signature copy. Push to GitHub and
the included workflow builds it for you.

## Signing (maintainer notes)
The permanent keystore is never committed. CI restores it from the `KEYSTORE_BASE64` repository
secret and fails if its fingerprint differs from the one above. Tags starting with `v` publish a
GitHub release from the permanent-key build.

## License
GPL-3.0-or-later. Copyright (C) 2026 RiftOpt. See `LICENSE` and `NOTICE.md`.
