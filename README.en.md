# ZCode Mobile

*[Русская версия](README.md)*

An unofficial Android client for the official ZCode remote control page. The project is based on
`https://github.com/woshihoujinxin/zcode-mobile-android` and was reworked for local use: Russian
interface, mobile viewport, and stricter handling of pairing secrets.

## Features

- a computer can be connected only after explicitly scanning a QR code;
- the official remote page inside a WebView;
- pairing URL encrypted with an Android Keystore key;
- a foreground service with a single notification about the running session;
- cleartext HTTP, external deep links, and automatic hand-off of links to other apps are blocked.

The LAN console, direct mode, download bridge, and the JavaScript notification bridge were removed.
Notifications about task contents are therefore not created.

## Privacy

The `sid` in remote/v4 is a bearer secret. Do not publish the QR code, the full remote URL,
screenshots containing it, logs, Preferences, or files from a working workspace.

OAuth runs inside the WebView for compatibility with the official callback. Main-frame navigation
is restricted to the saved remote URL and an exact host allowlist. This does not replace moving to
the system browser or AppAuth, and it is not a full network firewall for subresources.

## Build

JDK 21, Android SDK 34, and the Gradle Wrapper are required. Do not commit a local
`local.properties`.

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/android-sdk
./gradlew clean testDebugUnitTest assembleDebug assembleRelease lintDebug lintRelease
```

Both variants use `debuggable=false`. The debug variant is still signed with the debug certificate
and is not meant for distribution.

### Release signing

A release build is signed only when all four environment variables are set:

- `ZCODE_RELEASE_STORE_FILE` — absolute path to a keystore outside the repository;
- `ZCODE_RELEASE_STORE_PASSWORD`;
- `ZCODE_RELEASE_KEY_ALIAS`;
- `ZCODE_RELEASE_KEY_PASSWORD`.

If only some of them are set, the build stops with an error. Passwords and the keystore must never
end up in Git, the README, issues, or CI logs. After building, verify the APK:

```bash
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

Changing the certificate is incompatible with updating over an APK signed by a different key:
Android will require uninstalling the old app together with its local data.

## Rights and publication

Upstream: `https://github.com/woshihoujinxin/zcode-mobile-android`.
The upstream author confirmed MIT terms to the maintainer on 2026-12-22. The terms are stated in
[LICENSE](LICENSE) and their origin is documented in [NOTICE.md](NOTICE.md) /
[NOTICE.en.md](NOTICE.en.md). No public `LICENSE` file existed in upstream as of that date.
Old APKs and the `assets/` directory from the original repository are not included in this project.

This client is not affiliated with Z.ai and is not an official Z.ai product.
