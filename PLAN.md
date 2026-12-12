# Fractio — plan de développement

Fractio est une appli Android perso qui joue une séance de course minutée, de l'échauffement au retour au calme, entièrement guidée au casque Shokz : on ne regarde jamais le téléphone pendant la sortie.

Documents liés : `GLOSSARY.md` (vocabulaire, à respecter dans le code et l'interface) et `docs/adr/` (décisions d'architecture).

## Objectif et périmètre

**Dans la v1**

- Éditeur de séances dans l'appli, avec durée totale et frise colorée
- Lecture de la séance avec signaux sonores et annonces vocales, écran éteint
- Journal des sorties
- Export/import d'un fichier de sauvegarde
- Installation et mises à jour via un dépôt GitHub privé `thomasjousse/fractio`

**Hors périmètre (volontairement)**

- GPS, distance, allure mesurée
- Pause et saut d'étape pendant la sortie
- Pilotage par le bouton du Shokz (il reste à la musique)
- Blocs dans des blocs
- Séances d'exemple, Strava, Google Fit, Play Store

## Spécification fonctionnelle

### Séance

- Une séance a un nom et toujours 3 parties dans cet ordre : Échauffement, Corps, Retour au calme.
- Chaque partie contient une suite d'étapes et de blocs, dans n'importe quel ordre.
- Étape = durée (min:s, de 5 s à 99 min) + allure (Marche, Footing, Tempo, Vite, Sprint).
- Bloc = nombre de répétitions (2 à 50) + une suite d'étapes. Pas de bloc dans un bloc.
- Chaque répétition est jouée en entier, la dernière comprise.

### Éditeur

- Liste des séances : créer, modifier, dupliquer, supprimer. L'appli démarre vide.
- Dans une partie : ajouter une étape ou un bloc, réordonner par glisser, supprimer.
- En haut de la séance : durée totale calculée + frise colorée par allure, de l'échauffement au retour au calme.
- Une partie vide est autorisée (ex. pas de retour au calme), mais la séance doit contenir au moins une étape.

### Sortie

1. Bouton Démarrer → annonce « Départ dans 10 secondes », décompte, puis première étape.
2. Le chrono tourne écran éteint, dans un service de premier plan avec notification permanente (lecture seule, sans boutons).
3. Pas de pause, pas de saut d'étape.
4. Arrêt = appui long sur le bouton Arrêter dans l'appli. La sortie est notée « arrêtée » avec l'étape atteinte.
5. Fin normale → annonce « Séance terminée » + durée, sortie notée « terminée ».
6. À l'allumage de l'écran : allure en cours en très gros, temps restant de l'étape, répétition « 3 / 6 », partie en cours, temps total restant. L'écran s'éteint normalement (pas de maintien allumé).

### Audio

