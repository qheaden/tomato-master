# Native Android App for Tomato Master

## Tasks

### Task 1 - Set up the native Android project

Add an `android/` project alongside the existing web app. Use Kotlin, Jetpack Compose with Material components, and a checked-in Gradle wrapper so the app can be built from Android Studio or the command line. Set `minSdk = 33` (Android 13) and use a current stable compile and target SDK; the minimum SDK controls which devices can install the app.

The Android app runs offline and stores its own data on-device. Use the existing web implementation and tests as the reference for feature parity. Keep the web app available as-is. YouTube playlist entry, playback, and saved playlist state are outside the Android scope, as are browser data import and cross-device sync.

#### Task 1 Verification

- [x] `cd android && ./gradlew :app:assembleDebug` produces an installable APK. Inspect its manifest to confirm a minimum SDK of 33, then install and launch it on the authorized physical Android device (Samsung SM-S906U1, Android 16 / API 36).
- [x] Confirm the Android screen is rendered with native components and the app contains no WebView, embedded web build, or YouTube integration.

### Task 2 - Port the Pomodoro timer and its background scheduling

Match `src/timer.ts` and the timer controls in `src/app.ts`: 25-minute Work, 5-minute Short Break, and 15-minute Long Break, with a visible countdown, progress ring, and session label. Allow one session at a time. Pause freezes the remaining time, Resume continues from that time, and Cancel returns to the Ready state. Natural expiration and manual cancellation are separate outcomes.

Persist the session type, state, and a deadline measured with `SystemClock.elapsedRealtime()` for a running session, or the remaining duration for a paused session. Render foreground ticks from that state. Schedule one system wakeup per running session using `AlarmManager.setAlarmClock()` and an explicit, immutable `PendingIntent` to an app receiver. This alarm-clock API supports delivery in Doze without the idle-frequency throttling that can delay consecutive five-minute timers; Android may show the session in its next-alarm indicator. Convert the elapsed-time deadline to a wall-clock trigger for the system alarm and reconcile the schedule if the wall clock changes so the countdown still measures elapsed time. Cancel the pending wakeup on pause or cancel, and schedule a new one on resume. Match alarm delivery to the current schedule and persist a single completion outcome so stale alarms, repeated broadcasts, and reopening the app near expiry do not finish a session twice.

Use `SCHEDULE_EXACT_ALARM` special access. Check it when starting or resuming a timer and when returning from Settings. If access is missing, explain why it is needed, offer the system Settings link, and keep the timer ready or paused until Android can schedule it. If access is revoked mid-session, reconcile the saved state on return without posting a stale alert. Restore running and paused sessions after activity recreation or ordinary process death. Reboot and an explicit Android Settings force-stop are outside the background-delivery guarantee; handle interrupted state without resurrecting a stale alert.

#### Task 2 Verification

- [x] Kotlin unit tests with a controllable clock verify all three durations, start/pause/resume/cancel, and rejection of stale or duplicate expirations, including a pause or cancel racing with expiry.
- [x] Native UI tests verify countdown and progress updates, exclusive session controls, pause/resume, and the Ready reset. Verify a running or paused session restores the correct time after activity recreation and ordinary process death.
- [x] On the authorized physical Android device (Samsung SM-S906U1, Android 16 / API 36), verify that missing exact-alarm access prevents an unscheduled start or resume, granting access restores those controls, and revocation leaves a recoverable state. Verify that changing the wall clock during a running session does not change its elapsed duration.

### Task 3 - Deliver the existing alarm sound and an Android notification

Generate a PCM WAV once from the four-beep alarm in `src/notificationService.ts` and check it in as `android/app/src/main/res/raw/timer_alarm.wav`. Preserve its three sine tones (523.25, 783.99, and 1046.5 Hz), relative gains, and envelope, with four 300 ms beeps separated by 150 ms gaps. Use the bundled file for playback without synthesizing audio at runtime. Play it once at natural expiry for each timer type, including with the screen locked or the app in the background. Match the existing behavior on manual cancellation: no sound or notification.

