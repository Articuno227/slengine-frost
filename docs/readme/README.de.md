# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · **DE** · [PL](README.pl.md) · [ES](README.es.md) · [FR](README.fr.md) · [PT](README.pt.md) · [TR](README.tr.md) · [JA](README.ja.md) · [ZH](README.zh.md)

Unabhängiger Android-Fork für Ranked-Drafts in Brawl Stars (Android 8+).

## Funktionen

Empfehlungen für eigene Picks und Teammitglieder, Tipps zur Teamzusammenstellung, Frost-Overlay und Material You. Live benötigt Bildschirmaufnahme- und Overlay-Berechtigungen; alle Spielentscheidungen bleiben manuell.

## Screenshots

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*Echte Ansichten von Slengine Frost 1.4 mit Demodaten.*

## Status

**1.4:** privater Testkandidat, keine endgültige Version. Noch keine öffentliche APK. Slesta erteilte am 30. Dezember 2026 die schriftliche Erlaubnis zur Veröffentlichung unter seinen Bedingungen. Erforderlich sind bestandene Tests, die Prüfung durch den Eigentümer auf einem echten Smartphone (Installation, Update, Overlay und vollständiger Draft) sowie die Freigabe genau dieser APK. [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## Bedingungen

Nur bestehende GET-API und Caching; keine zusätzlichen Abfragen in Intervallen, Massen- oder Hintergrundanfragen. Bei 429 stoppen, bei 503 fünf Minuten pausieren. Keine Werbung, Zahlungen, kostenpflichtigen Funktionen oder Spenden für Vorteile. Kein neues Tracking oder Hochladen von Screenshots.

Aktive Drafts nutzen weiterhin GET-Anfragen an den Server. Identische erfolgreiche Antworten werden bis zu fünf Minuten im Arbeitsspeicher wiederverwendet (32 Einträge; nicht dauerhaft). Gespeichertes Profil und mitgelieferte oder zwischengespeicherte Erkennungsressourcen liegen auf dem Gerät. Manuelles Aktualisieren ersetzt automatische Nachfragen nach dem Match und Datenaktualisierungen im Hintergrund; der genaue Lobby-Elo ist vorübergehend nicht automatisch verfügbar. Keine automatische Aktualisierungsschleife.

## Urheberschaft und Support

Inoffizieller Fork von [Slengine von Slesta](https://github.com/Slesta21/slengine-ios). Slengine-API von [slesdrafts.com](https://slesdrafts.com).

Slengine Frost stammt von **Articuno227**. [Fehler in Frost bitte hier melden](https://github.com/Articuno227/slengine-frost/issues), nicht bei Slengine.

[Lizenz](../../LICENSE) · KI-gestützte Entwicklung: Dottie (ChatGPT, OpenAI). Inoffizielles Fanprojekt; nicht von Supercell unterstützt oder gebilligt.
