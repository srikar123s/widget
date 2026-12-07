# Proguard rules for standalone Screen Lock app
-keepattributes *Annotation*
-keep class com.srikar.screenlock.ScreenLockAccessibilityService { *; }
-keep class com.srikar.screenlock.widget.ScreenLockWidgetProvider { *; }
-keep class com.srikar.screenlock.widget.ScreenLockActionReceiver { *; }
-keep class com.srikar.screenlock.ScreenLockTileService { *; }
