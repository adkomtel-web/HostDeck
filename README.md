# HostDeck

[Polski](README.pl.md)

HostDeck is an Android remote control for **Kodi**. It also provides mouse and
system audio controls for a computer through **KDE Connect**. The phone and the
devices it controls should be on the same trusted local network.

The Android app is the main project. `desktop-receiver/` contains a legacy
computer-side mouse receiver for older HostDeck versions and manual testing.
The current Android app connects directly through KDE Connect and does not
require that receiver.

## Features

### Kodi remote

- Automatically discovers Kodi devices on the local network using mDNS/NSD.
- Lets you configure a Kodi IP address, HTTP port, and optional password.
- Provides directional navigation, select, back, home, info, context menu,
  and on-screen display controls.
- Shows playback status and lets you control playback, seeking, volume,
  subtitles, and audio streams.
- Browses movies, TV shows, music, and supported Kodi add-ons.
- Supports library scanning and cleaning, sending text to Kodi, and opening a
  media URL in Kodi.
- Includes Kodi power and application actions. Use system-level actions with
  care.

### Mouse and computer audio

- Uses KDE Connect to discover and pair with a computer.
- Provides a touchpad with pointer movement, clicks, and scrolling.
- Supports system audio controls when the required KDE Connect plugin and
  outputs are available on the computer.
- Starts KDE Connect discovery when the Mouse tab is opened, rather than while
  the app is starting.

### App preferences

- Multiple themes and accent colors.
- Interface languages: Polish, English, German, Spanish, French, Russian,
  Ukrainian, Czech, Slovak, Hungarian, Belarusian, Chinese, Japanese, Persian,
  and Arabic (Saudi Arabia).
- Configurable mouse control layout and button appearance.

## Requirements

- Android 7.0 (API 24) or later.
- Kodi with its web server / JSON-RPC over HTTP enabled for Kodi controls.
- A computer running KDE Connect for the current mouse and system-audio
  integration.
- The phone and computer must be on the same local network for device
  discovery and connections.

## Connect to Kodi

1. In Kodi, enable its web server in **Settings → Services → Control**. Menu
   names may vary by Kodi version.
2. Note the computer's IP address and the configured HTTP port (Kodi commonly
   uses `8080`). Set a username and password in Kodi if desired.
3. Open HostDeck's connection settings and enter the IP address, port, and
   matching credentials. Alternatively, wait for Kodi to appear through
   automatic discovery.
4. Keep the phone and Kodi device on the same trusted network.

Kodi's HTTP interface is not encrypted by this app. Use it only on a trusted
local network, set Kodi credentials where appropriate, and do not expose the
Kodi web server to the public internet.

## Connect to KDE Connect

1. Install and start KDE Connect on the computer.
2. Make sure the phone and computer are connected to the same local network and
   that local-network discovery and traffic are permitted.
3. In HostDeck, open the **Mouse** tab and select the computer.
4. Pair HostDeck from KDE Connect on the computer and accept the pairing on
   both devices.
5. Enable KDE Connect's mouse and system-volume plugins on the computer for
   those controls, if they are available in its KDE Connect build.

Pair only with devices you recognize. If a pairing verification key is shown,
compare it with the key on the computer before accepting.

## Open and build in Android Studio

1. Clone or download this repository.
2. In Android Studio, choose **Open** and select the folder containing this
   `README.md` and `settings.gradle.kts`.
3. Allow Gradle sync to finish and install the Android SDK requested by the
   project if Android Studio prompts you.
4. Select the `app` run configuration and an Android device or emulator, then
   click **Run**.

The project uses Gradle, Kotlin, and Jetpack Compose. Android SDK values in
`app/build.gradle.kts`:

| Setting | Value |
| --- | --- |
| `minSdk` | 24 (Android 7.0) |
| `targetSdk` | 34 |
| `compileSdk` | 34 |
| `versionName` | 1.0 |

Build from a terminal in the project root:

```sh
# Linux or macOS
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

The debug APK is written to
`app/build/outputs/apk/debug/app-debug.apk`. The release build is minified and
resource-shrunk. The current Gradle configuration does not define a release
signing key, so `app/build/outputs/apk/release/app-release-unsigned.apk` must
be signed before normal installation or distribution.

Do not commit signing keys, passwords, or machine-specific `local.properties`.
The root `.gitignore` excludes common build outputs and local signing files.

## Project layout

```text
.
├── app/
│   └── src/main/
│       ├── java/com/hostdeck/app/   # Kotlin app, Kodi, discovery, KDE Connect
│       └── res/                     # Android resources and app icon
├── desktop-receiver/                # Legacy standalone computer receiver
├── gradle/                          # Gradle wrapper configuration
├── .gitignore
├── build.gradle.kts
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```
## Language: 
AR-SA,BE,CS,DE,EN,ES,FA,FR,HU,JA,PL,RU,SK,UK,ZH
## License

The repository includes a [`LICENSE`](LICENSE) file. Refer to that file for the
app's license and terms.

## Project website

[HostDeck Android Pilot — Kodi remote and laptop mouse](https://fairmods.blogspot.com/2026/12/hostdeck-android-pilot-kodi-mysz-laptopa.html)
