# Farma Bot (Fabric 1.21.6) - anarchia.gg

Mod kliencki: bot do farmy sniferów. Sadzi nasiona (torchflower / pitcher pod), zbiera dojrzałe rośliny,
karmi snifery, zbiera jajka, odkłada wszystko do wielu skrzynek (gdy jedna pełna -> następna).

## Budowanie (GitHub Actions)
1. Wrzuć zawartość tego folderu do nowego repozytorium na GitHubie.
2. Zakładka Actions -> workflow "build" -> po zakończeniu pobierz artefakt FarmaBot (plik farma-bot-1.0.0.jar).
3. Włóż jar do folderu mods razem z Fabric API (1.21.6).

## Komendy
/farma gui, /farma start, /farma stop   (to samo działa jako /az gui, /az start, /az stop)
Opcjonalny klawisz otwierania GUI: Opcje -> Sterowanie -> "Otwórz GUI Farma Bot".

## Ustawianie
Patrz na blok i kliknij "Ustaw" (rogi pól, skrzynki). Config zapisuje się w config/farmabot.json.
Wymagane 6 ustawień (jak w Hubie), 7. (skrzynka jajek) jest opcjonalna.

## Nowości 1.1
- Chodzenie z omijaniem ścian (A*) + schodzenie/wchodzenie po drabinie (ustawienie "8. Drabina": spójrz na dowolny blok drabiny).
- Ustawienia: Pozycje / Funkcje (włącz-wyłącz sadzenie, zbiór, karmienie, jajka...) / Czasy (co ile).
- /farma loginy - okno z logami, przycisk "Kopiuj" -> wklej Claude'owi.
- Świąteczne GUI.
