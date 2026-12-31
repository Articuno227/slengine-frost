# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · Deutsch · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

Unabhängiger, inoffizieller Android-Fork von [Slengine](https://github.com/Slesta21/slengine-ios) für Ranglisten-Drafts in Brawl Stars.

## Funktionen
- Frühzeitiger Teamplan mit drei Brawlern und bis zu zwei passenden Alternativen pro Platz; getrennte Vorschläge für dich und dein Team.
- Kompaktes zweispaltiges Frost-Overlay, Material You, Erkennung bewegter Karten und erneut aufrufbare Berechtigungseinrichtung.
- Spielvorbereitung mit Siegchance sowie Ziel-, Vermeidungs- und Hilfetipps für alle drei Verbündeten; Frost standardmäßig 90 %, korrigierte Durchtipp-Transparenz von 40 % und optionales einmaliges Minimieren.
- Verlustfreie Kompression der Ranglistendaten, optimierte Erkennung und schnellere CI.
- Optionale manuelle Spielnotizen und aggregierte Leistungsmessungen: nur lokal, standardmäßig deaktiviert, mit ausdrücklicher Einwilligung.

## Status
**[1.9 — aktuelle öffentliche Version](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1.102 automatisierte Tests bestanden (4 bisherige Auslassungen); die Prüfung von 1.9 auf einem echten Smartphone steht noch aus.

**1.9:** Manuelle Sicherung/Wiederherstellung, einmaliges Minimieren nach dem Start-Countdown (standardmäßig aktiv), optionale lokale Ergebnishinweise mit Bestätigung und vorläufige Kartentipps bei unbekannten Gegnern. Event-Modifikatoren werden nicht berücksichtigt.

[Quellcode 1.9](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Vorschau
Synthetische Demoansichten aus CI der Version 1.9, keine echten Spiele.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Nutzung und Datenschutz
Android 8+. Live benötigt Bildschirmaufnahme und Overlay-Berechtigung. Spieler entscheiden manuell. Identische erfolgreiche Draft-GET-Anfragen werden bis zu fünf Minuten wiederverwendet; Profil- und Erkennungscaches bleiben lokal. Manuelle Aktualisierung; keine zusätzlichen Abfragen, Screenshot-Uploads oder automatische Ergebniserfassung.

## Mitwirkende
Inoffizieller Fork von [Slengine von Slesta](https://github.com/Slesta21/slengine-ios). Slengine-API von [slesdrafts.com](https://slesdrafts.com).
Fork-Inhaber: **Articuno227** · KI-unterstützte Entwicklung: **Dottie und Astra (ChatGPT, by OpenAI)**.
[Lizenz](LICENSE): Veröffentlichung von Slesta schriftlich unter seinen Bedingungen erlaubt. Fehler in Frost bitte [hier melden](https://github.com/Articuno227/slengine-frost/issues), nicht bei Slengine. Inoffizielles Fanprojekt ohne Unterstützung durch Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
