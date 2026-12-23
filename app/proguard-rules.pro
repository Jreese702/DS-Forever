# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile




# From Winlator
-dontobfuscate

# JNI calls these interface methods through GetMethodID, not a Java call site.
# Keep declarations too: implementation-only rules do not preserve the SAM contract.
-keep interface com.jrees.wowcompanion.IndoorGeneratorNative$Source {
    byte[] read(int);
}
-keep interface com.jrees.wowcompanion.IndoorGenerator$Yield {
    void point();
}
-keepclassmembers class * implements com.jrees.wowcompanion.IndoorGeneratorNative$Source {
    public byte[] read(int);
}
-keepclassmembers class * implements com.jrees.wowcompanion.IndoorGenerator$Yield {
    public void point();
}

# Vulkan/LSFG use FindClass and exact names; Java call-site liveness is insufficient.
-keep class com.winlator.core.AppUtils {
    public static java.lang.String getNativeLibDir(android.content.Context);
}
-keep class com.winlator.contents.AdrenotoolsManager {
    public <init>(android.content.Context);
    public java.lang.String getLibraryName(java.lang.String);
}

# Timber Logging
-keep class timber.log.Timber { *; }
-keep class app.gamenative.ReleaseTree { *; }


-keep class horizon.** { *; }
-keep class com.meta.horizon.** { *; }
-dontwarn horizon.**
-dontwarn com.meta.horizon.**

# Samsung Performance SDK (bundled stub jar, referenced by powercontrol Samsung driver)
-keep class com.samsung.sdk.sperf.** { *; }
-dontwarn com.samsung.sdk.sperf.**


# DS Forever streaming (S1 "Chooser"): Streaming's entry is found by name (StreamEntries.PLUGIN, a Kotlin object's INSTANCE)
-keep class app.gamenative.stream.DsStreamEntry { *; }

# Streaming (stream1 on the Thor: "no static method MoonBridge.bridgeDrSetup"): the Moonlight core's native code finds MoonBridge by
# name and calls its static bridge* callbacks; R8 must keep the class, its names and every member (native and callbacks alike)
-keep class com.jrees.wowcompanion.stream.MoonBridge { *; }
-keepclasseswithmembernames,includedescriptorclasses class com.jrees.wowcompanion.stream.** { native <methods>; }

# Offline voice typing (libdsfwhisper.so, whisper.cpp): the library binds WhisperNative's natives by their JNI names
# (Java_com_jrees_wowcompanion_WhisperNative_*); R8 must keep the class and every native under its own name (apk_jni_check.py checks it)
-keep class com.jrees.wowcompanion.WhisperNative { native <methods>; }
-keepclasseswithmembernames,includedescriptorclasses class com.jrees.wowcompanion.WhisperNative { native <methods>; }

# Test build 1489 (#56): libdsf-heap.so binds NativeHeap.purge by its JNI name (Java_com_jrees_wowcompanion_NativeHeap_purge); R8 must
# keep the class and its native under their own names
-keep class com.jrees.wowcompanion.NativeHeap { native <methods>; }
-keepclasseswithmembernames,includedescriptorclasses class com.jrees.wowcompanion.NativeHeap { native <methods>; }

# The character picture (libfigure.so): FigureNative's natives by their JNI names (apk_jni_check.py checks them)
-keep class com.jrees.wowcompanion.FigureNative { native <methods>; }
-keepclasseswithmembernames,includedescriptorclasses class com.jrees.wowcompanion.FigureNative { native <methods>; }

# fix/duo-city-memory: libdsf_bc_probe.so (tools/bc-probe/dsf_bc_probe.c) binds VulkanBcProbe.read by its JNI name
# (Java_app_gamenative_ui_screen_wow_VulkanBcProbe_read); R8 must keep the class and its native under their own names
-keep class app.gamenative.ui.screen.wow.VulkanBcProbe { native <methods>; }
-keepclasseswithmembernames,includedescriptorclasses class app.gamenative.ui.screen.wow.VulkanBcProbe { native <methods>; }
