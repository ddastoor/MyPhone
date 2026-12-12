# MyPhone R8 rules.
#
# App code is shrunk and optimized like any other code (Android keeps the activities, services,
# receivers and providers named in the manifest by itself). What has to stay is listed below.

# Readable stack traces for "Report an issue" and AppLog: package names, source files, line numbers.
-keepattributes SourceFile,LineNumberTable
-keeppackagenames com.myphone.dialer.**
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# kotlinx.serialization (Vault backups): generated serializers are found through these members.
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class kotlinx.serialization.json.** { *; }
