# Fly Buddy

Fly Buddy is the Android companion for the fly-buddy web app at `Web/fly-buddy`. Package `com.brian.flybuddy`.

The app is one trip screen. Enter a flight number, choose pickup or dropoff, enter a starting address, and pick a buffer. The screen calls `https://fly.brianandkathi.com` for the flight and the drive, then shows when to leave. The leave math matches the web app.

If a flight number matches more than one departure, the screen lists those choices and waits for a tap. It does not guess a leg. The saved trip (flight, leg, mode, address, and the active buffer) is restored on the next launch.

The home-screen widget shows the last successful lookup: flight ident, origin and destination when saved, departure and arrival clocks (expected, then actual), and the arrival terminal and gate. A failed refresh keeps that snapshot. Clear trip removes it. The widget does not poll on its own.

The website remains the place to track a flight. The trip screen shows a pairing link. After that link is opened once, the phone follows the published trip with WorkManager and can notify when it is time to leave or the flight schedule changes.

The Android repo is `https://github.com/bhwithun/fly-buddy-android`. A release tag is `vX.Y.Z` with one https `.apk` asset. The app checks that latest release at most every 6 hours and offers an install when the tag is newer than the installed version.

## Build

From this folder:

```powershell
./gradlew test
./gradlew assembleDebug
```
