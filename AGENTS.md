# Fly Buddy - Agent Instructions

Fly Buddy is the Android companion for the fly-buddy web app at `Web/fly-buddy`.

This folder is the app, not the Android template skeleton. It was copied from `Android/_template` and renamed. Do not treat it as the template, and do not edit `_template` from here.

## Project

- Pure Android. Kotlin, Jetpack Compose, Material 3.
- Package and applicationId: `com.brian.flybuddy`
- `rootProject.name`: `fly-buddy`
- Display name: Fly Buddy
- Architecture: single module, ViewModel + StateFlow, Navigation Compose
- Persistence: DataStore Preferences through `AppStorage`. No Room until it is actually needed.
- Theme: dark only. `FlyBuddyTheme` ignores system light/dark. Do not invent a new palette unless a task asks for one.
- Role: the website is where the user tracks a flight. This app keeps a home-screen widget and raises reminders for the trip the website publishes. The trip screen can still look up a flight by hand.
- The phone pairs once. The pairing URL is `https://fly.brianandkathi.com/pair?token=TOKEN` (32 random bytes, base64url, no padding, stored forever in `AppStorage`). `GET /api/watch` uses `Authorization: Bearer TOKEN`. A 401, 404, 503, or network error keeps the current trip and widget.
- WorkManager polls that watch about every 15 minutes while the device has a network, and again when the app opens. A newer `updatedAt` saves the trip (both buffers), fetches the flight without `fresh=1`, fetches the drive when it can, updates the widget, and schedules reminders. `watch: null` does not clear a trip. `cleared: true` clears the local trip, the widget snapshot, and the pending reminder.
- Notifications: channel `Flight`. "It's time to leave for the airport" uses the existing leave plan and an exact alarm when the system allows it, rescheduled after reboot. "The flight schedule has changed" compares a later fetch of the same trip with the baseline in `domain/ScheduleChange.kt`. Do not add a push service. The widget itself does not poll.
- API base URL: `https://fly.brianandkathi.com`, the `FLY_BUDDY_API_BASE_URL` constant. Leave math lives in `domain/Leave.kt` and matches `Web/fly-buddy/src/lib/leave.ts`.
- The Android source repo is `https://github.com/bhwithun/fly-buddy-android`. On startup the app checks `https://api.github.com/repos/bhwithun/fly-buddy-android/releases/latest` at most once every 6 hours. A release tag is `vX.Y.Z` (optional v or V, three numeric parts) with one https `.apk` asset. Drafts, prereleases, and a failed check stay quiet and do not clear a stored newer offer. The trip screen shows a quiet update card when a newer release is stored.

## Trip screen

- One route, `trip`. No detail route and no deep links.
- The user enters a flight number (cleaned like web `cleanIdent`), pickup or dropoff, a starting address, and a buffer chip.
- Pickup buffers are 10, 20, 30, and 45 minutes at the curb. Default 20. Dropoff buffers are 60, 90, 120, and 180 minutes before departure. Default 120.
- `AppStorage` saves ident, leg id, mode, address, and both the pickup and dropoff buffers. Launch restores that trip and looks the flight up again without `fresh=1`. A published watch writes both buffers.
- An explicit search sends `fresh=1` and does not send a leg. A saved leg is sent only when one is stored. If the API returns `{ ident, choices }`, show the choices and wait for a tap. Do not guess a leg.
- Pickup drives to the destination. Dropoff drives to the origin. The drive request runs when the airport has coordinates and the address is at least 3 characters.
- Do not invent a leave time without a drive, or when the arrival or departure instant the plan needs is missing. Cancelled pickup has no pickup time. Dropoff has no plan after departure, cancellation, or diversion.
- `FlightWidget` is a bitmap card in the website palette (ink, cream, amber), not the Material gray theme. It shows the ident, origin and destination codes when saved, DEP and ARR expected clocks with the actual underneath, and the arrival terminal and gate. Expected is estimated, else scheduled. A missing actual is an em dash. An actual that is 5 minutes or more off the expected instant is late or early. The snapshot updates after a successful lookup and after a newer watch applies a flight. It clears when the user clears the trip or the published watch is cleared. A failed lookup or a failed watch request keeps the previous snapshot. Empty copy is that no flight is watched yet. A paired phone (a saved applied watch time) opens the website in the browser: the site root when the trip has no ident, otherwise `/?flight=&mode=` and `&leg=` when a leg is stored. An unpaired tap still opens `MainActivity`. Notification taps still open `MainActivity`.

## Package Structure

