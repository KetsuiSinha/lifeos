# LifeOS visual refresh and task/contribution fixes

- Unified the main app cards with a graphite gradient, subtle brighter borders, and the existing restrained green/blue accent palette.
- Updated the Dynamic Island and Focus overlay surfaces to use matching graphite gradients and fine borders.
- Fixed task visibility: tasks are no longer hidden just because they were completed on a previous day. They remain visible and can be checked for the current day.
- Reworked the contribution view in the app and contribution widget to show the current month's calendar plus exactly the 10 days immediately before and after it. Dates outside that range are not included; weekday alignment uses blank cells.
- Contribution activity intensity remains based on completed task/habit logs.

Build verification: source/XML/ZIP checks only. `gradle assembleDebug` was not run in this environment because Gradle is not installed and this project archive does not include a Gradle wrapper executable/JAR.

## Dynamic Island event and widget polish update
- Added an animated six-frame waveform indicator while a MediaSession reports active playback; refreshes are event-driven plus a one-second visual tick only while playback/timer is active.
- Incoming call notifications use a pulsing phone icon; message/SMS notifications use an envelope icon and retain notification-provided sender/preview text.
- Added configurable hydration reminders (15–240 minute interval) from Personal Tools. The Island remains visible until acknowledged; the next reminder is scheduled from the saved interval.
- Added a LifeOS elapsed timer in Personal Tools; while active, the Island shows elapsed mm:ss and continues updating. When other notifications are active, timer state is appended to the Island detail line.
- Battery levels at or below 20% tint the Island light red and show the percentage.
- Retained the graphite widget layouts, per-widget appearance controls and the unified app styling from the source archive.
- Runtime caveat: water reminders depend on the notification-listener service remaining enabled and not being force-stopped. Incoming call/SMS classification depends on notification metadata exposed by the sending app. The in-app elapsed timer is separate from third-party Clock timers.