| Moment | Ce qu'on entend |
| --- | --- |
| Départ | « Départ dans 10 secondes », puis décompte |
| Début de partie | Nom de la partie avant sa 1re étape (« Corps de séance ») |
| Début d'étape | Son propre à l'allure, puis annonce « Vite, 1 minute, 3 sur 6 » (position dans le bloc seulement si l'étape est dans un bloc) |
| Mi-étape (étape > 2 min) | « Mi-étape, 5 minutes restantes » |
| 3 dernières secondes | 3 bips courts (décompte) |
| Fin de séance | « Séance terminée, 42 minutes » |

- Voix : synthèse vocale Android (TextToSpeech) en français, hors ligne.
- 5 sons distincts, un par allure, du plus grave (Marche) au plus aigu (Sprint).
- Musique en cours (Spotify, Deezer…) : son baissé pendant les annonces puis remonté (audio focus « transient may duck »).
- Appel téléphonique : le chrono continue, les annonces et sons sont muets. Après l'appel, une annonce recale sur l'étape en cours.
- Le bouton du Shokz n'est pas intercepté : il pilote toujours la musique (pas de MediaSession qui capte les boutons).

### Journal

- Une ligne par sortie : date et heure, nom de la séance, terminée ou arrêtée (avec l'étape atteinte), durée réelle.
- Supprimer une ligne possible. Pas de statistiques.

### Sauvegarde

- Exporter : crée un fichier `fractio-sauvegarde-AAAA-MM-JJ.json` (séances + journal) via le sélecteur de fichiers Android (Storage Access Framework), donc enregistrable directement sur le Drive.
- Importer : relit ce fichier ; les séances de même nom sont remplacées, le journal est fusionné sans doublons.

## Architecture technique

Kotlin + Jetpack Compose, Android 10 minimum (minSdk 29), une seule activité. Le cœur est le service de sortie : tout ce qui doit tenir écran éteint y vit, l'écran n'est qu'un spectateur.

```
┌──────────────────────────────────────────────────────────────┐
│ Écrans — Jetpack Compose                                     │
│ Séances · Éditeur · Sortie · Journal · Réglages              │
└──────────┬─────────────────────┬───────────────────┬─────────┘
           ▼                     ▼ lance la sortie   ▼
┌──────────────────┐   ┌──────────────────────┐   ┌──────────────────┐
│ Domaine          │──▶│ Service de sortie    │   │ Stockage         │
│ Séance, Partie,  │   │ Service premier plan │   │ Room : séances   │
│ Bloc, Étape      │   │ Chrono sur horloge   │   │ + journal        │
│ Mise à plat      │   │ Planning des signaux │   │ Export/import    │
│ Durée totale     │   │                      │   │ JSON (SAF)       │
└──────────────────┘   └──────────┬───────────┘   └──────────────────┘
                                  ▼
┌──────────────────────────────────────────────────────────────┐
│ Android, côté audio                                          │
│ Sons — SoundPool   │ Voix — TextToSpeech │ Focus audio       │
│ 5 sons d'allure,   │ français, hors      │ baisse la musique,│
│ bips du décompte   │ ligne               │ muet pendant appel│
└──────────────────────────────────────────────────────────────┘
```

- **Mise à plat** : avant le départ, la séance est transformée en liste chronologique d'étapes, chacune avec son heure de début prévue, sa partie et sa position (« 3 sur 6 »). Le service ne fait que dérouler cette liste. Fonction pure, testée unitairement.
- **Chrono** : temps écoulé = horloge système (`SystemClock.elapsedRealtime`) − heure de départ. Les signaux sont déclenchés par rapport à ce temps, donc aucune dérive cumulée.
- **Service** : foreground service de type `mediaPlayback`, wake lock partiel pendant la sortie.
- **Autorisations** : notifications, service de premier plan (type média), état du téléphone (READ_PHONE_STATE) pour détecter les appels, demande d'exclusion de l'optimisation batterie.
- **Mise à jour** : l'appli interroge la dernière Release du dépôt GitHub et propose d'installer le nouvel APK, comme l'appli « Gamme trottinettes Decathlon » (dépôt `thomasjousse/offre-trottinettes`).

## Plan par jalons

Six jalons, chacun livré en APK testable sur le téléphone. On ne passe au suivant que si le critère de validation est atteint.

1. **J0 — Socle.** Création du dépôt privé `thomasjousse/fractio`, projet Kotlin + Compose, workflow GitHub Actions qui fabrique l'APK signé et le publie en Release, `GLOSSARY.md`, `PLAN.md` et ADR copiés.
    - Validation : une appli « Fractio » vide s'installe depuis la Release.
2. **J1 — Moteur de séance.** Modèle Séance / Partie / Bloc / Étape, mise à plat en liste chronologique d'étapes, calcul de la durée totale, tests automatiques.
    - Validation : les tests confirment l'ordre et la durée de 3 séances types (dont 6 × (1 min Vite / 1 min Marche)).
3. **J2 — Lecteur audio, séance codée en dur.** Service de premier plan, chrono basé sur l'horloge, 5 sons d'allure, décompte, mi-étape, annonces vocales, baisse de la musique, silence pendant les appels, arrêt par appui long, écran de sortie.
    - Validation : les 4 premiers tests terrain passés.
4. **J3 — Éditeur.** Liste des séances, édition des 3 parties, étapes et blocs, glisser pour réordonner, durée totale + frise, stockage local (Room).
    - Validation : Thomas monte seul sa vraie séance de fractionné en moins de 3 min.
5. **J4 — Journal et sauvegarde.** Enregistrement des sorties, écran Journal, export/import JSON.
    - Validation : test terrain de restauration passé.
6. **J5 — Mise à jour en une touche + finitions.** Bouton « Mettre à jour » qui vérifie la dernière Release GitHub, icône, réglage du volume des annonces, exclusion batterie guidée.
    - Validation : tous les tests terrain passés, première vraie sortie sans sortir le téléphone.

Le jalon le plus risqué (J2, tenue écran éteint) passe avant l'éditeur : si ça coince, on le sait avant d'avoir construit le reste.

## Tests terrain

Chaque test se fait sur le OnePlus 10T, Shokz connecté, écran éteint dès le départ.

- [ ] Séance test de 5 min au salon : tous les sons, annonces, décomptes au bon moment
- [ ] Séance de 45 min écran éteint, téléphone dans la poche : aucun décalage de plus de 1 s à la fin
- [ ] Avec Spotify ou Deezer : la musique baisse puis remonte à chaque annonce
- [ ] Appel reçu en plein bloc : annonces muettes, recalage après l'appel, chrono juste
- [ ] Arrêt par appui long : sortie notée « arrêtée » avec la bonne étape
- [ ] Mode économie de batterie OnePlus activé : la sortie va quand même au bout
- [ ] Export sur le Drive, désinstallation, réinstallation, import : tout est revenu
- [ ] Première vraie sortie de fractionné sans jamais sortir le téléphone

## Risques

| Risque | Parade |
| --- | --- |
| OnePlus tue l'appli en arrière-plan | Service de premier plan + demande d'exclusion de l'optimisation batterie au 1er lancement |
| Chrono qui dérive sur 45 min | Calcul à partir de l'heure de départ, jamais par additions de « 1 seconde » |
| Synthèse vocale française absente ou lente au 1er mot | Test au lancement + préchauffage de la voix pendant le compte à rebours de 10 s |
| Annonces couvertes par le vent avec la conduction osseuse | Sons courts et aigus, volume des annonces réglable |
| Perte du téléphone | Export/import vers le Drive |

## Décisions d'architecture

- `docs/adr/0001-appli-native-kotlin.md` — Appli native Kotlin plutôt qu'une appli web emballée.
- `docs/adr/0002-temps-seulement-pas-de-gps.md` — Étapes en temps seulement, pas de GPS.
