# Tomato Master

A Pomodoro timer app with integrated task management and context note-taking. Built to help exercise the ability to automate software development with agentic coding tools such as Claude Code.

## Purpose

Tomato Master helps you stay focused using the [Pomodoro Technique](https://en.wikipedia.org/wiki/Pomodoro_Technique): work in focused 25-minute sessions separated by short or long breaks. Key features include:

- **Pomodoro timer** with 25-minute work sessions, 5-minute short breaks, and 15-minute long breaks
- **Task list** to track what you're working on, with the ability to mark an active task that displays during a session
- **Context notes** — after each work session, you're prompted to jot down where you left off so you can pick up quickly after your break

## Why Another Pomodoro App?

The main idea behind this repository isn't to revolutionize Pomodoro tracking apps — it's to learn how to automate software development using agentic coding tools. This project is an exercise in figuring out how to properly give a coding agent the tools and context it needs for long-horizon planning and work.

For each feature added to the app, the goal is to be as hands-off as possible outside of writing the plan. The app itself is the vehicle; the real focus is on the process of human-agent collaboration and what it takes to delegate meaningful software work end-to-end.

## Building

Install dependencies:

```bash
npm install
```

Start the Vite dev server:

```bash
npm run dev
```

Build the app for production into `dist/`:

```bash
npm run build
```

Preview the production build locally:

```bash
npm run serve
```

Then open the preview URL shown by Vite in your browser.

## Android

The native Android project is in `android/`. It is separate from the web app;
the web build and Playwright coverage remain available as described below.

### Prerequisites

- Android Studio with the Android SDK, platform-tools, and command-line tools.
- JDK 17. Android Studio's bundled JBR is suitable; for a terminal build,
  `JAVA_HOME` and `java` on `PATH` must point to JDK 17.
- Install Android SDK Platform **37.2** (API 37 extension level 2), required by
  `compileSdk`. Install the Android SDK Platform-Tools for `adb`; devices must
  run API 33 or newer to install this app. The Android Gradle Plugin is pinned
  in `android/build.gradle.kts`; use the checked-in Gradle wrapper rather than
  installing Gradle separately.

The application ID is `com.phaseshiftsoftware.tomatomaster`. Its minimum
installable Android version is API 33 (Android 13); it targets API 37.

### Build, install, and test

From the repository root, build the debug APK and run Android lint and JVM unit
tests:

```bash
cd android
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

The APK is `android/app/build/outputs/apk/debug/app-debug.apk` (relative to the
repository root). To install and launch on one explicitly selected, authorized
device, first inspect `adb devices -l`, set `ANDROID_SERIAL` to that device's
serial, then run:

```bash
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" shell am start -n com.phaseshiftsoftware.tomatomaster/com.tomatomaster.app.MainActivity
```

Compose instrumentation tests require a connected Android device or emulator;
UI Automator can be used for system UI flows where appropriate. To select
exactly one device, inspect `adb devices -l`, set `ANDROID_SERIAL` to its
serial, and run from `android/`:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.injected.device.serial="$ANDROID_SERIAL"
```

Run the complete Android release-candidate checks on a connected device from
`android/`:

```bash
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest :app:connectedDebugAndroidTest \
  -Pandroid.injected.device.serial="$ANDROID_SERIAL"
```

The JVM tests cover application logic with controllable state; instrumentation
tests exercise Compose UI and relevant Android behavior. They are not a
substitute for letting production-length timers expire on a device.

### Publish a signed APK

The [Android release workflow](.github/workflows/android-release.yml) runs on
pushes to `main` that change files under `android/`. It runs the Android JVM
tests, builds and verifies a signed release APK, and attaches
`tomato-master.apk` to the GitHub Release tagged `android-<run number>`.

For a first release, install a JDK and the GitHub CLI, authenticate with
`gh auth login` if needed, and run from the repository root:

```bash
bash scripts/setup-android-signing.sh qheaden/tomato-master
```

The script prompts for a keystore password, saves the new keystore at
`~/.local/share/tomato-master/release.p12`, and sets all four GitHub Actions
secrets. Use the destination repository's `OWNER/REPO` if publishing to a fork.
If an upload fails, rerun the script with the same password to reuse the local
keystore. Keep a secure backup of the keystore and password: Android updates
must continue to use the original signing key.

### Exact alarms and notifications

For reliable timer expiry, enable **Alarms & reminders** (exact-alarm access)
for Tomato Master in Android Settings, usually **Settings → Apps → Tomato
Master → Alarms & reminders**. The app explains this requirement if access is
missing and offers the system access screen. Android 13 and later also require
runtime notification permission: allow notifications when Tomato Master asks,
or enable them under **Settings → Apps → Tomato Master → Notifications**.
The notification channel must also remain enabled and alerting for visible
completion notifications. Denying notification permission does not disable the
timer, but Android settings and alarm-volume/Do Not Disturb policy affect how
alerts are presented.

The documented production durations are 25 minutes (Work), 5 minutes (Short
Break), and 15 minutes (Long Break). Automated tests should use their
controllable clock or test-only short durations; do not shorten production
durations to claim real-device release verification.

For physical-device timing checks:

1. Inspect `adb devices -l` and confirm the authorized API 33 Samsung
   `SM_A136U`; set `ANDROID_SERIAL` to that exact serial. Before changing
   anything, record exact-alarm access, notification permission/channel state,
   screen timeout, ringer mode and volumes, Do Not Disturb, and automatic
   date/time. Enable exact alarms and notifications for this check.
2. Start a production Short Break and record its displayed/system alarm
   deadline. Send the app to Home, turn the screen off, and observe the sound
   and notification without waking the screen. Afterward, wake the device,
   record the actual alert time, and tap the notification to check the matching
   expired session.
3. Start another production Short Break. With the screen off, force idle only
   on this selected device:

   ```bash
   adb -s "$ANDROID_SERIAL" shell dumpsys deviceidle force-idle light
   adb -s "$ANDROID_SERIAL" shell dumpsys deviceidle force-idle deep
   adb -s "$ANDROID_SERIAL" shell dumpsys deviceidle get deep # require IDLE
   adb -s "$ANDROID_SERIAL" shell am kill com.phaseshiftsoftware.tomatomaster
   ```

   Record its deadline and observe whether the single alert arrives near it
   before waking the screen. Relaunch and verify the same session's expired
   outcome. Leave forced idle with
   `adb -s "$ANDROID_SERIAL" shell dumpsys deviceidle unforce`, then repeat the
   production Short Break / force-idle / ordinary-process-kill check once more.
   Do not use Android Settings **Force stop**; it is a different condition and
   is outside the delivery guarantee.
4. Verify separately that paused and canceled sessions stay silent past their
   former deadlines. Restore forced-idle and every device setting changed for
   the checks, and record expected and actual timing plus sound/notification
   evidence. Do not use an unselected device or emulator for these checks.

## Container image

The [Container image workflow](.github/workflows/container.yml) builds the existing
`Dockerfile` on pull requests without logging in or publishing. Pushes to `main`,
version tags matching `v*`, and manual runs on `main` or those tags publish to
`ghcr.io/qheaden/tomato-master`, using the workflow's built-in `GITHUB_TOKEN`.
Manual runs on other branches only build; no registry credentials are required.

Published images have a `sha-<full-commit-sha>` tag. Builds from `main` also update
`latest`; semantic version tags such as `v1.2.3` produce `1.2.3`, `1.2`, and `1`
image tags (prereleases only produce their full version tag). Release tags do not
update `latest`.

Run a published image locally:

```bash
docker run --rm -p 8080:80 ghcr.io/qheaden/tomato-master:latest
```

Then open <http://localhost:8080>. Package visibility is managed separately in
GitHub's package settings; private images require `docker login ghcr.io` before
pulling.

## Linting

Run ESLint across application code, tests, and JavaScript/TypeScript configuration:

```bash
npm run lint
```

Use `npm run lint:fix` to automatically fix brace violations. Control statements
require braces, opening braces stay on the same line, and `else`, `catch`, and
`finally` follow the preceding closing brace on the same line (1TBS style).
Single-line blocks are not allowed. Functions must have cyclomatic complexity
of at most 5; complexity violations require manual refactoring.
A local ESLint rule requires a newline before unrelated statements after control
blocks, while allowing continuation keywords such as `else` and `catch`.

## Running Tests

Run the unit test suite once:

```bash
npm test
```

Run the browser E2E suite with Vitest Browser Mode and Playwright Chromium:

```bash
npm run test:e2e
```

This command starts `npm run dev` automatically and stops it when the E2E run finishes.

Run all tests:

```bash
npm run test:all
```

Run Vitest in watch mode for unit tests:

```bash
npm run test:watch
```

All current unit tests run in Vitest's `node` environment; no `jsdom` setup is required.

## Usage

1. **Add tasks** — type a task in the input field and press Enter or click the + button
2. **Set an active task** — click a task's name to mark it as the one you're currently working on; it will display as a banner above the timer
3. **Start a session** — click **Work** to begin a 25-minute focus session, or choose **Short Break** (5m) or **Long Break** (15m)
4. **Pause / cancel** — use the pause and stop buttons that appear once a session is running
5. **Leave a context note** — when a work session ends (or is cancelled), a prompt appears to write a quick note about where you left off; this note is shown when you return from your break
6. **Complete tasks** — check the checkbox next to a task to mark it done, or use the delete button to remove it
