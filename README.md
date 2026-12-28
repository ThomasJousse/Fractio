# Fractio

Appli Android perso pour construire une séance de course à pied minutée, de l'échauffement au retour au calme, et la suivre au casque sans regarder le téléphone — avec boucle GPS guidée optionnelle, programmes évolutifs, suivi du ressenti et journal détaillé.

- Vocabulaire : [`GLOSSARY.md`](GLOSSARY.md) (à respecter dans le code et l'interface)
- Plan et spécification : [`PLAN.md`](PLAN.md)
- Repères techniques : [`AGENTS.md`](AGENTS.md)
- Décisions d'architecture : [`docs/adr/`](docs/adr)

## Fonctionnalités principales

- **Séances et éditeur** : 3 parties (Échauffement, Corps, Retour au calme), étapes en durée et blocs répétés, frise colorée, durée totale et **distance estimée en direct** à partir du profil de vitesses.
- **Programmes et circuits évolutifs** : catalogue intégré (7 plans progressifs et 22 circuits, du très débutant au confirmé), suivi par identifiant de séance, recommandation du jour et adaptation automatique de charge sur plages de 10 jours tenant compte du **ressenti (RPE 1–5)**.
- **Boucle GPS guidée (optionnelle)** : avant le départ, génération d'une boucle piétonne sur OpenStreetMap (Valhalla + repli OSRM sans clé, ou OpenRouteService avec clé facultative), pilotage fin (cap N / E / S / O, sens horaire / antihoraire, distance cible ± 500 m), **boucles favorites hors-ligne**, guidage vocal au casque priorisé derrière les annonces d'allure, recalcul immédiat hors parcours et ajustement dynamique de fin de boucle.
- **Sortie écran éteint** : service de premier plan sur temps monotone (`SystemClock.elapsedRealtime`), décompte de 10 s (sans accumulation GPS), 5 sons d'allure, synthèse vocale française, baisse de la musique, silence pendant les appels, reprise complète après recréation du processus par Android (chrono, parcours GPS, statistiques et calibration).
- **Journal enrichi** : cartes dépliables avec statistiques complètes (vitesse/allure moyenne, passages km, répartition par allure, dénivelé, calories estimées, aperçu du tracé), **ressenti RPE 1–5 et note courte**, **filtres rapides** (Toutes / Terminées / Avec GPS), **graphiques de tendance** (volume par plage de 10 jours en minutes et km, évolution des allures calibrées), enregistrement en boucle favorite et **export GPX** via le partage Android.
- **Réglages et fiabilité** : thème japonais papier washi (clair) / encre sumi (sombre) ou Système, profil de vitesses auto-calibré, domicile de secours, coffre de secrets AES-256-GCM (Android Keystore), sauvegarde/restauration JSON complète et mise à jour APK vérifiée.

## Organisation du code

| Dossier | Contenu |
| --- | --- |
| `core/` (`fr.fractio.core`) | Moteur métier pur Kotlin, sans Android : modèle Séance / Partie / Bloc / Étape, mise à plat, durée, sons, géométrie et guidage GPS, statistiques de sortie, catalogue (7 plans, 22 circuits), progression évolutive et adaptation avec RPE, boucles favorites, export GPX, tendances et filtres du journal, sauvegarde JSON. Testé unitairement. |
| `app/.../donnees/` | Persistance Room v6 (`exportSchema = true`, schémas dans `app/schemas/`, migrations explicites 1→6 non destructives), `Depot` (incluant la persistance des séances adaptées `adapt-*` et des boucles favorites), `Reglages` et chiffrement local AES-256-GCM via Android Keystore (`CoffreSecrets.kt`). |
| `app/.../sortie/` | Service de premier plan découpé : `SortieService`, boucle monotone (`SortieExecution`), contrôleur GPS (`SortieGpsControleur`), notifications (`SortieNotifications`), reprise persistée (`SortieReprise`), système/verrou (`SortieSysteme`), audio (`LecteurAudio`, `CacheSonsAudio`), détection des appels (`DetecteurAppel`) et état observable (`SortieEnDirect`). |
| `app/.../gps/` | Capteur `LocationManager` sans Google Play Services (`CapteurGps`), routage piéton OpenStreetMap (`RouteurBoucle`, `RouteurRequetes`, `RouteurParseurs`), carte `osmdroid` avec cache disque plafonné à 50 Mo (`CarteBoucle`, `ControleurCarte`, `CarteOverlays`) et partage de fichiers `.gpx` (`PartageGpx`). |
| `app/.../ui/` | Écrans Jetpack Compose (Material 3, `Theme` / `PaletteWashi`) : `MainActivity` + `Navigation` (`Destination` scellée), Séances, Éditeur (`EcranEditeur`, `EditeurViewModel`, `EditeurElements`), Programmes (`EcranProgrammes`, `ProgrammeCartes`, `ProgrammeProgression`, `EcranDetailPlan`, `DetailPlanResume`, `DetailPlanSemaine`), Départ boucle (`EcranDepartBoucle`, `DepartBoucleViewModel`, `DepartBoucleEtat`, `DepartBoucleBandeau`, `PilotageBoucle`, `BouclesFavoritesUi`), Sortie & fin avec RPE (`EcranSortie`, `EcranSortieComposants`, `EcranSortieFinie`, `RessentiSortieUi`), Journal (`EcranJournal`, `JournalLigne`, `JournalDetailsSortie`, `JournalMetriques`, `JournalTendances`, `JournalVolumeTendance`, `JournalAlluresTendance`, `JournalVisuels`), Réglages (`EcranReglages`, `ReglagesGpsAudio`, `ReglagesSauvegardeMaj`). |
| `app/.../maj/` | Mise à jour en une touche depuis les Releases GitHub publiques (`MiseAJour`, `MiseAJourIntegrite`) : validation HTTPS/domaine GitHub, vérification de la signature APK, de la taille et de l'empreinte SHA-256 avant `PackageInstaller`. |
| `app/proguard-rules.pro` | Conservation explicite des classes `@Serializable` (`fr.fractio.core`, `RepriseSortie`) et d'osmdroid pour R8 en build release. |

## Construire et vérifier

Prérequis : JDK 17 et SDK Android (pour `:app`). Sous Windows PowerShell, remplacer `./gradlew` par `.\gradlew.bat`.

- Tests du moteur seul (sans SDK Android) :
  ```sh
  FRACTIO_SANS_ANDROID=1 ./gradlew :core:test
  ```
- Tests complets, lint release et APK release :
  ```sh
  ./gradlew --no-daemon :core:test :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
  ```

GitHub Actions (`.github/workflows/apk.yml`) exécute `:core:test`, `:app:testDebugUnitTest`, `:app:lintRelease` et `:app:assembleRelease` à chaque push. Un push sur `main` (ou un lancement manuel avec `publier=true`) publie une Release `vN` avec l'APK signé ; l'appli la propose depuis Réglages › Mise à jour. Ajouter `[captures]` dans un message de commit active l'export des captures d'écran générées en CI.

### Secrets et variables de build (GitHub › Settings › Secrets and variables › Actions)

| Variable / secret | Rôle |
| --- | --- |
| `FRACTIO_KEYSTORE_B64` | Keystore de signature, encodé en base64. **À garder aussi ailleurs** : sans la même clé, une mise à jour ne s'installe pas par-dessus l'appli. |
| `FRACTIO_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `FRACTIO_KEY_ALIAS` | Alias de la clé |
| `FRACTIO_KEY_PASSWORD` | Mot de passe de la clé |
| `FRACTIO_CLE_ORS` _(optionnel)_ | Clé OpenRouteService injectée au build ; sans clé, le routage piéton OpenStreetMap gratuit (Valhalla / OSRM) est utilisé automatiquement. |

Créer un keystore :

```sh
keytool -genkeypair -v -keystore fractio.jks -alias fractio -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 fractio.jks   # → FRACTIO_KEYSTORE_B64
```

### Mise à jour depuis le téléphone

Le dépôt est public : la vérification et le téléchargement des mises à jour dans Réglages › Mise à jour fonctionnent directement sans jeton GitHub. Avant installation, Fractio contrôle que la source reste en HTTPS sur un domaine GitHub autorisé, vérifie la taille, la signature ZIP/APK et l'empreinte SHA-256 (lorsqu'elle est fournie par la Release). La première installation se fait en téléchargeant l'APK depuis la page Releases du dépôt.
