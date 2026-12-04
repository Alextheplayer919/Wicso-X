# TapPaint has no reflection-based entry points, so the default Android rules
# are enough. Keep the accessibility service name readable in crash reports.
-keepnames class com.tappaint.TapAccessibilityService
