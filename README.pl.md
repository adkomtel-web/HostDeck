# HostDeck

[English](README.md)

HostDeck to aplikacja na Androida do zdalnego sterowania **Kodi**. Udostępnia
także sterowanie myszą i dźwiękiem komputera przez **KDE Connect**. Telefon i
kontrolowane urządzenia powinny być połączone z tą samą zaufaną siecią lokalną.

Główną częścią projektu jest aplikacja na Androida. Folder `desktop-receiver/`
zawiera starszy odbiornik sterowania myszą dla wcześniejszych wersji HostDeck
i do ręcznych testów. Aktualna aplikacja Android łączy się bezpośrednio przez
KDE Connect i nie wymaga tego odbiornika.

## Funkcje

### Pilot Kodi

- Automatycznie wykrywa urządzenia Kodi w sieci lokalnej przez mDNS/NSD.
- Pozwala skonfigurować adres IP Kodi, port HTTP i opcjonalne hasło.
- Udostępnia nawigację kierunkową, wybór, cofanie, ekran główny, informacje,
  menu kontekstowe i ekranowe menu OSD.
- Pokazuje stan odtwarzania i umożliwia sterowanie odtwarzaniem, przewijaniem,
  głośnością, napisami i ścieżkami audio.
- Przegląda filmy, seriale, muzykę i obsługiwane dodatki Kodi.
- Obsługuje skanowanie i czyszczenie biblioteki, wysyłanie tekstu do Kodi oraz
  otwieranie adresu multimedialnego w Kodi.
- Zawiera polecenia zasilania i sterowania aplikacją Kodi. Z poleceń
  systemowych korzystaj ostrożnie.

### Mysz i dźwięk komputera

- Wykrywa i paruje komputer przez KDE Connect.
- Udostępnia touchpad do przesuwania wskaźnika, klikania i przewijania.
- Obsługuje sterowanie dźwiękiem systemowym, jeśli komputer udostępnia
  odpowiednią wtyczkę KDE Connect i wyjścia audio.
- Uruchamia wykrywanie KDE Connect po otwarciu zakładki Mysz, a nie podczas
  startu aplikacji.

### Ustawienia aplikacji

- Wiele motywów i kolorów akcentu.
- Języki interfejsu: polski, angielski, niemiecki, hiszpański, francuski,
  rosyjski, ukraiński, czeski, słowacki, węgierski, białoruski, chiński,
  japoński, perski i arabski (Arabia Saudyjska).
- Konfigurowalny układ sterowania myszą i wygląd przycisków.

## Wymagania

- Android 7.0 (API 24) lub nowszy.
- Włączony serwer WWW Kodi / JSON-RPC przez HTTP, aby korzystać z funkcji Kodi.
- Komputer z KDE Connect do aktualnej integracji myszy i dźwięku systemowego.
- Ta sama sieć lokalna dla telefonu i komputera, potrzebna do wykrywania
  urządzeń i połączeń.

## Połączenie z Kodi

1. W Kodi włącz serwer WWW w **Ustawienia → Usługi → Sterowanie**. Nazwy menu
   mogą się różnić w zależności od wersji Kodi.
2. Sprawdź adres IP komputera i skonfigurowany port HTTP (Kodi często używa
   `8080`). W razie potrzeby ustaw nazwę użytkownika i hasło w Kodi.
3. Otwórz ustawienia połączenia w HostDeck i wpisz adres IP, port oraz
   pasujące dane logowania. Możesz też zaczekać na automatyczne wykrycie Kodi.
4. Telefon i urządzenie z Kodi powinny być w tej samej zaufanej sieci.

Interfejs HTTP Kodi nie jest szyfrowany przez tę aplikację. Korzystaj z niego
tylko w zaufanej sieci lokalnej, w razie potrzeby ustaw dane logowania w Kodi
i nie udostępniaj serwera WWW Kodi publicznie w internecie.

