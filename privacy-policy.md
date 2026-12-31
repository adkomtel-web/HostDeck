# Privacy Policy – HostDeck

**Last updated:** 30 December 2026
**App:** HostDeck for Android (`pl.adkomtel.hostdeck`)
**Developer:** Adam Konarzycki (AD-KOMTEL)

HostDeck is an open-source (GNU GPL v3.0) remote control for Kodi and for devices running KDE Connect.

### Summary
HostDeck has no user accounts, ads or analytics. The developer does not receive or collect your data. The app communicates with devices on your local network.

### Data stored on your device
- Kodi IP address, HTTP port and HTTP username and password
- Paired device MAC and IP address (for Wake on LAN)
- Device name, language, theme, accent color and mouse layout settings
- A randomly generated device identifier and a cryptographic key pair used for KDE Connect (the private key is kept in the Android Keystore)
- ID, name and certificate of the paired device

The Kodi password is encrypted with a key kept in the Android Keystore.

Android backup is disabled for this app.

### Data sent over the local network
- **Kodi:** remote control commands, text and links you enter, and your HTTP password. This connection uses unencrypted HTTP, so others on the same network could intercept it. Use HostDeck only on networks you trust.
- **KDE Connect:** device identifier and name (also announced on the network for discovery), pairing data, mouse, keyboard and volume commands. The paired connection is encrypted with TLS.
- **Wake on LAN:** a wake packet, and a NetBIOS query to the paired device to read its MAC address.
- **Local network scan:** while the app is in the foreground, it sends a Kodi ping request to port 8080 on the addresses of your local network (x.x.x.1 to x.x.x.254), when it opens and then about every 30 seconds. No password is sent. The scan stops when the app goes to the background.
- **Device discovery:** the app uses local network service discovery to find Kodi and KDE Connect devices.

### Permissions
- Internet and local network access: connecting to your devices
- Network and Wi-Fi state, multicast: detecting your network and discovering devices
- Wake lock: keeping the KDE Connect connection working

### External links
The app contains links to GitHub, a project blog (Blogger) and buycoffee.to and PayPal. They open only when you tap them, and those services apply their own privacy policies.

### Deleting your data
Clear the app's storage in Android settings or uninstall the app. Delete any device backup separately, and remove the pairing on your paired device in KDE Connect.

### Changes and contact
Changes will be published in this file. For privacy questions, email [adkomtel@gmail.com](mailto:adkomtel@gmail.com). You can also use [GitHub Issues](https://github.com/adkomtel-web/HostDeck/issues) (public, so do not post passwords or personal data).
