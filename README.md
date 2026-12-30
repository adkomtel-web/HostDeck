# HostDeck

[Polski](README.pl.md)

HostDeck is an Android remote control for **Kodi**. It also provides mouse and
system audio controls for a computer through **KDE Connect**. The phone and the
devices it controls should be on the same trusted local network.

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

### App Preferences

- Multiple themes and accent colors.

- Interface languages: Polish, English, German, Spanish, French, Russian, Ukrainian, Czech, Slovak, Hungarian, Belarusian, Chinese, and Japanese.

  Translation Notice

  Translations into languages other than the original application language have been generated using artificial intelligence (AI).

  While every effort has been made to ensure accuracy and consistency, some translations may contain errors or inaccuracies.

  If you are a native speaker or fluent in any of the supported languages and notice any translation issues, your feedback and contributions would be greatly          appreciated.

  Please feel free to contact me if you would like to help improve the translations.

  Thank you for your support!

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

## License

The repository includes a [`LICENSE`](LICENSE) file. Refer to that file for the
app's license and terms.

## Project website

[HostDeck Android Pilot — Kodi remote and laptop mouse](https://fairmods.blogspot.com/2026/12/hostdeck-android-kodi-remote-touchpad.html)

## New in 1.1.0

- Keyboard for the paired device through KDE Connect.
- Kodi library, TV and add-on menus inside the app.
- Suspend and shutdown of the paired device through KDE Connect. Enable the "Run commands" plugin and add commands named "Suspend" and "Shutdown".
- Wake on LAN. The MAC address can be read from some devices (mainly Windows) or typed in by hand.
- Swipe between screens, one button shape and accent color across the app.
- Kodi password encrypted with Android Keystore; app backup disabled.
- The app follows the system language. Some languages are only partly translated.

## Building

JDK 17 and the Android SDK are required.

    ./gradlew assembleRelease

The unsigned APK is written to app/build/outputs/apk/release/.

[Privacy policy](privacy-policy.md) · [Changelog](CHANGELOG.md) · License: GPL-3.0


## Project website

[HostDeck Android Pilot — Kodi remote and laptop mouse](https://fairmods.blogspot.com/2026/12/hostdeck-android-kodi-remote-touchpad.html)
