# Add project specific ProGuard rules here.
# 本项目 release 未开启混淆；以下规则供将来开启混淆时保留 libsu / Room / Gson 反射用到的成员。

# libsu
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# Gson TypeToken 等泛型信息
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken