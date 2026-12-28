# Boucle GPS guidée optionnelle par-dessus le moteur minuté

Les étapes d'une séance restent strictement définies en durée (cf. ADR 0002), afin que le cœur de Fractio demeure simple, lisible et rejouable sans GPS.

Une couche GPS **optionnelle** vient s'ajouter autour du départ et de la sortie pour répondre au besoin de rentrer chez soi pile à la fin du chrono :
- conversion de la durée et des allures de la séance en distance cible grâce à un `ProfilVitesses` réglable et auto-calibré ;
- génération d'une boucle piétonne sur OpenStreetMap (Valhalla + repli OSRM gratuits sans clé, ou OpenRouteService `round_trip` si une clé gratuite est renseignée) et affichage sur carte légère (`osmdroid` + tuiles Carto clair/sombre) ;
- guidage vocal au casque Shokz (avec nom de rue, sans distance) en file secondaire derrière les annonces d'allure prioritaires, recalcul immédiat hors parcours et ajustement dynamique de fin de boucle à mi-parcours si l'écart dépasse 15 % ;
- utilisation exclusive de l'API Android native `LocationManager` (aucune dépendance Google Play Services) et activation de `FOREGROUND_SERVICE_TYPE_LOCATION` uniquement lorsque le coureur choisit de partir avec boucle GPS.

> Mise à jour ultérieure : les tuiles Carto initialement prévues ont été remplacées par les tuiles officielles OpenStreetMap (`MAPNIK`) avec un filtre sombre intégré pour le thème nuit (`CarteBoucle.kt`).