## Połączenie z KDE Connect

1. Zainstaluj i uruchom KDE Connect na komputerze.
2. Upewnij się, że telefon i komputer są w tej samej sieci lokalnej oraz że
   wykrywanie urządzeń i ruch sieciowy w tej sieci nie są blokowane.
3. W HostDeck otwórz zakładkę **Mysz** i wybierz komputer.
4. Zainicjuj parowanie HostDeck w KDE Connect na komputerze i zaakceptuj je na
   obu urządzeniach.
5. Aby korzystać z myszy i sterowania głośnością, włącz odpowiednie wtyczki KDE
   Connect na komputerze, jeśli są dostępne w jego wersji KDE Connect.

Paruj tylko urządzenia, które rozpoznajesz. Jeśli pojawi się klucz
weryfikacyjny, porównaj go z kluczem widocznym na komputerze przed
zaakceptowaniem parowania.

## Otwieranie i budowanie w Android Studio

1. Sklonuj lub pobierz to repozytorium.
2. W Android Studio wybierz **Open** i wskaż folder zawierający ten plik
   `README.pl.md` oraz `settings.gradle.kts`.
3. Poczekaj na zakończenie synchronizacji Gradle i zainstaluj wymagany Android
   SDK, jeśli Android Studio o to poprosi.
4. Wybierz konfigurację uruchomieniową `app` oraz urządzenie z Androidem lub
   emulator, a następnie kliknij **Run**.

Projekt korzysta z Gradle, Kotlin i Jetpack Compose. Wartości SDK znajdują się
w `app/build.gradle.kts`:

| Ustawienie | Wartość |
| --- | --- |
| `minSdk` | 24 (Android 7.0) |
| `targetSdk` | 34 |
| `compileSdk` | 34 |
| `versionName` | 1.0 |

Budowanie z terminala w głównym folderze projektu:

```sh
# Linux lub macOS
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

W systemie Windows użyj `gradlew.bat` zamiast `./gradlew`.

Debug APK znajduje się w
`app/build/outputs/apk/debug/app-debug.apk`. Wersja release jest minifikowana
i ma zmniejszone zasoby. Obecna konfiguracja Gradle nie definiuje klucza
podpisującego release, dlatego plik
`app/build/outputs/apk/release/app-release-unsigned.apk` trzeba podpisać przed
standardową instalacją lub dystrybucją.

Nie dodawaj do repozytorium kluczy podpisujących, haseł ani lokalnego pliku
`local.properties`. Główny `.gitignore` pomija typowe pliki budowania i lokalne
pliki podpisujące.

## Struktura projektu

```text
.
├── app/
│   └── src/main/
│       ├── java/com/hostdeck/app/   # Aplikacja Kotlin, Kodi, wykrywanie, KDE Connect
│       └── res/                     # Zasoby Androida i ikona aplikacji
├── desktop-receiver/                # Starszy samodzielny odbiornik komputerowy
├── gradle/                          # Konfiguracja wrappera Gradle
├── .gitignore
├── build.gradle.kts
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```

## Starszy odbiornik desktopowy

Folder `desktop-receiver/` opisuje i buduje samodzielny odbiornik dla starszych
wersji aplikacji HostDeck na Androida. Nie jest potrzebny do aktualnej obsługi
myszy przez KDE Connect. Informacje o obsługiwanych systemach, konfiguracji,
pakietach i bezpieczeństwie sieciowym znajdziesz w
[`desktop-receiver/README.md`](desktop-receiver/README.md).

## Licencja

Repozytorium zawiera plik [`LICENSE`](LICENSE). Szczegóły licencji i warunków
użytkowania znajdują się w tym pliku.

## Strona projektu

[HostDeck Android Pilot — pilot Kodi i mysz laptopa](https://fairmods.blogspot.com/2026/12/hostdeck-android-pilot-kodi-mysz-laptopa.html)
