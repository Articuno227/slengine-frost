# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · Français · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

Fork Android indépendant et non officiel de [Slengine](https://github.com/Slesta21/slengine-ios) pour les drafts classés de Brawl Stars.

## Fonctionnalités
- Plan anticipé de trois brawlers et jusqu’à deux alternatives compatibles par place ; conseils distincts pour toi et tes coéquipiers.
- Overlay Frost compact à deux colonnes, contrôles Material You, reconnaissance des cartes en mouvement et configuration des autorisations accessible à nouveau.
- Préparation finale avec chance de victoire et conseils de cible, d’évitement et de soutien pour les trois alliés ; Frost à 90 % par défaut, transparence de 40 % corrigée et réduction unique facultative.
- Compression sans perte des données classées, reconnaissance optimisée et CI plus rapide.
- Notes manuelles de parties et mesures de performance agrégées facultatives : locales uniquement, désactivées par défaut, avec consentement explicite.

## État
**[1.8 — dernière version publique](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1 052 tests automatisés réussis (4 exclusions existantes) ; le mainteneur a vérifié l’installation/mise à jour, l’overlay et un draft complet sur un téléphone réel.

[Code source 1.8](https://github.com/Articuno227/slengine-frost/tree/c5ac40d4ef4d85ea49e8b5ff222172f05a366212)

## Aperçu
Écrans de démonstration synthétiques issus du CI de la version 1.8, pas des parties réelles.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Utilisation et confidentialité
Android 8+. Live nécessite la capture d’écran et l’autorisation de superposition. Les joueurs décident manuellement. Les requêtes GET de draft identiques et réussies sont réutilisées pendant cinq minutes au maximum ; les caches de profil et de reconnaissance restent locaux. Actualisation manuelle, sans interrogations supplémentaires, envoi de captures ou enregistrement automatique des résultats.

## Crédits
Fork non officiel de [Slengine par Slesta](https://github.com/Slesta21/slengine-ios). API de Slengine par [slesdrafts.com](https://slesdrafts.com).
Responsable du fork : **Articuno227** · Développement assisté par IA : **Dottie et Astra (ChatGPT, by OpenAI)**.
[Licence](LICENSE) : publication autorisée par écrit par Slesta, sous réserve de ses conditions. Signale les bugs de Frost dans [notre dépôt](https://github.com/Articuno227/slengine-frost/issues), pas chez Slengine. Projet de fans non officiel, non approuvé par Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/android-app/benchmarks/recognition/README.md)
