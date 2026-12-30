# HostDeck
 
[English](README.md)
 
HostDeck to aplikacja na Androida do zdalnego sterowania **Kodi**. Udostępnia
także sterowanie myszą i dźwiękiem komputera przez **KDE Connect**. Telefon i
kontrolowane urządzenia powinny być połączone z tą samą zaufaną siecią lokalną.
 
## Nowości w 1.1.0
 
- Klawiatura komputera z telefonu przez KDE Connect.
- Cała biblioteka Kodi, telewizja, radio, nagrania i menu dodatków w aplikacji.
- Usypianie i wyłączanie komputera (przez Kodi na tym samym komputerze lub polecenia KDE Connect).
- Wake on LAN.
- Przesuwanie między ekranami; jeden kształt przycisków i kolor akcentu w całej aplikacji.
- Szyfrowane hasło Kodi, wyłączone kopie zapasowe aplikacji.
- 24 nowe języki europejskie (częściowo przetłumaczone); język zgodny z systemem.
 
## Funkcje
 
### Pilot Kodi
 
- Automatyczne wykrywanie Kodi (mDNS/NSD) lub ręczne podanie IP, portu i hasła.
- Nawigacja, odtwarzanie, przewijanie, głośność, napisy i ścieżki audio.
- Filmy, kolekcje, seriale, sezony, odcinki, muzyka, teledyski, ulubione, pliki, zdjęcia i listy odtwarzania.
- Kanały TV i radia, nagrania, timery, zmiana kanałów i przewodnik (wymaga PVR w Kodi).
- Menu dodatków w aplikacji. Niektóre okna dodatków nadal pojawiają się na telewizorze.
- Skanowanie i czyszczenie biblioteki, wysyłanie tekstu i adresów multimedialnych.
 
### Sparowane urządzenie (KDE Connect)
 
- Touchpad, klikanie, przewijanie i głośność.
- Klawiatura z Ctrl, Alt, Shift, Super, strzałkami i F1-F12.
- Usypianie i wyłączanie. Jeśli Kodi nie działa na tym samym komputerze, włącz wtyczkę „Uruchamianie poleceń” i dodaj polecenia „Uśpij” i „Wyłącz”. Aplikacja może otworzyć to okno na komputerze.
 
### Włączanie
 
- Wake on LAN. Adres MAC można pobrać z niektórych komputerów (głównie Windows) lub wpisać ręcznie.
 
### Ustawienia aplikacji
 
- Wiele motywów i kolorów akcentu.
- Języki interfejsu: polski, angielski, niemiecki, hiszpański, francuski,
  rosyjski, ukraiński, czeski, słowacki, węgierski, białoruski, chiński,
  japoński, włoski, portugalski, niderlandzki, szwedzki, duński, norweski, fiński, estoński, łotewski, litewski, rumuński, bułgarski, grecki, chorwacki, serbski, bośniacki, słoweński, macedoński, albański, islandzki, turecki, kataloński, irlandzki i maltański. Część jest przetłumaczona tylko częściowo.
 
  Tłumaczenia na języki inne niż oryginalny wygenerowała sztuczna inteligencja (AI), więc mogą zawierać błędy.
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
3. W HostDeck otwórz zakładkę **Mysz** lub **Opcje** i wybierz komputer.
4. Zainicjuj parowanie HostDeck w KDE Connect na komputerze i zaakceptuj je na
   obu urządzeniach.
5. Aby korzystać z myszy i sterowania głośnością, włącz odpowiednie wtyczki KDE
   Connect na komputerze, jeśli są dostępne w jego wersji KDE Connect.
 
Paruj tylko urządzenia, które rozpoznajesz. Jeśli pojawi się klucz
weryfikacyjny, porównaj go z kluczem widocznym na komputerze przed
zaakceptowaniem parowania.
 
## Licencja
 
Repozytorium zawiera plik [`LICENSE`](LICENSE). Szczegóły licencji i warunków
użytkowania znajdują się w tym pliku.
 
## Strona projektu
 
[HostDeck Android Pilot — pilot Kodi i mysz laptopa](https://fairmods.blogspot.com/2026/12/hostdeck-android-pilot-kodi-mysz-laptopa.html)
 
[Polityka prywatności](privacy-policy.md) · [Lista zmian](CHANGELOG.pl.md) · Licencja: GPL-3.0
 
