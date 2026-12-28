# Roadmap

## Lot 1 — Guidage vocal plus clair dans les ronds-points
- [x] Enrichir le modèle d'instruction GPS (`:core`) et le parsing Valhalla/OSRM/OpenRouteService (`:app`) pour conserver la direction globale de sortie, le numéro de sortie et le nom de la rue de sortie des ronds-points (y compris `roundabout turn` et les étapes de sortie)
- [x] Nettoyer et fusionner les annonces faibles rapprochées (« légèrement à gauche / à droite » parasites dans les ronds-points et courbes) à partir de la géométrie réelle du tracé dans `:core`
- [x] Reformuler les annonces vocales de rond-point dans `AnnoncesGps` (direction globale + sortie + nom de rue) et vérifier la cohérence sur le bandeau de direction
- [x] Ajouter les tests unitaires (`:core` et `:app`) couvrant les ronds-points Valhalla/OSRM/ORS et la suppression des annonces parasites

## Lot 2 — Fin de sortie anticipée validée et envoyée vers Santé Connect
- [ ] Ajouter la fin de sortie anticipée validée dans `SortieService` et `SortieExecution` en conservant la durée réelle écoulée, la distance GPS réelle, `terminee = true` et l'envoi automatique vers Santé Connect (Decathlon Coach)
- [ ] Proposer sur l'écran de sortie (après maintien du bouton d'arrêt, une fois le départ passé) un choix clair : Terminer et valider la sortie, Arrêter sans valider ou Continuer
- [ ] Afficher sur l'écran de fin de sortie un retour discret confirmant l'état de l'envoi vers Santé Connect lorsque la synchronisation automatique est activée
- [ ] Ajouter les tests automatisés (`SortieServiceTest` et UI) vérifiant la durée réelle, la progression, la synchro Santé Connect et le maintien du comportement d'arrêt sans validation

## Lot 3 — Tableau de bord global des statistiques de course
- [ ] Créer dans `:core` le calcul pur du bilan global (distance totale, temps total passé à courir, allure moyenne et vitesse moyenne sur sorties GPS, nombre de sorties, dénivelé positif cumulé, distance moyenne, record de distance et de durée) avec filtrage par période (Tout, 30 jours, Cette année)
- [ ] Ajouter la carte Tableau de bord global en haut de l'onglet Journal avec sélecteur de période et tuiles lisibles dans le style Washi (gestion des états vide et sans GPS)
- [ ] Ajouter les tests unitaires (`:core`) et les tests d'interface Compose (`:app`) pour le tableau de bord global et ses filtres de période
