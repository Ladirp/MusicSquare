# Zmenšení kódu (R8) je zapnuté pro release. Knihovny volané z nativního kódu (JNI)
# nebo načítané reflexí se musí zachovat celé, jinak by aplikace za běhu spadla.

# FFmpeg dekodér (Media3 ho načítá reflexí, nativní kód volá zpět Javu)
-keep class androidx.media3.decoder.** { *; }
# LibVLC (převod WMA) – nativní knihovna volá zpět třídy org.videolan
-keep class org.videolan.** { *; }
-dontwarn org.videolan.**
# TensorFlow Lite (rozpoznání žánru)
-keep class org.tensorflow.** { *; }
-dontwarn org.tensorflow.**
# Databáze Room – entity a DAO
-keep class cz.musicsquare.data.db.** { *; }
# WorkManager vytváří workery podle názvu třídy
-keep class * extends androidx.work.ListenableWorker { <init>(...); }
# Zásobníky chyb s čísly řádků
-keepattributes SourceFile,LineNumberTable
# NAS (smbj + Bouncy Castle): zprávy a události se zpracovávají reflexí
-keep class com.hierynomus.** { *; }
-dontwarn com.hierynomus.**
-keep class net.engio.mbassy.** { *; }
-dontwarn net.engio.mbassy.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn com.google.ai.edge.litert.**
