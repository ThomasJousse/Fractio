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

-keep,includedescriptorclasses class fr.fractio.sortie.SortieService$Reprise** { *; }
