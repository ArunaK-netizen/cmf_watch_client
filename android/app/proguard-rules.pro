# R8 rules for the CMF Watch companion release build.
#
# The app uses no reflection-based serialization (org.json is a framework class) and all
# AndroidX / ML Kit libraries ship their own consumer rules, so very little is needed here.

# BluetoothDevice.removeBond() is a hidden framework method invoked reflectively on unpair;
# it lives in the framework (not shrunk), so nothing to keep on our side.

# Keep line numbers so crash stack traces from release builds stay readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Strip verbose/debug logging from release builds (protocol traffic is logged at these levels).
-assumenosideeffects class android.util.Log {
   public static int v(...);
   public static int d(...);
}
