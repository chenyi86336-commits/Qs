# 保留 Rust JNI 桥接
-keep class com.qishui.watch.bridge.NativeBridge {
    native <methods>;
}

# 保留 QuickJS Android Wrapper 与 JS 回调桥接
-keep class com.whl.quickjs.** { *; }
-keepclassmembers class * {
    @com.whl.quickjs.wrapper.JSMethod <methods>;
}
-keep class com.qishui.watch.lx.** { *; }

# 保留 Media3 Session 与音频处理器
-keep class androidx.media3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# 剥离冗余调试日志，缩小 DEX 体积
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
