# We-Secure

Offline-first Android device audit and spyware-risk inspection app built with **Flutter**, **Kotlin**, and **Pigeon**.

> **Honest Scope:** We-Secure helps you inspect installed apps, install sources, sensitive permissions, and device security settings on your phone. It **cannot** block all attacks, detect all spyware, or replace OS security updates. Unchecked or OS-restricted checks are always shown as **Not checked**.

---

## Latest Release

- **Latest Version:** `v1.0.0+4` (GitHub Releases)
- **Download Latest APK:** [Download from Latest Release](https://github.com/koushik4475/we-secure/releases/latest)
- **v1.0.0+3 Archive:**
  - [app-release.apk](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B3/app-release.apk)
  - [app-release.apk.sha256](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B3/app-release.apk.sha256)

### Verify APK Checksum
```bash
sha256sum -c app-release.apk.sha256
```

### In-App Update Notifications
GitHub builds check `https://api.github.com/repos/koushik4475/we-secure/releases/latest` over HTTPS and notify you on the **Home** and **Settings** screens whenever a newer signed release is published.

---

## Features (Current Build)
- **Quick & Complete Device Audit:** Checks user apps (`QS-1`), Accessibility / Notification / Device Admin (`QS-2`), Screen Overlay & All-Files (`QS-3`), Install Source (`QS-4`), Device Security Settings (`QS-5`), Camera/Mic/Location/Background Location (`QS-6`), Media/Files (`QS-7`), SMS/OTP risk (`QS-8`), and newly gained powerful accesses (`AL-3`).
- **Clear Findings & Safety:** Severity (`Critical` / `High` / `Medium` / `Low`) with icon + label, confidence (`Confirmed` / `Likely` / `Possible`), direct **Open Fix in Settings**, **Trust app** (re-flagged if certificate or permissions change), and a **Not checked** section for any unavailable check.
- **Local-Only Storage:** Findings stay on your device in Kotlin-owned SQLite (`allowBackup="false"`), with one-tap **Delete all app data**.

---

## Development & Verification
```bash
flutter pub get
dart run pigeon --input pigeons/we_secure_api.dart
flutter analyze --no-pub
flutter test --no-pub
cd android && ./gradlew testDebugUnitTest
```
