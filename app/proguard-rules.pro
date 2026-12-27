# 锁死 JNI 桥接类与 native 方法，防止 R8 混淆/裁剪导致 UnsatisfiedLinkError 闪退
-keep class com.qishui.watch.bridge.NativeBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# 保护 QuickJS Android Wrapper 反射与 JNI 桥接
-keep class com.whl.quickjs.** { *; }
-dontwarn com.whl.quickjs.**

# 保护后台媒体播放服务
-keep class com.qishui.watch.player.QishuiMediaService { *; }
