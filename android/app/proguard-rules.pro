# R8 rules for the release build.
#
# The release APK is minified and its resources shrunk, which is what takes it from 13.4 MB to
# roughly a third of that. These rules cover the surfaces R8 cannot see through: anything reached by
# reflection, by a name in a string, or by an annotation the compiler does not keep.
#
# Every rule here is a "keep the name" for a type the app loads by name, not a blanket exemption.

# Retrofit reads the annotations on the service interface at runtime, so the interface and its
# methods have to survive with their annotations intact.
-keep,allowobfuscation,allowshrinking interface * {
    @retrofit2.http.* <methods>;
}
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# OkHttp ships its own consumer rules; these two keep the platform hooks it reflects into.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Kotlin metadata is read by reflection in a few libraries (kotlinx.serialization, Hilt).
-keepattributes *Annotation*, KotlinMetadata
-keep class kotlin.Metadata { *; }

# Hilt and Dagger generate code that is loaded by name.
-keep,allowobfuscation @interface dagger.hilt.** { *; }
-keep class dagger.hilt.internal.aggregatedroot.codegen.** { *; }

# The app's own model classes are read through org.json field names and through Room's generated
# code, both of which refer to members by name.
-keepclassmembers class com.qenglish.app.** {
    <fields>;
}

# Keep the line numbers so a crash report from the phone can be read against the mapping file.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
