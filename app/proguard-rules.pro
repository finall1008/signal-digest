# Keep kotlinx.serialization, OkHttp, and WorkManager reflection intact for R8 release builds.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**

-keepclassmembers @kotlinx.serialization.Serializable class dev.finall.signaldigest.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.finall.signaldigest.**$$serializer { *; }

# WorkManager 2.10 RoomDatabase & Worker reflection constructors
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(...); }