```
com.brian.flybuddy/
├── MainActivity.kt
├── data/
│   ├── AppStorage.kt                 # Trip preferences
│   ├── FlyBuddyApi.kt                # HttpURLConnection client and JSON parse
│   └── TripModels.kt
├── domain/
│   ├── Leave.kt                      # Leave math, no Android imports
│   ├── Format.kt
│   ├── Ident.kt
│   ├── WidgetLines.kt                # Expected, actual, and gate line
│   ├── ScheduleChange.kt             # Snapshot diff and leave window, no Android imports
│   ├── WebsiteLink.kt                # Paired widget URL, no Android imports
│   └── ReleaseVersion.kt             # GitHub release parse and compare, no Android imports
├── update/
│   └── AppUpdate.kt                  # Release check, apk download, installer
├── work/
│   ├── WatchSync.kt                  # GET /api/watch and apply rules
│   ├── WatchWorker.kt                # Periodic poll
│   ├── WatchScheduler.kt
│   ├── ReminderScheduler.kt          # Exact leave alarm
│   ├── FlightNotifier.kt             # Flight channel
│   ├── LeaveAlarmReceiver.kt
│   └── BootReceiver.kt
├── widget/
│   ├── FlightWidget.kt               # Glance home widget
│   └── WidgetUpdater.kt
├── navigation/
│   ├── NavRoutes.kt
│   └── AppNavHost.kt
├── ui/
│   ├── theme/
│   │   └── Theme.kt                  # Dark-only FlyBuddyTheme
│   └── screens/
│       └── TripScreen.kt
├── viewmodel/
│   └── TripViewModel.kt
└── util/
    ├── IntentUtils.kt
    └── DeepLinkUtils.kt              # No product deep links
```

## Coding Standards

- **Compose**
  - Prefer small, focused composables.
  - Hoist state to the caller or ViewModel.
  - Use `remember`, `derivedStateOf`, and `LaunchedEffect` appropriately.
  - Never put long-running work or heavy logic directly in composables.

- **ViewModel + State**
  - Use `ViewModel` (or `AndroidViewModel` only when `Application` context is truly needed).
  - Expose `StateFlow` (or `SharedFlow` for events). Avoid holding mutable state in the UI.
  - Keep `UiState` data classes small and explicit.

- **Navigation**
  - Define all routes in `NavRoutes.kt`.
  - Pass only primitives or small parcelables as arguments.
  - There is no product deep link. Do not put the old template hosts back.

- **Data & Storage**
  - Start with `AppStorage` (DataStore). Promote to a Repository only when you have multiple sources or complex logic.
  - Never hardcode keys as raw strings in multiple places — use the `Keys` object inside `AppStorage`.

- **Utilities**
  - Put shared intent and link helpers in `util/`:
    - `IntentUtils` (share, SMS, dial, email, openUrl, copyText)
    - `DeepLinkUtils`
  - Extend these files rather than duplicating the helpers.

- **Dependencies**
  - Always use the version catalog (`gradle/libs.versions.toml`).
  - Do not add ad-hoc `implementation("group:artifact:1.2.3")` lines with raw versions.
  - Justify any new dependency in the commit or PR description.
  - Do not add Retrofit, OkHttp, Hilt, Room, Firebase, or kotlinx.serialization for this client. JSON is `org.json`. HTTP is `HttpURLConnection` on `Dispatchers.IO`.

- **Theme**
  - Dark is the default. `FlyBuddyTheme` ignores system light/dark.
  - Only introduce light mode when this app has a clear requirement.
  - Keep color tokens in `Theme.kt` (or a small `Color.kt` if it grows).

## Do's

- Write clear, self-documenting code with good names.
- Add comments for non-obvious decisions (especially around deep links, storage keys, or navigation).
- Handle loading, error, and empty states in screens.
- Use `rememberCoroutineScope` + `LaunchedEffect` for one-off side effects in Composables.
- Keep pull requests focused.
- Port leave behavior from the web app. Do not invent a different formula.

## Don'ts

- Do not add Hilt, Room, Retrofit, Firebase, or other heavy frameworks "just in case".
- Do not add a push service. WorkManager and the Flight notifications are only for this published watch. Do not poll the widget on its own.
- Do not duplicate the utilities already provided in `util/` and `data/AppStorage.kt`.
- Do not ignore the version catalog.
- Do not commit `local.properties`, build outputs, or IDE files.
- Avoid magic strings for routes, preference keys, or intent actions.
- Do not edit `Android/_template` while working in this app.

## Common Commands (PowerShell on Windows)

```powershell
./gradlew test
./gradlew assembleDebug
```

## Philosophy

The website is the product surface. This app follows one published trip, keeps the widget, and raises the leave and schedule reminders. Keep leave math in `domain/Leave.kt` and the schedule diff in `domain/ScheduleChange.kt`, free of Android imports.

When in doubt, keep it simple, explicit, and dark.
