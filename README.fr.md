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
**[1.9 — dernière version publique](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1 102 tests automatisés réussis (4 exclusions existantes) ; la vérification de la version 1.9 sur téléphone réel reste à faire.

**1.9:** Sauvegarde et restauration manuelles, minimisation unique après le compte à rebours (activée par défaut), indices locaux facultatifs de résultat avec confirmation et conseils de carte provisoires si les adversaires sont inconnus. Les modificateurs d’événement ne sont pas modélisés.

[Code source 1.9](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## Aperçu
Écrans de démonstration synthétiques issus du CI de la version 1.9, pas des parties réelles.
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

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
