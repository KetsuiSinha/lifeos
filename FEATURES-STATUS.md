# LifeOS feature additions

This update adds a Personal Tools screen and extends the notification Island.

## Included in this project update

- Quick Capture: save short notes locally in app preferences.
- Clipboard Vault: manually capture the foreground clipboard into a local, bounded history (up to 50 entries). Android intentionally limits background clipboard reads.
- Notification snooze: configurable interval; snoozes the active Island alert and brings it back inside the Island while the listener service remains alive. It does not recreate the original system notification, and the in-memory snooze is lost if Android kills the service.
- Island app rules: Full, Compact and Blocked per package, plus High / Normal / Low app priority.
- Charging status and animation: reads battery broadcasts and pulses the Island indicator while charging.
- Earbud status: detects supported connected Bluetooth audio outputs. Battery percentage is not guaranteed by Android and is not fabricated.
- Subscription tracker: local recurring-cost list.
- Habit check-ins: local daily habit records.
- Travel mode: saved manual profile toggle.
- Gaming mode: manual toggle hides the Island and pauses its update loop. Automatic game detection is not enabled.
- Focus mode: full-screen overlay with a selectable duration and manual END FOCUS control. Requires the overlay permission and the notification-listener service.
- Time Capsule: local note with a user-selected date; future entries remain hidden in the UI until their date.
- Password manager: password values are AES-GCM encrypted using an Android Keystore key; reveal prompts for device credential authentication. Entries are device-bound and cannot currently be synced or restored to another device.
- Device sync: endpoint configuration UI only. No network sync is performed in this build; an authenticated, end-to-end encrypted sync protocol/server still needs to be implemented.

## Required Android setup

1. Enable LifeOS notification access for the Island service.
2. Grant Display over other apps permission for the floating Island and Focus takeover.
3. Set a secure device screen lock before using password reveal.
4. Keep LifeOS's notification-listener service active for Island snooze and focus broadcasts.

## Important limitations

- Clipboard capture is manual and foreground-only because Android restricts background clipboard access.
- Earbud battery levels vary by headset and Android Bluetooth profile; this version reports connection status only.
- Gaming Mode is manual. Automatic game detection would require Usage Access and a user-controlled allowlist.
- Device sync is not live yet. Password vault entries are encrypted with a device-local Keystore key and are intentionally excluded from sync.
- Snooze restoration currently targets the Island, not the original notification shade entry.
- Build status: not verified in this environment. Run the included GitHub Actions APK workflow and install only after it completes successfully.

## Island visibility behavior update

- The Island is hidden by default when there is no eligible notification and no actively playing media session.
- It appears for a notification or while a media session reports `STATE_PLAYING`.
- It collapses back to its compact size and hides when the notification is removed/dismissed or playback stops/pauses.
- Charging and Bluetooth connection indicators no longer cause the Island to remain visible by themselves.
- Media session activation, playback-state and metadata callbacks refresh the Island without a permanent one-second polling loop.
- Landscape, Gaming Mode and Focus Mode continue to suppress the normal Island.

## Dynamic Island entrance animation
- When an eligible notification arrives or active media playback starts, the Island now appears as a circular chip containing the source app icon.
- The circle morphs into the compact Island pill with a short overshoot easing, while the app icon remains anchored at the leading edge.
- Media playback uses the media app icon for the compact chip; album art remains in the expanded media panel.
- The Island remains hidden when there is no eligible notification or actively playing media.


## Dynamic Island 2.0 and Finance refresh

- The Island now maintains a bounded active-notification stack (up to 12 eligible notifications), prioritises entries using the existing per-app priority rules, displays the stack count, and provides a Next control to cycle through notifications.
- The expanded Island can show active media controls alongside a notification. Media seeking is supported through the playback session when the media app exposes seek support.
- The Finance screen has been redesigned around net worth, today's spend, monthly income/expenses, net cash flow, savings rate, budget progress, category spending breakdown, quick transaction entry, account management, transfers, and searchable/filterable transaction history.
- Finance data continues to use the existing Room Account and Txn tables; no database migration or intentional data reset was introduced.
- Build status: archive integrity is checked locally; Android compilation must still be confirmed by the included GitHub Actions workflow.
