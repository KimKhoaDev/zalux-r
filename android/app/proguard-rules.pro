-keep class io.zalux.android.bridge.** { *; }
-keep interface io.zalux.android.bridge.** { *; }
-keepclassmembers class io.zalux.android.bridge.ZaloBridge {
    native <methods>;
}
-keepclassmembers class * implements io.zalux.android.bridge.EventCallback {
    void onEvent(java.lang.String, java.lang.String);
}
