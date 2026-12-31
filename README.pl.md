# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · Polski · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

Niezależny, nieoficjalny fork [Slengine](https://github.com/Slesta21/slengine-ios) na Androida do draftów rankingowych Brawl Stars.

## Funkcje
- Wczesny plan trzech brawlerów i do dwóch zgodnych zamienników na miejsce; osobne sugestie dla ciebie i sojuszników.
- Kompaktowa, dwukolumnowa nakładka Frost, Material You, rozpoznawanie ruchomych kart i możliwość ponownej konfiguracji uprawnień.
- Przygotowanie końcowe: szansa na wygraną oraz wskazówki dotyczące celów, unikania i wsparcia dla całej trójki; domyślny rozmiar Frost 90%, poprawiona przezroczystość 40% i opcjonalna jednorazowa minimalizacja.
- Bezstratna kompresja danych rankingowych, zoptymalizowane rozpoznawanie i szybsze CI.
- Opcjonalne ręczne notatki z meczów i zagregowane pomiary wydajności: wyłącznie lokalne, domyślnie wyłączone, za wyraźną zgodą.

## Status
**[1.9 — najnowsze publiczne wydanie](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1 102 testy automatyczne zaliczone (4 dotychczasowe pominięcia); weryfikacja 1.9 na prawdziwym telefonie pozostaje do wykonania.

**1.9:** Ręczna kopia i przywracanie, jednorazowa minimalizacja po odliczaniu (domyślnie włączona), opcjonalne lokalne podpowiedzi wyniku z potwierdzeniem i wstępne rekomendacje mapy przy nieznanych przeciwnikach. Modyfikatory wydarzeń nie są uwzględniane.

[Kod źródłowy 1.9](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Podgląd
Syntetyczne ekrany demonstracyjne z CI wersji 1.9, nie prawdziwe mecze.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Użytkowanie i prywatność
Android 8+. Live wymaga przechwytywania ekranu i uprawnienia do nakładki. Gracze podejmują decyzje ręcznie. Identyczne udane żądania GET draftu są wykorzystywane ponownie do pięciu minut; pamięci podręczne profilu i rozpoznawania pozostają lokalne. Ręczne odświeżanie; bez dodatkowego odpytywania, wysyłania zrzutów ekranu czy automatycznego zapisywania wyników.

## Autorzy
Nieoficjalny fork [Slengine autorstwa Slesty](https://github.com/Slesta21/slengine-ios). API Slengine: [slesdrafts.com](https://slesdrafts.com).
Właściciel forka: **Articuno227** · Rozwój wspomagany AI: **Dottie i Astra (ChatGPT, by OpenAI)**.
[Licencja](LICENSE): publikacja za pisemną zgodą Slesty, na jego warunkach. Błędy Frost zgłaszaj w [naszym repozytorium](https://github.com/Articuno227/slengine-frost/issues), nie w Slengine. Nieoficjalny projekt fanowski, bez poparcia Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
