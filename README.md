# We-Secure

Offline-first Android device audit and spyware-risk inspection app built with **Flutter**, **Kotlin**, and **Pigeon**.

> **Honest Scope:** We-Secure helps you inspect installed apps, install sources, sensitive permissions, and device security settings on your phone. It **cannot** block all attacks, detect all spyware, or replace OS security updates. Unchecked or OS-restricted checks are always shown as **Not checked**.

---

## Latest Release

- **App Version (`pubspec.yaml`):** `1.0.3+13`
- **Latest Published Release:** [GitHub Releases (`/releases/latest`)](https://github.com/koushik4475/we-secure/releases/latest)
- **v1.0.2+8 Archive:**
  - [app-release.apk](https://github.com/koushik4475/we-secure/releases/download/v1.0.2%2B8/app-release.apk)
  - [app-release.apk.sha256](https://github.com/koushik4475/we-secure/releases/download/v1.0.2%2B8/app-release.apk.sha256)
- **v1.0.0+5 Archive:**
  - [app-release.apk](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B5/app-release.apk)
  - [app-release.apk.sha256](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B5/app-release.apk.sha256)
- **v1.0.0+4 Archive:**
  - [app-release.apk](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B4/app-release.apk)
  - [app-release.apk.sha256](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B4/app-release.apk.sha256)
- **v1.0.0+3 Archive:**
  - [app-release.apk](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B3/app-release.apk)
  - [app-release.apk.sha256](https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B3/app-release.apk.sha256)

### Verify APK Checksum
```bash
sha256sum -c app-release.apk.sha256
```

### In-App Updates & One-Tap Update & Install
The app checks `https://api.github.com/repos/koushik4475/we-secure/releases/latest` over HTTPS and surfaces a newer release only when the stable release tag and both expected release assets (`app-release.apk` and `app-release.apk.sha256`) match. **One-Tap Update & Install** downloads both assets, verifies the downloaded APK's **SHA-256** digest against `app-release.apk.sha256`, and verifies the downloaded APK's **signing certificate** matches the installed We-Secure build before handing the APK off to Android's package installer via `REQUEST_INSTALL_PACKAGES` (you must allow "Install unknown apps" for We-Secure and confirm the system install prompt). Manual download from GitHub Releases and `sha256sum -c app-release.apk.sha256` verification remain available.

### Production release gate

Pull requests and `main` pushes run analysis, tests, lint and a debug APK build without production signing secrets. A production APK is built only for a `vMAJOR.MINOR.PATCH+BUILD` tag push after validation passes. The tag must match `pubspec.yaml` and the current remote `main` commit. The release job verifies the previous published APK and checksum, package ID, version, ABI and signing certificate before publishing the new APK and sidecar. It then verifies both assets through GitHub's latest-release endpoint. A missing previous release or unverifiable signing continuity blocks publication.

Configure the GitHub `production` environment with required reviewers and restrict it to version tags before using this pipeline. Keep the Android signing secrets in that environment. A passing workflow does not establish successful installation on a real device; test an update from the previous version before claiming device verification.

---

## Working tree features

- **Quick Scan** checks visible user apps and enabled special services. **Extended Audit** includes visible system apps. Neither inspects file contents or identifies malware.
- **Privacy** distinguishes reported grants, denials, special access and unavailable states. Users can review recent activity in Android privacy settings.
- **Screen Shield** toggles Android `FLAG_SECURE` in **Settings** to block screenshots and screen capture of We-Secure screens (covering We-Secure only). Keep **Screen Shield** turned **off** when using **Screen Bridge** or screen mirroring, as `FLAG_SECURE` hides or blacks out the app window on mirrored displays.
- **Alerts** includes changes between comparable snapshots. Acknowledgement applies to one finding for up to seven days. Installation, signer, version and evidence changes invalidate it.
- **Guardian** is optional after a baseline. Android schedules a battery-aware check roughly every six hours. Doze, force-stop and OS policy can delay it. Notification denial leaves manual review available. The separate Settings history retains prior audit findings.
- **Local data** lives in app-private SQLCipher storage. Its random passphrase is wrapped by a non-exportable Android Keystore AES key. On upgrade, the app verifies an encrypted copy before deleting the old plaintext database. Backups and device transfer are excluded. Old audits are pruned on successful scans after 30 days. Delete all data stops Guardian and clears the audit database. A compromised or rooted device can still access data while the app is running.
- **Distribution** requires review of broad package visibility. QUERY_ALL_PACKAGES supports discovery of previously unknown non-launcher packages. The scoped lint exception does not authorize Play distribution.

---

## Development & Verification
```bash
flutter pub get
dart run pigeon --input pigeons/we_secure_api.dart
flutter analyze --no-pub
flutter test --no-pub
cd android && ./gradlew testDebugUnitTest
```
