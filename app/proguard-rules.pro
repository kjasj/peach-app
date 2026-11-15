-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Retrofit 接口契约
-keep interface video.peach.android.data.PeachTransport { *; }

# Room 实体与数据库
-keep class video.peach.android.data.CacheRecord { *; }
-keep class video.peach.android.data.PlaybackPosition { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# OkHttp 可选平台 TLS 提供方警告抑制
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
