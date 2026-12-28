# LifeOS Dynamic Island overlay

The Island is implemented as an Android `NotificationListenerService` plus a `TYPE_APPLICATION_OVERLAY` window. It can remain visible over other apps while the notification listener is enabled and the user has granted Display over other apps permission.

## Enable it
1. Install the debug APK.
2. Open LifeOS → System.
3. Grant **Allow overlay**.
4. Grant **Notification access** in Android Settings.
5. If Android does not reconnect the listener automatically after granting overlay, toggle LifeOS notification access off and on once.

## Per-app rules
In LifeOS → System → App overlay rules, tap an app to cycle:
- **FULL**: show the app's notifications in the expanded Island with Open and Dismiss actions.
- **COMPACT**: show the app's notification identity/content without the notification action row.
- **BLOCKED**: ignore the app's notifications and its media session.

Rules are stored locally in SharedPreferences. Apps default to FULL until changed. The app list is built from apps with launcher activities; Android does not expose every installed package to ordinary apps on modern versions.

## Android limitations
- Android does not let a third-party app replace the system status bar or force its UI into the system notification shade. The floating Island is a separate overlay window.
- Some OEMs restrict overlays or kill background services. Battery optimization settings may affect reliability.
- The user must grant notification access and overlay access explicitly. LifeOS does not silently enable either permission.
