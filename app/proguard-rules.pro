# FLOWSTATE ProGuard rules
# 默认保留 ML Kit / CameraX / Room 相关类

-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**
