# TVSettingsPro ProGuard / R8 rules

# Keep all Activity/Service/BroadcastReceiver/ContentProvider subclasses
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# ADB protocol - byte constants are referenced by value at runtime
-keepclassmembers class com.deekshith.tvsettingspro.adb.AdbProtocol {
    public static final int CMD_*;
    public static final int AUTH_*;
    public static final int ADB_VERSION;
    public static final int MAX_DATA;
    public static *** magic(int);
    public static *** checksum(byte[]);
}

# Keep data classes used by the ADB engine (accessed reflectively via Kotlin data class copy)
-keep class com.deekshith.tvsettingspro.adb.AdbProtocol$Message { *; }
-keep class com.deekshith.tvsettingspro.adb.DeviceProfile { *; }
-keep class com.deekshith.tvsettingspro.adb.DeviceProfile$Brand { *; }
-keep class com.deekshith.tvsettingspro.adb.CapabilityRegistry$Capabilities { *; }
-keep class com.deekshith.tvsettingspro.adb.CapabilityRegistry$BloatEntry { *; }
-keep class com.deekshith.tvsettingspro.adb.CapabilityRegistry$LauncherOption { *; }

# VPN service — must survive shrinking so the system can bind it
-keep class com.deekshith.tvsettingspro.service.AdBlockVpnService { *; }
-keep class com.deekshith.tvsettingspro.service.AdBlockVpnService$* { *; }
-keep class com.deekshith.tvsettingspro.service.AdBlockVpnService$Companion { *; }

# AppScanner and MediaScanner data classes (Confidence/Severity/ScanState accessed by name in UI)
-keep class com.deekshith.tvsettingspro.util.AppScanner$* { *; }
-keep class com.deekshith.tvsettingspro.util.MediaScanner$* { *; }
-keep class com.deekshith.tvsettingspro.util.SettingsEngine$* { *; }

# FileProvider (AndroidX core)
-keep class androidx.core.content.FileProvider { *; }

# Suppress warnings for deprecated WifiConfiguration API used intentionally on API 22
-dontwarn android.net.wifi.WifiConfiguration
