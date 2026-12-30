# Add project specific ProGuard / R8 rules here.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# GeckoView & Gecko JNI bridge safety (supplementing AAR consumer proguard.txt)
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }
-dontwarn org.mozilla.geckoview.**
-dontwarn org.mozilla.gecko.**

# Preserve Android Keystore & JSON model enums used by AgentKeyVault / BrowserStore / McpBridge
-keepclassmembers enum com.example.agent.** { *; }
-keepclassmembers enum com.example.data.** { *; }
-keepclassmembers enum com.example.mcp.** { *; }
-keep class com.example.agent.AgentKeySnapshot { *; }

# Keep AndroidX / Compose ViewModel constructors
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>(...);
}
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# Ignore benign optional references from transitive libraries
-dontwarn org.jetbrains.annotations.**
-dontwarn com.google.errorprone.annotations.**
