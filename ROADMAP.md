# Roadmap

## Lot 1 — Fiabiliser la fin de sortie, le démarrage GPS et le refus de localisation
- [ ] Enregistrer la sortie au journal sur `appli.scopeAppli` avec gestion d'erreur et n'effacer `sortieEnCours` qu'une fois l'écriture réussie (`SortieService.kt`)
- [ ] Remplacer la variable statique `parcoursEnAttente` en RAM par la persistance (`parcoursADemarrer`) pour ne pas perdre la boucle choisie au démarrage (`SortieService.kt`, `MainActivity.kt`)
- [ ] Vérifier le résultat de la permission de localisation après la demande dans `MainActivity.kt` : en cas de refus, démarrer sans guidage GPS plutôt qu'afficher un bandeau GPS figé à 0 m
- [ ] Couvrir ces scénarios par des tests Robolectric dédiés (`SortieServiceTest.kt` / `OptimisationsTest.kt`)

## Lot 2 — Terminer le durcissement réseau, la validation JSON et les derniers retours d'erreur
- [ ] Plafonner la taille des réponses HTTP dans `RouteurRequetes.kt` et journaliser les replis ORS / Valhalla / OSRM dans `RouteurBoucle.kt`
- [ ] Valider les coordonnées GPS importées (`domicile`, `PointGps` dans les bornes WGS84 finies) dans `Sauvegarde.kt`, avec tests unitaires dans `:core`
- [ ] Afficher un message clair en cas de refus de localisation dans `ReglagesGpsAudio.kt` et protéger les actions base de données dans `EcranSeances.kt`, `EditeurViewModel.kt` / `EcranEditeur.kt` et `EcranJournal.kt` avec retour d'erreur visible

## Lot 3 — Améliorer les états de chargement, l'anti-double-clic et l'accessibilité
- [ ] Bloquer les doubles appuis sur « Rechercher une mise à jour », « Enregistrer ma position » et « Exporter / Importer » (`ReglagesSauvegardeMaj.kt`, `ReglagesGpsAudio.kt`) avec état de chargement visible, et remonter la progression de téléchargement sur le thread principal
- [ ] Afficher un état de chargement discret pendant la lecture initiale en base sur `EcranSeances.kt`, `EcranEditeur.kt` et `EcranJournal.kt`
- [ ] Passer les contrôles compacts (`−`/`+` vitesses dans `ReglagesGpsAudio.kt`, répétitions dans `EditeurElements.kt`, pastille à cocher dans `DetailPlanSemaine.kt`) à une zone tactile d'au moins 48 dp avec descriptions vocales explicites

## Lot 4 — Ajouter l'analyse statique Kotlin et combler les derniers angles morts de tests
- [ ] Configurer l'analyse statique Kotlin (`detekt`) dans Gradle et dans le workflow GitHub Actions (`.github/workflows/apk.yml`) pour surveiller `:core` et `:app`
- [ ] Ajouter des tests unitaires dédiés à `EditeurViewModel` (enregistrement automatique, fermeture, réordonnancement) et au suivi GPS dans `SortieService`