Post a session-specific notification on a dedicated high-importance channel configured to use the bundled WAV as its default sound and show a heads-up alert when Android settings allow. Tapping it should open Tomato Master, show the current timer state, and present the pending context-note prompt after a work session. Request `POST_NOTIFICATIONS` in context, such as on the first timer start or when using **Test Notifications**. If permission is denied, keep timer and note behavior working and play the same WAV directly using Android alarm audio, subject to alarm volume and Do Not Disturb. Use only one playback path per alert. Respect the user's notification channel and lock-screen settings; opening the app should require the user's tap.

Keep **Test Notifications** as a way to preview the same sound and notification behavior without starting or changing a session or opening a note prompt.

#### Task 3 Verification

- [ ] Confirm the APK contains `timer_alarm.wav` and that both playback paths use it. Check the file against the web alarm for pitch, envelope, and timing; listen to all four beeps on an Android device.
- [ ] Native tests verify expiry message selection for each session type, that manual cancellation produces no alert, and that the notification test action leaves the session and note state intact.
- [ ] With notifications allowed, verify one notification and one alarm playback at expiry, a heads-up alert with the device unlocked and channel enabled, and correct navigation when the notification is tapped. With notifications denied, verify that no notification appears and the audible alarm and completion state still work under normal alarm audio settings.

### Task 4 - Port Tasks and Side Quests

Use `src/taskManager.ts`, `src/app.ts`, and `test/e2e/tasks.e2e.test.ts` as the reference for both lists. Each supports adding trimmed, nonblank items (up to 200 characters), choosing an incomplete item as active, marking items complete, deleting items, and touch reordering with a drag handle. Dropping on another item moves the dragged item above it; dropping below the list moves it to the end. Completed items remain reorderable, and items stay in their own list.

Preserve the current active-item rules: adding an item selects it if there is no active item, and deleting or completing the active item selects the first remaining incomplete item in list order. Reordering does not change the selection. Display the **Working on** and **Break plan** banners when their respective lists have an active item. Disable Side Quests interactions during a running work session and re-enable them when paused, idle, or on a break. Persist both lists independently, including order, completion, and active selection.

#### Task 4 Verification

- [ ] Kotlin unit tests verify independent list state, blank-input handling, active-item selection and fallback, completion, deletion, and stable selection after reordering.
- [ ] Native UI tests add, activate, complete, delete, and drag items in both lists. Assert the actual displayed order and banners, cover a drop at the end and a rejected cross-list drop, and confirm persisted state after relaunch.
- [ ] Verify Side Quests controls are disabled during active Work and usable during paused Work, idle, and breaks. Verify touch controls have meaningful accessibility labels.

### Task 5 - Port context notes and appearance preferences

Use `src/noteManager.ts`, `src/themePreference.ts`, and the corresponding behavior in `src/app.ts` as the reference. Prompt for a context note when Work expires or is manually canceled, with the appropriate dialog title. Breaks do not open the dialog. If Work ends while the app is backgrounded, persist the pending prompt and present it when the app next opens, including when opened from the notification. Saving accepts a trimmed note of up to 500 characters; skipping or saving blank clears the prior note, matching the web app. Show a saved note immediately and on relaunch so it is available after a break. Dismissing the banner hides it without erasing the saved note.

Provide System, Light, and Dark theme choices. System is the default and follows the Android appearance setting; Light and Dark override it. Persist the choice locally.

#### Task 5 Verification

- [ ] Kotlin unit tests cover note trimming, clearing, persistence, and theme selection with System as the default.
- [ ] Native UI tests cover an expired and a canceled work session, pending prompt recovery after reopening, saving and dismissing the banner, note restoration after relaunch, and both Skip and blank-save clearing the previous note. Verify neither break type triggers the prompt.
- [ ] Native UI tests verify forced light/dark themes, theme persistence after relaunch, and System mode following a change to the device appearance.

### Task 6 - Verify the Android release candidate

Document Android SDK and JDK prerequisites, build and install commands, test commands, and how to enable exact alarms and notifications. Use Kotlin JVM unit tests for application logic and Compose instrumentation and UI Automator where appropriate for native end-to-end and system UI coverage. Use a controllable clock or shorter test-only durations for automated flows; validate real production durations on a representative device. Keep Playwright coverage for the web app.

#### Task 6 Verification

