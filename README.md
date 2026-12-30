# HostDeck
 
[Polski](README.pl.md)
 
HostDeck is an Android remote control for **Kodi**. It also provides mouse and
system audio controls for a computer through **KDE Connect**. The phone and the
devices it controls should be on the same trusted local network.
 
## New in 1.1.0
 
- Computer keyboard from the phone through KDE Connect.
- Full Kodi library, live TV, radio, recordings and add-on menus inside the app.
- Suspend and shut down the computer (through Kodi on the same machine, or KDE Connect commands).
- Wake on LAN.
- Swipe between screens; one button shape and accent color across the app.
- Encrypted Kodi password, app backup disabled.
- 24 more European languages (partly translated); follows the system language.
 
## Features
 
### Kodi remote
 
- Automatic Kodi discovery (mDNS/NSD), or manual IP, port and password.
- Navigation, playback, seeking, volume, subtitles and audio streams.
- Movies, sets, TV shows, seasons, episodes, music, music videos, favourites, files, pictures and playlists.
- Live TV and radio channels, recordings, timers, channel switching and TV guide (requires PVR in Kodi).
- Add-on menus browsed in the app. Some add-on dialogs still appear on the TV.
- Library scan and clean, sending text and media URLs.
 
### Paired device (KDE Connect)
 
- Touchpad, clicks, scrolling and audio volume.
- Keyboard with Ctrl, Alt, Shift, Super, arrows and F1-F12.
- Suspend and shutdown. If Kodi does not run on the same machine, enable the "Run commands" plugin and add commands named "Suspend" and "Shutdown". The app can open this setup window on the computer.
 
### Power on
 
- Wake on LAN. The MAC address can be read from some computers (mainly Windows) or typed in.
 
### App Preferences
 
- Multiple themes and accent colors.
 
- Interface languages: Polish, English, German, Spanish, French, Russian, Ukrainian, Czech, Slovak, Hungarian, Belarusian, Chinese, Japanese, Italian, Portuguese, Dutch, Swedish, Danish, Norwegian, Finnish, Estonian, Latvian, Lithuanian, Romanian, Bulgarian, Greek, Croatian, Serbian, Bosnian, Slovenian, Macedonian, Albanian, Icelandic, Turkish, Catalan, Irish and Maltese. Some are only partly translated.
 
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
3. In HostDeck, open the **Mouse** or **Options** tab and select the computer.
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
 
## Building
 
JDK 17 and the Android SDK are required.
 
    ./gradlew assembleRelease
 
The unsigned APK is written to app/build/outputs/apk/release/.
 
[Privacy policy](privacy-policy.md) · [Changelog](CHANGELOG.md) · License: GPL-3.0
