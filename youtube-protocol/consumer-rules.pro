# MediaServiceCore uses Gson models and Retrofit interface annotations.
-keepattributes Signature,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault,InnerClasses,EnclosingMethod
-keep class com.liskovsoft.youtubeapi.** { *; }
-keep interface com.liskovsoft.youtubeapi.** { *; }
-keep class com.liskovsoft.mediaserviceinterfaces.** { *; }
-keep class com.eclipsesource.v8.** { *; }
# dnsjava's optional desktop JDK service providers are absent on Android.
-dontwarn sun.net.spi.nameservice.NameService
-dontwarn sun.net.spi.nameservice.NameServiceDescriptor
# Keep the generic endpoints of Retrofit method signatures under R8 full mode.
-keep,allowoptimization,allowobfuscation interface retrofit2.Call
-keep,allowoptimization,allowobfuscation class retrofit2.Response
-keep,allowoptimization,allowobfuscation class io.reactivex.Observable
# JsonPathTypeAdapter reflects on token and response constructors.
-keep class com.liskovsoft.googlecommon.** { *; }
-keep interface com.liskovsoft.googlecommon.** { *; }
-keep class com.liskovsoft.googleapi.** { *; }
# Preserve the upstream URL tokenizer and separator values.
-keep class com.liskovsoft.sharedutils.querystringparser.** { *; }
# SABR manifests and protobuf-lite messages require their schema fields at runtime.
-keep class com.google.android.exoplayer2.source.sabr.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