- [ ] Run `cd android && ./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest :app:connectedDebugAndroidTest`. Pass native tests on the authorized physical Android device (Samsung SM-S906U1, Android 16 / API 36).
- [ ] On the authorized physical Android device, let a production five-minute timer expire with the screen off and the app backgrounded. Record the expected and actual expiry times, confirm the sound and notification arrive before the screen is turned back on, and verify the notification opens the app to the correct state.
- [ ] On the authorized physical Android device, verify two successive short breaks in forced Doze and ordinary process death before expiry. Each session alerts once near its deadline without waiting for an unlock; paused and canceled sessions stay silent past their former deadlines.
- [ ] From the repository root, run `npm run build`, `npm run test:unit`, and `npm run test:e2e` to confirm the existing web app still builds and passes.

## Work Notes

- Runtime verification is overridden to use only the authorized physical Samsung SM-S906U1 (Android 16 / API 36); Android 13 runtime compatibility will not be verified. The APK manifest minSdk 33 check remains required.
- Task 1 repeat build/install verification: `ANDROID_HOME=/home/quentin/Android/Sdk ANDROID_SDK_ROOT=/home/quentin/Android/Sdk ./gradlew :app:assembleDebug` succeeded. `aapt dump badging` on `android/app/build/outputs/apk/debug/app-debug.apk` reported package `com.tomatomaster.app`, `sdkVersion:'33'`, and target SDK 37. Selected only ADB endpoint `192.168.1.183:37755` (SM-S906U1, API 36): `adb install -r` succeeded and `am start -n com.tomatomaster.app/.MainActivity` started the activity.
- Task 1 native-screen verification passed on `192.168.1.183:37755`: `ANDROID_SERIAL=192.168.1.183:37755 ./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.device.serial=192.168.1.183:37755` succeeded. `LaunchScreenTest.launchShowsNativeOfflineLandingScreen` scrolled to and asserted the native card title and device-local copy on the short/landscape display.
- APK/source inspection found no embedded HTML/JS/assets, app WebView component/instantiation, YouTube integration, or playlist code. The DEX contains an AndroidX `LinkifyCompat.findAddress` framework call to `android.webkit.WebView.findAddress`, but no app WebView usage; the manifest declares only the launcher activity and no WebView.
- Task 2 unit verification passed: `ANDROID_HOME=/home/quentin/Android/Sdk ANDROID_SDK_ROOT=/home/quentin/Android/Sdk ./gradlew :app:testDebugUnitTest` succeeded. Controllable-clock repository tests cover 25/5/15-minute durations, single-session start, pause/resume/cancel, stale/duplicate expiration rejection, boundary races, ordinary restart state, exact-access reconciliation, and elapsed deadline versus wall-clock conversion.
- Task 2 native UI/process-restoration verification passed on the explicitly selected `192.168.1.183:37755`: `:app:connectedDebugAndroidTest -Pandroid.injected.device.serial=192.168.1.183:37755` passed 4/4 tests (countdown/progress, exclusive controls, pause/resume/reset, access-required UI, and paused activity recreation). For ordinary process death, a running Work timer was backgrounded with HOME, `am kill com.tomatomaster.app` removed its PID (not force-stopped), then relaunch restored Work at 24:08 with its countdown continuing.
- Task 2 physical exact-alarm/wall-clock verification passed on `192.168.1.183:37755`. With the Special app access switch off (original state), tapping Start Work showed the exact-alarm rationale and left Ready/25:00; after granting access, Start Work ran and `dumpsys alarm` showed one active `RTC_WAKEUP` AlarmClock with `exactAllowReason=permission`. Revoking access during a running Work session returned to Work paused at 18:50 with no pending app alarm; Resume showed the unscheduled-start/resume rationale. Granting access again allowed resume. The Settings UI changed wall time from 18:14:04 EST to 19:14:03 EST: the countdown moved from 22:18 (captured at 18:13:56) to 19:46 by 19:14:36, reflecting about 2m32s elapsed rather than the one-hour wall jump. The scheduled alarm trigger rebased from 18:36:13 to 19:34:20. Re-enabling Automatic date/time restored the network clock (18:16:50 EST), auto_time=1, and the timer remained running at 19:21 with its trigger back at 18:36:13. Original exact-alarm denial and automatic time/time-zone settings were restored; device orientation was not changed.
