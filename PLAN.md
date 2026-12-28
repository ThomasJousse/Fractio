# Fractio — plan et spécification

Fractio est une appli Android perso qui joue une séance de course minutée, de l'échauffement au retour au calme, entièrement guidée au casque Shokz : on peut partir sans regarder le téléphone, et activer en option une boucle GPS guidée à la voix.

Documents liés : [`GLOSSARY.md`](GLOSSARY.md) (vocabulaire strict du code et de l'interface), [`README.md`](README.md) (organisation et build), [`AGENTS.md`](AGENTS.md) (invariants techniques) et [`docs/adr/`](docs/adr) (décisions d'architecture).

## Objectif et périmètre

**En place aujourd'hui**

- Éditeur de séances dans l'appli, avec durée totale, frise colorée et distance estimée en direct selon le profil de vitesses
- Lecture écran éteint avec signaux sonores, annonces vocales et reprise persistée après recréation du processus
- Programmes (7 plans progressifs) et circuits (22 séances autonomes) du très débutant au confirmé, avec suivi par ID, recommandation du jour et adaptation automatique de charge (incluant le ressenti RPE)
- Boucle GPS guidée optionnelle sur OpenStreetMap (Valhalla / OSRM gratuits sans clé, OpenRouteService en option), pilotage fin avant départ (cap, sens, distance cible), boucles favorites hors-ligne et export GPX
- Journal enrichi : cartes dépliables avec statistiques détaillées, ressenti RPE 1–5 et note courte, filtres rapides et graphiques de tendance (volume par 10 jours et évolution des allures calibrées)
- Thème clair (papier washi) / sombre (encre sumi) / Système
- Sauvegarde/restauration JSON complète (séances, journal, progression des programmes, profil de vitesses, domicile, calibration auto et boucles favorites)
- Chiffrement local AES-256-GCM des clés sensibles (Android Keystore), persistance Room v6 versionnée et migrée sans perte, règles R8 vérifiées
- Installation et mises à jour en une touche via le dépôt GitHub public `thomasjousse/fractio`, avec vérification d'intégrité APK (HTTPS GitHub, taille, signature ZIP/APK, SHA-256)

**Hors périmètre (volontairement)**

- Étapes définies en distance : les étapes restent strictement minutées (cf. ADR 0002 et 0003)
- Pause et saut d'étape pendant la sortie
- Pilotage par le bouton du Shokz (il reste à la musique)
- Blocs dans des blocs
- Google Play Services, Strava, Google Fit, Play Store

## Spécification fonctionnelle

### Séance

- Une séance a un nom et toujours 3 parties dans cet ordre : Échauffement, Corps, Retour au calme.
- Chaque partie contient une suite d'étapes et de blocs, dans n'importe quel ordre.
- Étape = durée (min:s, de 5 s à 99 min) + allure (Marche, Footing, Tempo, Vite, Sprint).
- Bloc = nombre de répétitions (2 à 50) + une suite d'étapes. Pas de bloc dans un bloc.
- Chaque répétition est jouée en entier, la dernière comprise.

### Éditeur

