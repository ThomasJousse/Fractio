# Modèles sérialisés en JSON (kotlinx.serialization : sauvegardes, Room, Reprise)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class fr.fractio.core.**$$serializer { *; }
-keepclassmembers class fr.fractio.core.** {
    *** Companion;
}
-keepclasseswithmembers class fr.fractio.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class fr.fractio.core.Element { *; }
-keep class fr.fractio.core.Etape { *; }
-keep class fr.fractio.core.Bloc { *; }
-keep class fr.fractio.core.Allure { *; }
-keep class fr.fractio.core.Seance { *; }
-keep class fr.fractio.core.Sortie { *; }
-keep class fr.fractio.core.FichierSauvegarde { *; }
-keep class fr.fractio.core.PointGps { *; }
-keep class fr.fractio.core.ProfilVitesses { *; }
-keep class fr.fractio.core.DirectionVirage { *; }
-keep class fr.fractio.core.InstructionGps { *; }
-keep class fr.fractio.core.ParcoursBoucle { *; }
-keep class fr.fractio.core.BoucleFavorite { *; }
-keep class fr.fractio.core.StatsSortie { *; }
-keep class fr.fractio.core.StatAllure { *; }
-keep class fr.fractio.core.PassageKm { *; }
-keep class fr.fractio.core.PointTraceAllure { *; }
-keep class fr.fractio.core.EtatStatsSortie { *; }
-keep class fr.fractio.core.EtatCalibration { *; }

-keep,includedescriptorclasses class fr.fractio.sortie.RepriseSortie** { *; }

# osmdroid (carte OpenStreetMap)
-dontwarn org.osmdroid.**
-keep class org.osmdroid.** { *; }
