# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · [ES](README.es.md) · **FR** · [PT](README.pt.md) · [TR](README.tr.md) · [JA](README.ja.md) · [ZH](README.zh.md)

Fork Android indépendant pour les drafts classés de Brawl Stars (Android 8+).

## Fonctionnalités

Recommandations pour soi et ses coéquipiers, conseils de composition, surcouche Frost et Material You. Live nécessite les autorisations de capture et de superposition ; toutes les décisions en jeu restent manuelles.

## Captures d’écran

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*Écrans réels de Slengine Frost 1.4 utilisant des données de démonstration.*

## Statut

**1.4 :** version candidate de test privé, non définitive. Aucun APK public pour le moment. Slesta a accordé une autorisation écrite de publication le 30 décembre 2026, sous réserve de ses conditions. La publication exige la réussite des tests, une vérification par le propriétaire sur un vrai téléphone (installation, mise à jour, surcouche et draft complet) et la validation de cet APK précis. [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## Conditions

API GET et cache existants uniquement ; aucune interrogation périodique supplémentaire ni requête massive ou en arrière-plan. Arrêt en cas de 429 ; pause de cinq minutes en cas de 503. Pas de publicité, paiements, fonctions payantes ni dons en échange d’avantages. Aucun nouveau suivi ni envoi de captures.

Les drafts actifs utilisent toujours les requêtes GET au serveur. Les réponses réussies identiques sont réutilisées en mémoire jusqu’à cinq minutes (32 entrées ; sans persistance). Le profil enregistré et les ressources de reconnaissance intégrées ou mises en cache sont stockés sur l’appareil. L’actualisation manuelle remplace les interrogations automatiques après match et les mises à jour en arrière-plan ; l’Elo exact du lobby est temporairement indisponible automatiquement. Pas de boucle d’actualisation automatique.

## Crédits et assistance

Fork non officiel de [Slengine par Slesta](https://github.com/Slesta21/slengine-ios). API Slengine par [slesdrafts.com](https://slesdrafts.com).

Slengine Frost est développé par **Articuno227**. [Signalez les bugs de Frost ici](https://github.com/Articuno227/slengine-frost/issues), pas auprès de Slengine.

[Licence](../../LICENSE) · Développement assisté par IA : Dottie (ChatGPT, OpenAI). Projet de fans non officiel ; non approuvé par Supercell.
