# Fractio

Appli Android perso pour construire une séance de course à pied minutée, de l'échauffement au retour au calme, et la suivre au casque sans regarder le téléphone.

- Vocabulaire : [`GLOSSARY.md`](GLOSSARY.md) (à respecter dans le code et l'interface)
- Plan et spécification : [`PLAN.md`](PLAN.md)
- Décisions : [`docs/adr/`](docs/adr)

## Organisation du code

| Dossier | Contenu |
| --- | --- |
| `core/` | Moteur de séance en Kotlin pur, sans Android : modèle Séance / Partie / Bloc / Étape, mise à plat, durée totale, signaux et annonces de la sortie, sauvegarde JSON, sons. Testé unitairement. |
| `app/.../sortie/` | Service de premier plan qui joue la sortie : chrono sur `SystemClock.elapsedRealtime`, sons (SoundPool), voix (TextToSpeech), focus audio, détection des appels, journal. |
| `app/.../donnees/` | Stockage Room (séances + journal) et réglages. |
| `app/.../ui/` | Écrans Compose : Séances, Éditeur, Sortie, Journal, Réglages. |
| `app/.../maj/` | Mise à jour en une touche depuis les Releases GitHub. |

## Construire

- Tests du moteur, sans SDK Android : `FRACTIO_SANS_ANDROID=1 ./gradlew :core:test`
- APK : `./gradlew :app:assembleRelease` (JDK 17 + SDK Android)

GitHub Actions (`.github/workflows/apk.yml`) lance les tests et fabrique l'APK à chaque push. Un push sur `main` publie en plus une Release `vN` avec l'APK signé ; l'appli la trouve depuis Réglages › Mise à jour.

### Secrets du dépôt (Settings › Secrets and variables › Actions)

| Secret | Rôle |
| --- | --- |
| `FRACTIO_KEYSTORE_B64` | Keystore de signature, encodé en base64. **À garder aussi ailleurs** : sans la même clé, une mise à jour ne s'installe pas par-dessus l'appli. |
| `FRACTIO_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `FRACTIO_KEY_ALIAS` | Alias de la clé |
| `FRACTIO_KEY_PASSWORD` | Mot de passe de la clé |
| `FRACTIO_JETON_MAJ` | Facultatif : jeton GitHub en lecture seule intégré à l'APK, pour ne pas avoir à le saisir dans Réglages |

Créer un keystore :

```sh
keytool -genkeypair -v -keystore fractio.jks -alias fractio -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 fractio.jks   # → FRACTIO_KEYSTORE_B64
```

### Mise à jour depuis le téléphone

Le dépôt est privé : l'appli a besoin d'un jeton GitHub « fine-grained » limité au dépôt `fractio`, avec le seul droit *Contents : Read-only*. Il se saisit une fois dans Réglages › Mise à jour (ou s'intègre au build via `FRACTIO_JETON_MAJ`). La première installation se fait en téléchargeant l'APK depuis la page Releases du dépôt.