- Liste des séances : créer, modifier, dupliquer, supprimer.
- Dans une partie : ajouter une étape ou un bloc, réordonner, supprimer.
- En haut de la séance : durée totale calculée, distance estimée en direct (via `ProfilVitesses`) et frise colorée par allure, de l'échauffement au retour au calme.
- Une partie vide est autorisée (ex. pas de retour au calme), mais la séance doit contenir au moins une étape.
- Enregistrement automatique (et immédiat à la sortie de l'écran).

### Programmes, circuits et progression

- Catalogue intégré : 7 plans sur plusieurs semaines et 22 circuits autonomes, répartis en 4 niveaux (Très débutant, Débutant, Intermédiaire, Confirmé).
- Analyse glissante sur plages de 10 jours (`AnalyseurProgression`) estimant le niveau et la dynamique de charge (Premiers pas, Reprise douce, Rythme régulier, En plein élan).
- Suivi des séances effectuées par identifiant (`seanceId` et `seanceOriginaleId` dans `Sortie`), avec repli sur le nom uniquement pour les anciennes sorties sans identifiant.
- Séances adaptées à la volée (`adapt-*`) persistées localement dans `Depot` pour survivre à une recréation du processus.
- Prise en compte du ressenti (RPE 1–5) de la dernière sortie : après une séance récente jugée difficile (RPE 4 ou 5), la recommandation bascule vers une récupération active plutôt que d'augmenter la charge.
- Possibilité de copier n'importe quelle séance du catalogue dans « Mes séances » pour la personnaliser, et de cocher/décocher manuellement les séances d'un plan.

### Boucle GPS, pilotage fin et favoris hors-ligne

- Avant de lancer une sortie, `EcranDepartBoucle` (piloté par `DepartBoucleViewModel`) permet de partir sans GPS ou avec une boucle piétonne dimensionnée à partir de la durée et du `ProfilVitesses`.
- Résolution du point de départ via le GPS (`LocationManager`), avec repli sur le domicile enregistré dans Réglages.
- Routage piéton OpenStreetMap : OpenRouteService (`round_trip`) si une clé est fournie, sinon Valhalla public, sinon repli automatique sur OSRM.
- Pilotage fin avant départ : choix du cap cardinal (N / E / S / O ou libre), inversion du sens (horaire / antihoraire) et ajustement de la distance cible par pas de ± 500 m (avec annulation de la requête précédente en cas de nouveau clic).
- Boucles favorites hors-ligne : enregistrement d'une boucle réussie depuis l'écran de départ ou depuis le journal (stockage Room + export/import JSON) pour la rejouer sans réseau. Si une sortie ne contient qu'un tracé brut, des repères de virage basiques sont générés automatiquement.
- Carte `osmdroid` : séparation de la mise à jour du tracé et du point coureur, flèches de sens de parcours, filtre sombre en thème nuit et cache disque plafonné à 50 Mo (trim à 40 Mo).

### Sortie

1. Bouton Démarrer → annonce « Départ dans 10 secondes », décompte, puis première étape.
2. Pendant le compte à rebours de 10 s, aucun point GPS n'est accumulé afin de garder la distance totale et les passages km cohérents.
3. Le chrono tourne écran éteint dans un service de premier plan avec notification permanente. Le type de service `location` n'est activé que lorsqu'une boucle GPS est lancée.
4. Une source unique de distance (`StatsSortie`) alimente la distance totale et les passages km.
5. Pas de pause, pas de saut d'étape. Arrêt = appui long sur Arrêter dans l'appli ; la sortie est notée « arrêtée » avec l'étape atteinte.
6. Fin normale → annonce « Séance terminée » + durée, sortie notée « terminée ». L'écran de fin permet de saisir immédiatement le ressenti (RPE 1–5) et une note courte (max 160 caractères).
7. Reprise robuste : l'état de sortie (`RepriseSortie`), le parcours actif, `etatStats` et `etatCalibration` sont persistés pour résister à une recréation du processus par Android, ainsi que `parcoursADemarrer` pendant une demande d'autorisations.

### Audio

| Moment | Ce qu'on entend |
| --- | --- |
| Départ | « Départ dans 10 secondes », puis décompte |
| Début de partie | Nom de la partie avant sa 1re étape (« Corps de séance ») |
| Début d'étape | Son propre à l'allure, puis annonce « Vite, 1 minute, 3 sur 6 » (position dans le bloc seulement si l'étape est dans un bloc) |
| Mi-étape (étape > 2 min) | « Mi-étape, 5 minutes restantes » |
| 3 dernières secondes | 3 bips courts (décompte) |
| Guidage GPS (optionnel) | Annonce de virage avec nom de rue (sans distance), en file secondaire derrière les annonces d'allure ; recalcul immédiat hors parcours et ajustement de fin de boucle à mi-parcours si écart > 15 % |
| Fin de séance | « Séance terminée, 42 minutes » |

- Voix : synthèse vocale Android (TextToSpeech) en français, hors ligne.
- 5 sons distincts, un par allure, du plus grave (Marche) au plus aigu (Sprint).
- Musique en cours (Spotify, Deezer…) : son baissé pendant les annonces puis remonté (audio focus « transient may duck »).
- Appel téléphonique : le chrono continue, les annonces et sons sont muets. Après l'appel, une annonce recale sur l'étape en cours.
- Le bouton du Shokz n'est pas intercepté (pas de `MediaSession` qui capte les boutons).

### Journal

- Une ligne par sortie : date et heure, nom de la séance, terminée ou arrêtée (avec l'étape atteinte), durée réelle et distance éventuelle.
- **Filtres rapides** : Toutes, Terminées, Avec GPS (avec compteurs).
- **Tendances** : carte dépliable avec deux vues graphiques — volume par plage de 10 jours (en minutes et en km) et évolution chronologique des allures calibrées (calculée rétroactivement à partir des sorties GPS du journal).
- **Carte dépliable par sortie** : métriques clés (vitesse/allure moyenne, pourcentage accompli, dénivelé, calories estimées), ressenti RPE 1–5 et note courte éditables, aperçu du tracé GPS, répartition par allure, passages km, enregistrement en boucle favorite hors-ligne, **export GPX 1.1** via le partage Android standard et suppression avec confirmation.

### Sauvegarde et réglages

- **Apparence** : sélecteur Système / Clair (papier washi) / Sombre (encre sumi).
- **GPS & Boucles** : vitesses par allure réglables par pas de 0,5 km/h, calibration automatique activable/désactivable, domicile de secours, clé OpenRouteService optionnelle chiffrée via Android Keystore (`CoffreSecrets.kt`).
- **Sauvegarde** : export/import d'un fichier `fractio-sauvegarde-AAAA-MM-JJ.json` via Storage Access Framework. Inclut séances, journal (avec `seanceId`, `seanceOriginaleId`, `stats`, `ressenti`, `note`), progression des programmes (`seancesCochees` / `seancesDecochees`), `profilVitesses`, `domicile`, `calibrationAuto` et `bouclesFavorites`. Les séances de même nom sont remplacées ; le journal et les boucles favorites sont fusionnés sans doublons.
- **Mise à jour** : vérification et téléchargement directs sur le dépôt GitHub public `thomasjousse/fractio` sans jeton, contrôle HTTPS/domaine GitHub, taille, signature ZIP/APK et empreinte SHA-256 avant `PackageInstaller`.

## Architecture technique

Kotlin 2.1.0 + Jetpack Compose (Material 3), Android 10 minimum (minSdk 29 / targetSdk 35), une seule activité (`MainActivity` avec navigation scellée `Destination`). Le cœur métier vit dans le module `:core` en pur Kotlin, sans dépendance Android.

```
┌───────────────────────────────────────────────────────────────────┐
│ Écrans — Jetpack Compose (`app/.../ui/`)                          │
│ Séances · Éditeur · Programmes · Départ boucle · Sortie ·         │
│ Journal (filtres, tendances, détails, RPE) · Réglages             │
└──────────┬─────────────────────────┬────────────────────┬─────────┘
           ▼                         ▼ lance la sortie    ▼
┌──────────────────────┐   ┌────────────────────────┐   ┌───────────────────────┐
│ Moteur (`:core`)     │──▶│ Service de sortie      │   │ Stockage (`donnees/`) │
│ Séance, Partie,      │   │ (`app/.../sortie/`)    │   │ Room v6 (schémas      │
│ Bloc, Étape, sons,   │   │ Exécution monotone,    │   │ exportés, migrations  │
│ mise à plat, GPS,    │   │ contrôleur GPS,        │   │ 1→6), Depot, Reglages,│
│ progression & RPE,   │   │ reprise persistée,     │   │ CoffreSecrets         │
│ stats, GPX, favoris, │   │ notifications, appels  │   │ (Android Keystore)    │
│ tendances, JSON      │   └───────────┬────────────┘   └───────────────────────┘
└──────────────────────┘               ▼
                         ┌──────────────────────────┐   ┌───────────────────────┐
                         │ Audio & GPS Android      │   │ Mises à jour (`maj/`) │
                         │ SoundPool · TextToSpeech │   │ GitHub Releases       │
                         │ Focus audio · Location   │   │ HTTPS + taille +      │
                         │ osmdroid (cache 50 Mo)   │   │ signature + SHA-256   │
                         └──────────────────────────┘   └───────────────────────┘
```

- **Séparation `:core` / `:app`** : toute la logique métier et les calculs (durée, mise à plat, géométrie/guidage GPS, stats, catalogue, progression/RPE, tendances, GPX, sauvegarde JSON) restent en pur Kotlin testé sans SDK Android.
- **Chrono monotone** : temps écoulé = `SystemClock.elapsedRealtime()` − heure de départ. Aucune dérive cumulée.
- **Service de premier plan** : `mediaPlayback` systématique, `location` activé uniquement lorsqu'une boucle GPS est utilisée, wake lock partiel pendant la sortie.
- **Autorisations** : notifications, service de premier plan, `READ_PHONE_STATE` pour détecter les appels, localisation fine/approximative à la demande pour le GPS, exclusion de l'optimisation batterie.
- **Persistance non destructive** : Room v6 avec `exportSchema = true`, schémas dans `app/schemas/` et migrations explicites 1→6 couvertes par `MigrationsBaseTest.kt`.
- **Sécurité R8** : toutes les classes `@Serializable` de `fr.fractio.core` et `RepriseSortie` sont conservées dans `app/proguard-rules.pro`.

## État d'avancement

Tous les jalons initiaux et les lots d'évolution/fiabilisation sont livrés :

- **J0 à J5 (socle v1)** : dépôt et CI GitHub Actions, moteur `:core`, lecteur audio/service écran éteint, éditeur Room, journal et sauvegarde JSON, mise à jour APK en une touche.
- **Évolutions majeures** : thème sombre washi/sumi, catalogue de programmes et circuits, progression évolutive sur plages de 10 jours, boucle GPS guidée sur OpenStreetMap sans clé API (avec flèches de sens) et journal enrichi à cartes dépliables.
- **Chantiers de fiabilisation et fonctionnalités (Lots 1 à 10)** :
  1. Règles R8 complètes, `:app:lintRelease` en CI, `exportSchema = true` et tests de migrations Room.
  2. Suivi GPS en direct fiabilisé (compte à rebours exclu, source unique de distance, séparation tracé/coureur dans `CarteBoucle`, annulation propre des recalculs avec `finally`).
  3. Reprise après recréation du processus (`adapt-*`, `parcoursADemarrer`, `etatStats`, `etatCalibration`), suivi des programmes par ID et sauvegarde complète (`domicile`, `calibrationAuto`).
  4. Navigation scellée (`Destination`), `DepartBoucleViewModel`, découpage modulaire UI et cache disque osmdroid plafonné à 50 Mo.
  5. Chiffrement des clés locales via Android Keystore (AES-256-GCM) et vérification d'intégrité APK avant installation (puis simplification pour le dépôt public sans jeton GitHub).
  6. Distance estimée en direct dans l'éditeur de séance.
  7. Pilotage fin de la boucle avant le départ (cap N/E/S/O, sens horaire/antihoraire, distance ± 500 m).
  8. Boucles favorites hors-ligne et export GPX 1.1.
  9. Ressenti de sortie (RPE 1–5), note courte et adaptation de charge.
  10. Tendances (volume par 10 jours, allures calibrées) et filtres rapides dans le journal.
  11. Mise à jour de la documentation (`README.md`, `PLAN.md`, `GLOSSARY.md`).

## Tests terrain (à vérifier sur téléphone)

Chaque test se fait sur le téléphone réel, casque Shokz connecté, écran éteint pendant la course :

- [ ] Séance test de 5 min au salon : tous les sons, annonces et décomptes au bon moment
- [ ] Séance de 45 min écran éteint, téléphone dans la poche : aucun décalage de plus de 1 s à la fin
- [ ] Avec Spotify ou Deezer : la musique baisse puis remonte à chaque annonce
- [ ] Appel reçu en plein bloc : annonces muettes, recalage après l'appel, chrono juste
- [ ] Arrêt par appui long : sortie notée « arrêtée » avec la bonne étape
- [ ] Mode économie de batterie actif : la sortie va quand même au bout
- [ ] Boucle GPS avec pilotage fin (cap, sens, ± 500 m), guidage vocal priorisé et recalcul hors parcours
- [ ] Enregistrement d'une boucle favorite hors-ligne, relance en mode avion et export GPX vers une appli tierce
- [ ] Saisie d'un ressenti RPE 4–5 + note en fin de sortie, puis vérification de la recommandation de récupération et des graphiques de tendance/filtres du journal
- [ ] Export JSON vers le Drive, réinstallation, import : séances, journal (avec RPE/stats), programmes, profil de vitesses, domicile et boucles favorites sont restaurés
- [ ] Mise à jour en une touche depuis Réglages › Mise à jour sur une nouvelle Release GitHub

## Risques et parades

| Risque | Parade |
| --- | --- |
| Constructeur (ex. OnePlus) tue l'appli en arrière-plan | Service de premier plan + demande d'exclusion de l'optimisation batterie au 1er lancement |
| Android recrée le processus pendant une sortie ou une demande d'autorisation | `RepriseSortie` (`etatStats`, `etatCalibration`, `parcours`), `adapt-*` et `parcoursADemarrer` persistés |
| Chrono qui dérive sur 45 min | Calcul à partir de `SystemClock.elapsedRealtime()` − heure de départ |
| Synthèse vocale française absente ou lente au 1er mot | Vérification au lancement + préchauffage pendant le compte à rebours de 10 s |
| Annonces couvertes par le vent avec la conduction osseuse | Sons courts et distincts, volume réglable, guidage GPS en file secondaire |
| Stockage excessif de tuiles carte | Cache disque `osmdroid` plafonné à 50 Mo (trim à 40 Mo) |
| Clé API locale exposée en clair | Chiffrement AES-256-GCM via Android Keystore (`CoffreSecrets.kt`) |
| APK corrompu ou source détournée lors d'une mise à jour | HTTPS strict sur domaines GitHub autorisés, contrôle taille, signature ZIP/APK et SHA-256 |
| Régression de sérialisation R8 ou de schéma Room | Règles explicites dans `proguard-rules.pro`, `exportSchema = true` et `MigrationsBaseTest.kt` |
| Perte du téléphone | Export/import JSON complet vers le Drive |

## Décisions d'architecture

- [`docs/adr/0001-appli-native-kotlin.md`](docs/adr/0001-appli-native-kotlin.md) — Appli native Kotlin plutôt qu'une appli web emballée.
- [`docs/adr/0002-temps-seulement-pas-de-gps.md`](docs/adr/0002-temps-seulement-pas-de-gps.md) — Étapes en temps seulement, pas de GPS dans le modèle de séance.
- [`docs/adr/0003-boucle-gps-guidee.md`](docs/adr/0003-boucle-gps-guidee.md) — Boucle GPS guidée optionnelle par-dessus le moteur minuté.
