# Native JNI bridge (libwebp / studio.cpp)
-keep class com.stickerstudio.NativeWebp { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Android entrypoints & ContentProvider
-keep class com.stickerstudio.StickerProvider { *; }
-keep class com.stickerstudio.StudioApplication { *; }
-keep class com.stickerstudio.MainActivity { *; }

# Room entities, relations, and database
-keep class com.stickerstudio.Pack { *; }
-keep class com.stickerstudio.Sticker { *; }
-keep class com.stickerstudio.PackContents { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Glide GifDecoder (called from Kotlin during GIF inspection/decoding)
-keep class com.bumptech.glide.gifdecoder.** { *; }
