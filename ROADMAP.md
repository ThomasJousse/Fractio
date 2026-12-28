# Roadmap

## Lot 1 — Sécuriser le build release, la CI et les migrations Room
- [x] Compléter les règles R8 / ProGuard (`proguard-rules.pro`) en ajoutant `StatsSortie`, `StatAllure` et `PassageKm` dans `-keep class fr.fractio.core.*`
- [x] Ajouter `:app:lintRelease` dans le workflow GitHub Actions (`apk.yml`)
- [x] Activer `exportSchema = true` dans `BaseDeDonnees.kt` et ajouter un test Robolectric couvrant les migrations Room `MIGRATION_1_2` et `MIGRATION_2_3`

## Lot 2 — Fiabiliser le suivi en direct (GPS, carte et recalcul de boucle)
- [x] Ignorer l'accumulation GPS pendant le compte à rebours de 10 s et unifier la source de distance (`SortieService.kt`, `StatsSortie.kt`) afin de corriger la distance totale et les splits
- [x] Séparer dans `CarteBoucle.kt` la mise à jour du tracé (uniquement quand `parcours` change) de celle du point coureur pour éviter les recompositions coûteuses en direct
- [x] Annuler la requête précédente en cas de double appui sur « Autre boucle » (`EcranDepartBoucle.kt`) et sécuriser `guidage.recalculEnCours` avec un bloc `finally` (`SortieService.kt`)

## Lot 3 — Préserver l'état de l'app, le suivi des séances et la sauvegarde complète
- [x] Persister les séances adaptées (`adapt-*` dans `Depot.kt`), `parcoursADemarrer` (`MainActivity.kt`), ainsi que les stats et la distance déjà parcourue lors de la reprise (`SortieService.kt` / `Reprise`) pour résister à une recréation du processus par Android
- [x] Suivre les séances de programme par ID au lieu du nom en stockant `seanceId` et `seanceOriginaleId` dans `Sortie` (`Progression.kt`, `SortieService.kt`)
- [x] Inclure `domicile` et `calibrationAuto` dans l'export et l'import JSON de `Sauvegarde.kt`

## Lot 4 — Clarifier l'architecture UI et plafonner le cache carte
- [x] Remplacer les `var` de navigation dispersés dans `MainActivity.kt` par un état scellé (`sealed interface Destination`)
- [x] Extraire un `ViewModel` dédié pour `EcranDepartBoucle`
- [x] Découper `EcranProgrammes.kt` et `EcranJournal.kt` en sous-fichiers thématiques
- [x] Plafonner explicitement le cache disque osmdroid (`tileFileSystemCacheMaxBytes`) dans `CarteBoucle.kt`

## Lot 5 — Renforcer la sécurité des clés locales et des mises à jour APK
- [x] Chiffrer le jeton GitHub et la clé OpenRouteService via Android Keystore dans `Reglages.kt`, avec migration automatique des clés déjà enregistrées
- [x] Vérifier la taille ou l'empreinte SHA-256 de l'APK téléchargé dans `MiseAJour.kt` avant de lancer `PackageInstaller`

## Lot 6 — Distance estimée en direct dans l'éditeur de séance
- [ ] Afficher la distance estimée en direct dans le bandeau Résumé de `EcranEditeur.kt`, calculée à partir de `ProfilVitesses`

## Lot 7 — Pilotage fin de la boucle avant le départ
- [ ] Permettre dans `EcranDepartBoucle.kt` de choisir un cap (N / E / S / O), d'inverser le sens (horaire / antihoraire) et d'ajuster la distance cible (± 500 m)

## Lot 8 — Boucles favorites hors-ligne et export GPX
- [ ] Permettre d'enregistrer une boucle réussie (depuis l'écran de départ ou depuis le journal) pour pouvoir la rejouer sans réseau
- [ ] Ajouter un bouton « Exporter en GPX » dans la carte dépliée du journal via le partage Android standard

## Lot 9 — Ressenti de sortie (RPE 1–5), note courte et adaptation de charge
- [ ] Ajouter la saisie d'un ressenti (RPE 1–5) et d'une note courte en fin de sortie ou dans le journal
- [ ] Exploiter le RPE dans `AnalyseurProgression` pour éviter d'augmenter la charge après une séance difficile

## Lot 10 — Tendances et filtres rapides dans le journal
- [ ] Ajouter des graphiques de tendance dans le Journal : volume par plage de 10 jours (en minutes et km) et évolution des allures calibrées
- [ ] Ajouter des filtres rapides dans le Journal : Toutes / Terminées / Avec GPS

## Lot 11 — Mise à jour de la documentation
- [ ] Mettre à jour `README.md`, `PLAN.md` et `GLOSSARY.md` pour refléter l'ensemble des corrections, évolutions d'architecture et nouvelles fonctionnalités
