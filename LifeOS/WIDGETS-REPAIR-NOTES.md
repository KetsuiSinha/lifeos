# Widget repair notes

- Corrected each widget provider's initial layout and grid sizing metadata.
- Made AppWidgetProvider receivers discoverable by Android's widget host (`exported=true`).
- Fixed RemoteViews customization so it only targets views present in the selected layout. List widgets now style their row views rather than a nonexistent footer view.
- Added guarded widget rendering with an error fallback and guaranteed `goAsync()` completion in `finally`.
- Restored the 30-minute platform refresh interval; app-side refresh broadcasts remain supported.

The source and XML were statically checked. A Gradle build was not run in this environment because Gradle and the Gradle wrapper executable/JAR are not available here.
