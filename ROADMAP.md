# Roadmap

## Lot 1 — Fiabiliser l'envoi Santé Connect et la fin de sortie anticipée
- [x] Déplacer l'orchestration de `synchroniserSanteConnectAutomatique` et la mise à jour finale de `SortieEnDirect.mettreAJourSanteConnect` sur `appli.scopeAppli` dans `SortieService.kt` (en ne gardant la garde sur le service actif que pour l'audio et `arreterService()`), afin qu'une destruction de `SortieService` en fin de sortie n'annule pas la synchro ni ne fige l'écran sur « Envoi vers Santé Connect… »
- [x] Gérer proprement les cas limites de fin anticipée et de retour Santé Connect : empêcher un faux message d'échec si `syncSanteConnectActive` est désactivé entre la sauvegarde et la synchro ; clarifier la validation anticipée dans la toute première seconde après le départ (`dureeReelle == 0`) dans `SortieService.kt` et `EcranSortieComposants.kt` ; rappeler la durée prévue sur `EcranSortieFinie.kt` lorsqu'une séance est validée en avance
- [x] Ajouter les tests automatisés de non-régression dans `SortieServiceTest.kt` (notamment fin validée / normale avec `syncSanteConnectActive = true` suivie immédiatement de `onDestroy()`, plus cas limite 0 s) et `FinSortieAnticipeeUiTest.kt` (affichage de la durée prévue en cas de validation anticipée)

## Lot 2 — Rendre l'arrêt de sortie et le tableau de bord plus accessibles et confortables
- [x] Ajouter la sémantique et une action d'accessibilité dédiée (rôle bouton + action TalkBack/clavier déclenchant la même logique de sécurité/dialogue) sur `BoutonMaintenir` dans `Composants.kt`, sans altérer le maintien tactile anti-accident
- [x] Améliorer l'ergonomie et l'accessibilité de `JournalBilanGlobal.kt` et `EcranJournal.kt` : zones tactiles d'au moins 48 dp sur `SelecteurPeriodeBilan` et `EnteteBilanGlobal` (avec `Role.Button`), gestion propre du débordement (`TextOverflow.Ellipsis`) pour « Cette année » sur petit écran ou grande police, et rafraîchissement automatique de la date de référence au retour sur l'écran après minuit
- [x] Ajouter les tests UI correspondants dans `FinSortieAnticipeeUiTest.kt` et `JournalBilanGlobalUiTest.kt` (accessibilité de `BoutonMaintenir`, sélecteur de période sur écran étroit et rafraîchissement de période)

## Lot 3 — Corriger les ronds-points rapprochés, tracer les erreurs silencieuses et solder la dette Detekt
- [ ] Empêcher l'absorption inter-ronds-points dans `NettoyageInstructionsGps.kt` (`absorberParasitesRondsPoints`) lorsque deux ronds-points sont distants de moins de 60 m, afin de ne pas rattacher le nom de rue d'une instruction intermédiaire au mauvais rond-point, et sécuriser la lecture des coordonnées OSRM (`doubleOrNull`) dans `RouteurParseurs.kt`
- [ ] Journaliser sobrement (sans données sensibles) les exceptions actuellement avalées dans `SortieReprise.kt`, `CarteBoucle.kt`, `ControleurCarte.kt`, `SortieGpsControleur.kt` et `DetecteurAppel.kt`
- [ ] Nettoyer les 7 alertes restantes de `app/detekt-baseline.xml` (notamment `departDefaut` inutilisé dans `RouteurParseurs.kt`, `SwallowedException`, `InstanceOfCheckForException`, `UseCheckOrError`, `UseRequire`) et vérifier `:core:detekt` et `:app:detekt` sans baseline résiduelle
- [ ] Ajouter les tests unitaires dédiés dans `NettoyageInstructionsGpsTest.kt` (deux ronds-points rapprochés < 60 m) et `RondsPointsGuidageTest.kt` (coordonnées OSRM partielles/invalides)

## Lot 4 — Alléger les écrans Journal et Réglages
- [ ] Découper `JournalBilanGlobal.kt` (431 lignes) et `EcranJournal.kt` (325 lignes) en sous-fichiers courts (< 300 lignes) et cohérents par responsabilité, sans aucun changement fonctionnel ni visuel
- [ ] Découper `ReglagesGpsAudio.kt` (352 lignes) et `ReglagesSauvegardeMaj.kt` (303 lignes) en sous-fichiers courts (< 300 lignes) par section, en conservant strictement les mêmes comportements et tests au vert

## Lot 5 — Alléger le moteur de sortie et le routage GPS
- [ ] Découper `SortieService.kt` et `SortieExecution.kt` pour passer chaque fichier sous 300 lignes tout en préservant l'ensemble des garanties de cycle de vie, audio, reprise et Santé Connect
- [ ] Découper `AccumulateurStatsSortie.kt` (`:core`) et `RouteurParseurs.kt` (`:app`) pour passer chaque fichier sous 300 lignes sans changer aucune règle métier ni casser la sérialisation, et vérifier l'ensemble de la suite qualité (`detekt`, tests, `lintRelease`, `assembleRelease`)
