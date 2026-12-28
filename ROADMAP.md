# Roadmap

## Lot 1 — Poser le socle Santé Connect et l'écran d'explication des autorisations
- [x] Ajouter la dépendance stable `androidx.health.connect:connect-client:1.1.0` dans `app/build.gradle.kts`
- [x] Déclarer les permissions d'écriture (`WRITE_EXERCISE`, `WRITE_DISTANCE`), la visibilité du paquet Santé Connect (`<queries>`) et les intents d'explication Android ≤ 13 et Android 14+ dans `AndroidManifest.xml`
- [x] Créer une petite activité dédiée (`ActiviteConfidentialiteSanteConnect.kt`) affichant l'explication demandée par Santé Connect sans perturber `MainActivity`
- [x] Ajouter le réglage local persisté `syncSanteConnectActive` (`StateFlow<Boolean>`, `false` par défaut, non inclus dans les sauvegardes JSON) dans `Reglages.kt`

## Lot 2 — Créer la synchronisation Santé Connect fiable et testée
- [x] Créer `SyncSanteConnect.kt` en séparant la conversion pure d'une `Sortie` et la passerelle injectable vers `HealthConnectClient`
- [x] Construire `ExerciseSessionRecord` (`EXERCISE_TYPE_RUNNING`) et `DistanceRecord` (uniquement si distance GPS > 0 et `WRITE_DISTANCE` accordée) en mode `Metadata.activelyRecorded` (type téléphone) avec identifiants anti-doublon distincts (`fractio-sortie-<id>`, `fractio-distance-<id>`)
- [x] Gérer les 3 états du SDK (disponible, mise à jour/installation requise, indisponible), les permissions partielles (`WRITE_EXERCISE` seule) et toute erreur système sans jamais bloquer ni faire planter Fractio
- [x] Couvrir tous les cas normaux et limites par des tests unitaires dédiés (conversion, durée nulle, distance présente/absente, permission partielle, erreur/révocation, idempotence)

## Lot 3 — Ajouter la section Santé Connect dans les Réglages et l'envoi manuel dans le Journal
- [x] Créer `ReglagesSanteConnect.kt` et l'afficher dans `EcranReglages.kt` : interrupteur d'activation, demande de permissions, état lisible (y compris distance non autorisée ou Santé Connect à installer/mettre à jour), rafraîchissement au retour (`compteurRetours()`) et bouton « Ouvrir Santé Connect »
- [x] Ajouter le bouton « Envoyer vers Santé Connect » dans la fiche dépliée d'une sortie (`EcranJournal.kt`, `JournalLigne.kt`, `JournalDetailsSortie.kt`) pour toute sortie de durée > 0, avec état de chargement anti-double-clic et retour visuel clair

## Lot 4 — Déclencher l'envoi automatique en fin de sortie terminée et vérifier la release
- [ ] Déclencher l'envoi Santé Connect automatiquement uniquement pour les sorties réellement terminées (`terminee == true` et `dureeSecondes > 0`) quand le réglage est activé, après sauvegarde réussie et affichage de l'écran de fin, avant la fermeture de `SortieService` avec court délai plafond non bloquant (`SortieExecution.kt`, `SortieService.kt`)
- [ ] Ajouter les tests de non-régression dans `SortieServiceTest.kt` (sortie terminée vs sortie arrêtée, tolérance aux erreurs) et valider la chaîne complète (`:core:test`, `:app:testDebugUnitTest`, `:app:lintRelease`, `:app:assembleRelease`)

## Lot 5 — Fiabiliser la fin de sortie, le démarrage GPS et le refus de localisation
- [ ] Enregistrer la sortie au journal sur `appli.scopeAppli` avec gestion d'erreur et n'effacer `sortieEnCours` qu'une fois l'écriture réussie (`SortieService.kt`)
- [ ] Remplacer la variable statique `parcoursEnAttente` en RAM par la persistance (`parcoursADemarrer`) pour ne pas perdre la boucle choisie au démarrage (`SortieService.kt`, `MainActivity.kt`)
- [ ] Vérifier le résultat de la permission de localisation après la demande dans `MainActivity.kt` : en cas de refus, démarrer sans guidage GPS plutôt qu'afficher un bandeau GPS figé à 0 m
- [ ] Couvrir ces scénarios par des tests Robolectric dédiés (`SortieServiceTest.kt` / `OptimisationsTest.kt`)

## Lot 6 — Terminer le durcissement réseau, la validation JSON et les derniers retours d'erreur
- [ ] Plafonner la taille des réponses HTTP dans `RouteurRequetes.kt` et journaliser les replis ORS / Valhalla / OSRM dans `RouteurBoucle.kt`
- [ ] Valider les coordonnées GPS importées (`domicile`, `PointGps` dans les bornes WGS84 finies) dans `Sauvegarde.kt`, avec tests unitaires dans `:core`
- [ ] Afficher un message clair en cas de refus de localisation dans `ReglagesGpsAudio.kt` et protéger les actions base de données dans `EcranSeances.kt`, `EditeurViewModel.kt` / `EcranEditeur.kt` et `EcranJournal.kt` avec retour d'erreur visible

## Lot 7 — Améliorer les états de chargement, l'anti-double-clic et l'accessibilité
- [ ] Bloquer les doubles appuis sur « Rechercher une mise à jour », « Enregistrer ma position » et « Exporter / Importer » (`ReglagesSauvegardeMaj.kt`, `ReglagesGpsAudio.kt`) avec état de chargement visible, et remonter la progression de téléchargement sur le thread principal
- [ ] Afficher un état de chargement discret pendant la lecture initiale en base sur `EcranSeances.kt`, `EcranEditeur.kt` et `EcranJournal.kt`
- [ ] Passer les contrôles compacts (`−`/`+` vitesses dans `ReglagesGpsAudio.kt`, répétitions dans `EditeurElements.kt`, pastille à cocher dans `DetailPlanSemaine.kt`) à une zone tactile d'au moins 48 dp avec descriptions vocales explicites

## Lot 8 — Ajouter l'analyse statique Kotlin et combler les derniers angles morts de tests
- [ ] Configurer l'analyse statique Kotlin (`detekt`) dans Gradle et dans le workflow GitHub Actions (`.github/workflows/apk.yml`) pour surveiller `:core` et `:app`
- [ ] Ajouter des tests unitaires dédiés à `EditeurViewModel` (enregistrement automatique, fermeture, réordonnancement) et au suivi GPS dans `SortieService`
