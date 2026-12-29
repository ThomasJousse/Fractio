# Fractio

Appli Android perso pour construire une séance de course à pied minutée, de l'échauffement au retour au calme, et la suivre au casque sans regarder le téléphone — avec boucle GPS guidée optionnelle, programmes évolutifs et journal enrichi.

## Langage de la séance

**Séance**:
Un entraînement complet, de l'échauffement au retour au calme, défini à l'avance et rejouable.
_Avoid_: Entraînement, workout, programme

**Partie**:
L'une des trois sections obligatoires d'une séance, dans cet ordre : Échauffement, Corps, Retour au calme. Chacune contient des étapes et des blocs.
_Avoid_: Phase, section

**Échauffement**:
La première partie d'une séance.
_Avoid_: Warm-up

**Corps**:
La partie centrale d'une séance, où se trouve le travail principal.
_Avoid_: Séance principale, main set

**Retour au calme**:
La dernière partie d'une séance.
_Avoid_: Récupération, cool-down

**Étape**:
La plus petite unité d'une séance : une durée fixe courue à une allure donnée.
_Avoid_: Intervalle, phase, segment

**Allure**:
L'intensité d'une étape, choisie dans une liste fixe : Marche, Footing, Tempo, Vite, Sprint.
_Avoid_: Intensité, zone, vitesse

**Bloc**:
Un groupe d'étapes répété un nombre de fois donné. Un bloc ne contient jamais d'autre bloc.
_Avoid_: Série, set, circuit

**Répétition**:
Un passage complet à travers le contenu d'un bloc. Chaque répétition se joue en entier, la dernière comprise.
_Avoid_: Tour, boucle, rep

## Programmes et progression

**Programme** (ou **Plan d'entraînement**):
Une suite progressive de séances organisée en semaines pour un niveau donné (Très débutant, Débutant, Intermédiaire, Confirmé). Ne pas confondre avec la notion interne de déroulé chronologique d'une sortie.
_Avoid_: Séance, cursus

**Circuit**:
Une séance autonome issue du catalogue intégré (alternance, endurance douce, fractionné doux, fartlek & variations), jouable directement sans suivre un plan.
_Avoid_: Bloc, modèle

**Adaptation de charge**:
L'ajustement automatique du volume d'une séance recommandée selon la dynamique récente sur 10 jours et le ressenti de la dernière sortie.
_Avoid_: Reprogrammation, recalibrage

## Pendant la course

**Sortie**:
Une séance effectivement courue, à une date donnée, terminée ou arrêtée.
_Avoid_: Course, exécution, session

**Arrêt**:
La fin volontaire d'une sortie avant la dernière étape. Il n'existe ni pause ni saut d'étape.
_Avoid_: Abandon, annulation

**Reprise de sortie**:
L'état persisté (chrono, parcours GPS, statistiques et calibration) qui permet au service de retrouver une sortie en cours si Android recrée le processus.
_Avoid_: Pause, sauvegarde auto

## GPS et boucles

**Profil de vitesses**:
Les vitesses estimées (en km/h) pour chacune des 5 allures, réglables manuellement et auto-calibrées d'après les sorties GPS. Elles servent à estimer la distance d'une séance et dimensionner une boucle.
_Avoid_: Allure cible, barème

**Boucle GPS**:
Un parcours piéton optionnel partant et revenant au point de départ (ou au domicile), dimensionné d'après la séance, guidé à la voix et personnalisable par points de passage sur la carte. Les étapes restent strictement définies en durée.
_Avoid_: Étape en distance, tracé obligatoire

**Point de passage**:
Un point posé manuellement sur la carte (affiché par une pastille numérotée) par lequel une boucle GPS ou un trajet GPS passe obligatoirement avant de poursuivre ou de revenir au départ.
_Avoid_: Waypoint, épingle, jalon

**Trajet GPS**:
Un parcours piéton (départ → destination ou tracé point par point, ouvert ou fermé en boucle) choisi avant la séance par recherche d'adresse ou appui sur la carte, à partir duquel Fractio propose 4 séances calibrées sur la distance du tracé et guidées.
_Avoid_: Itinéraire libre, route

**Rallonge**:
La distance supplémentaire ajoutée par pas de 500 m à un trajet GPS direct via un détour latéral, sans jamais descendre sous le trajet direct.
_Avoid_: Bonus distance, extension

**Dosage de séance**:
Les options cumulables (`+ de marche`, `+ de footing`, `+ de blocs`) permettant d'ajuster instantanément les 4 séances proposées pour un trajet GPS tout en restant calé sur sa distance.
_Avoid_: Filtres de séance, difficulté

**Cap**:
L'orientation cardinale choisie (Nord, Est, Sud, Ouest) ou variée automatiquement pour tracer une boucle GPS.
_Avoid_: Direction, azimut

**Sens de parcours**:
Le sens de rotation autour d'une boucle GPS : horaire ou antihoraire.
_Avoid_: Orientation

**Boucle favorite**:
Une boucle GPS enregistrée localement (depuis l'écran de départ ou le journal) pour être rejouée hors-ligne sans réseau.
_Avoid_: Parcours cloud, favori temporaire

**Domicile**:
Le point de départ et d'arrivée de secours enregistré dans les réglages, utilisé si le GPS capte mal avant le départ.
_Avoid_: Adresse par défaut

**Export GPX**:
Le fichier standard GPX 1.1 généré à partir du tracé GPS d'une sortie du journal et transmis via le partage Android.
_Avoid_: Export Strava

## Journal et ressenti

**Journal**:
La liste des sorties passées, enrichie de filtres rapides, de tendances et de cartes dépliables détaillées.
_Avoid_: Historique, log

**Filtre rapide**:
La sélection instantanée des sorties affichées dans le journal : Toutes, Terminées ou Avec GPS.
_Avoid_: Recherche avancée

**Tendances**:
Les graphiques synthétiques du journal présentant le volume par plage de 10 jours (en minutes et en km) et l'évolution des allures calibrées.
_Avoid_: Tableau de bord, analytics

**Passage km** (ou **split**):
Le temps, la vitesse et le dénivelé mesurés sur chaque kilomètre complet d'une sortie GPS.
_Avoid_: Lap, tour

**Ressenti (RPE)**:
La note d'effort perçu de 1 (Très facile) à 5 (Très dur), saisie en fin de sortie ou dans le journal et prise en compte par l'analyse de progression.
_Avoid_: Score, fatigue

**Note de sortie**:
Le commentaire court et libre (160 caractères maximum) attaché à une sortie dans le journal.
_Avoid_: Description, mémo long

**Sauvegarde**:
Le fichier JSON (`fractio-sauvegarde-AAAA-MM-JJ.json`) permettant d'exporter et de fusionner séances, journal, progression des programmes, profil de vitesses, domicile, calibration auto et boucles favorites.
_Avoid_: Backup cloud, synchronisation

## Signaux audio

**Signal de changement**:
Le son propre à l'allure de l'étape qui commence, suivi de l'annonce vocale.
_Avoid_: Bip, alerte

**Annonce**:
Phrase parlée qui donne l'allure, la durée et la position dans le bloc.
_Avoid_: Message vocal, TTS

**Guidage vocal**:
Annonce directionnelle secondaire (avec nom de rue, sans distance) émise pendant une boucle GPS derrière les annonces d'allure prioritaires.
_Avoid_: Navigation tour par tour

**Décompte**:
Les trois bips des trois dernières secondes d'une étape.
_Avoid_: Compte à rebours, préavis

**Mi-étape**:
L'annonce du temps restant à la moitié d'une étape de plus de 2 minutes.
_Avoid_: Mi-parcours, rappel
