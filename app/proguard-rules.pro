# 锁死 JNI 桥接类与 native 方法，防止 R8 混淆/裁剪导致 UnsatisfiedLinkError 闪退
-keep class com.qishui.watch.bridge.NativeBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
