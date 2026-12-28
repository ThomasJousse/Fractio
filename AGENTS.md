# AGENTS.md — Fractio

## Stack
- **Langage & build :** Kotlin 2.1.0, Gradle 8.14.3, AGP 8.9.1, KSP, JDK 17 (compileSdk 36 / minSdk 29 / targetSdk 35).
- **Modules :**
  - `:core` — moteur métier pur Kotlin (séances, mise à plat, GPS, guidage, stats, sauvegarde JSON avec `kotlinx.serialization`), sans dépendance Android.
  - `:app` — application Android Jetpack Compose (Material 3), Room 2.6.1, osmdroid 6.1.20, Health Connect 1.1.0, Foreground Service audio/GPS (`SortieService`).
- **Tests & qualité :** JUnit 4 (`:core`), Robolectric 4.14.1 + Compose UI Test (`:app`), Detekt 1.23.8 (`config/detekt/detekt.yml`, baseline temporaire `app/detekt-baseline.xml`).

## Commandes vérifiées
Sous Windows PowerShell (avec `ANDROID_HOME` pointant sur le SDK Android, ex. `$env:LOCALAPPDATA\Android\Sdk`) :
- Tests et analyse statique du moteur seul (sans SDK Android) :
  `FRACTIO_SANS_ANDROID=1 ./gradlew :core:detekt :core:test`
- Vérification complète (analyse statique, tests, lint release et APK release) :
  `.\gradlew.bat --no-daemon :core:detekt :app:detekt :core:test :app:testDebugUnitTest :app:lintRelease :app:assembleRelease`

## Invariants d'architecture
1. **`:core` reste pur Kotlin sans Android :** toute logique métier (modèle, calcul de durée, guidage, stats, sauvegarde JSON) vit dans `:core` et est testée sans SDK Android.
2. **Vocabulaire métier français strict (`GLOSSARY.md`) :** respecter les termes du glossaire dans le code et l'UI (Séance, Partie, Étape, Bloc, Allure, Sortie, Journal, etc.).
3. **Sérialisation protégée pour R8 :** toute classe `@Serializable` ajoutée dans `fr.fractio.core` doit être conservée dans `app/proguard-rules.pro`.
4. **Persistance Room versionnée et non destructive :** `exportSchema = true` avec schémas exportés dans `app/schemas/` ; toute évolution de schéma exige une `Migration` explicite préservant les données existantes et couverte par `MigrationsBaseTest.kt`.
5. **Temps monotone pour les sorties :** le chronomètre de sortie repose sur `SystemClock.elapsedRealtime` (et jamais sur l'horloge murale).
