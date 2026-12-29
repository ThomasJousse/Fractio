# Roadmap

## Lot 1 — Moteur cœur : trajets A→B avec rallonge et séances sur mesure
- [x] Ajouter sur `ParcoursBoucle` dans `:core` les propriétés calculées `arrivee` (`points.lastOrNull() ?: depart`) et `estBoucle` (sans modifier le schéma JSON ni Room).
- [x] Ajouter dans `GenerateurWaypoints` (`:core`) la génération de points de passage pour un trajet point A → point B direct ou avec rallonge de distance (détours latéraux calibrés et variantes gauche/droite).
- [x] Créer dans `:core` un générateur pur `GenerateurSeancesPourTrace` qui construit 4 propositions de séances complètes (Échauffement, Corps, Retour au calme) calibrées sur la distance d'une trace et le `ProfilVitesses` (Alternance douce, Endurance continue, Fractionné rythmé, Fartlek & variations), avec options de dosage cumulables (`+ de marche`, `+ de footing`, `+ de blocs`) recalibrant les durées pour rester calées sur la distance de la trace.
- [x] Couvrir toute la nouvelle logique métier par des tests unitaires complets dans `:core` (cas normaux, courtes et longues distances, différents profils de vitesses, effets de chaque option de dosage, bornes métier) et vérifier `:core:detekt :core:test`.

## Lot 2 — Routage A→B, recherche d'adresses OSM, carte et guidage vers destination
- [x] Ajouter dans `RouteurBoucle` le calcul d'itinéraire piéton point A → point B avec rallonge de distance optionnelle et variante de détour (ORS si clé → Valhalla piéton → OSRM piéton, avec ajustement du facteur de détour quand rallonge > 0).
- [x] Créer `GeocodeurOsm` dans `app/gps/` pour rechercher gratuitement une adresse ou un lieu (Photon OpenStreetMap avec repli Nominatim, timeouts explicites, taille de réponse bornée, validation stricte des entrées/sorties, User-Agent `Fractio-Android`).
- [x] Adapter `ControleurCarte` et `CarteBoucle` pour afficher un marqueur Départ et un marqueur Arrivée distincts lorsque la trace n'est pas une boucle fermée, et supporter un rappel d'appui sur la carte pour poser un point.
- [x] Adapter `SortieReprise` et `SortieGpsControleur` afin que la cible de recalcul hors-parcours et d'ajustement de fin de parcours utilise la vraie destination (`parcours.arrivee`) tout en préservant à l'identique le comportement des boucles existantes.
- [x] Ajouter des tests unitaires/Robolectric dans `:app` (parseurs géocodage, routage A→B, marqueur arrivée distinct, recalcul vers la vraie destination) et vérifier le build, detekt et les tests.

## Lot 3 — Écran de choix de la trace GPS (Départ, Destination, carte et rallonge)
- [ ] Ajouter la nouvelle destination de navigation dans `Navigation.kt` / `MainActivity.kt` et une carte d'accès bien visible en haut de `EcranSeances` (« Partir d'un trajet GPS ») tout en gardant les 4 onglets actuels.
- [ ] Créer le ViewModel et l'étape 1 de l'écran permettant de choisir Départ (pré-rempli Ma position GPS ou Domicile) et Destination par recherche d'adresse/lieu OU par appui direct sur la carte, avec raccourcis Ma position / Domicile et inversion Départ ↔ Destination.
- [ ] Calculer automatiquement le trajet piéton dès que Départ et Destination sont définis, afficher la distance directe et actuelle, et proposer l'option de rajouter de la distance par pas de ±500 m (sans descendre sous le trajet direct) ainsi qu'un bouton « Autre détour » quand une rallonge est active.
- [ ] Gérer les 4 états UI (chargement, succès, vide, erreur), l'accessibilité de base, les autorisations GPS si besoin, et couvrir le ViewModel et l'étape 1 par des tests dans `:app`.

## Lot 4 — Propositions de séances calibrées sur la trace et lancement guidé
- [ ] Implémenter l'étape 2 du flux affichant les 4 séances construites sur mesure pour la distance de la trace choisie (durée, distance estimée, Frise des allures, détail Échauffement / Corps / Retour au calme).
- [ ] Ajouter les options interactives de dosage (`+ de marche`, `+ de footing`, `+ de blocs` + réinitialisation) qui régénèrent instantanément les propositions calibrées sur la trace.
- [ ] Permettre de démarrer directement la sortie guidée sur cette trace (enregistrement temporaire de la séance générée dans `Depot`, demande des autorisations manquantes et lancement dans `SortieService`) ou d'ouvrir la séance dans `EcranEditeur` pour la personnaliser/conserver.
- [ ] Ajouter des tests UI Compose/Robolectric couvrant le parcours complet (choix de trace, ajustement du dosage, lancement et édition), mettre à jour `GLOSSARY.md` si pertinent, et exécuter la vérification complète (`:core:detekt :app:detekt :core:test :app:testDebugUnitTest :app:lintRelease :app:assembleRelease`).
