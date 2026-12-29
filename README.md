# iOS Select All

Double-tap any text on screen to select all of it — the iOS gesture, on Android.

Android has no equivalent: a double-tap selects a word, and selecting a whole
field takes a long-press and a fumble with the handles. This app adds the
iOS behaviour through an accessibility service. Single taps, buttons, scrolls,
and long-presses are untouched — the service never holds a press.

## Install

```sh
just build
just run
```
You'll need [Just](https://github.com/casey/just) installed or open the justfile
and use the commands manually.

Then open the app and turn the service on from **Open accessibility settings**
(Settings → Accessibility → *iOS Select All*). The app shows whether the
service is currently enabled.

## How it works

`SelectAllAccessibilityService` requests touch-exploration mode so the
framework delivers the raw touch stream to a `TouchInteractionController`.
On every `ACTION_DOWN` it delegates the press straight back to the app — so
the app sees every press exactly as before — and only judges the tap from
the `DOWN` position. A second `DOWN` within the system double-tap timeout
(+100 ms) and within twice the touch slop is a double-tap: the service
resolves the deepest selectable text node under the finger, then applies
`ACTION_SET_SELECTION` from 0 to the text length 150 ms later — after
the app's own double-tap word-selection has run on `UP`, so it is not
overwritten (applying on `DOWN` used to flicker: select-all, word
selection, then select-all again). The framework's `GESTURE_DOUBLE_TAP`
is handled as a fallback, in
case the gesture is consumed first.

Detection itself lives in `DoubleTapDetector`, a pure, Android-free class
that only sees `ACTION_DOWN` timestamps and positions. It is covered by unit
tests in `DoubleTapDetectorTest`.

## Hiding the launcher icon

The app has a **Hide launcher icon** toggle. It disables only the
`MainActivityLauncher` alias, never the activity itself, so the app stays
reachable via Settings → Apps → *iOS Select All* → Open, and via the
always-enabled `MainActivityInfo` (`CATEGORY_INFO`) alias. Hiding may not
take effect in the launcher until it restarts.

## Development

Gradle 9.8.2, AGP 9.4.1, Kotlin, Java 17, `minSdk` 33 (Android 13 — the
first release with the touch-interaction API the service uses),
`compileSdk` / `targetSdk` 36. No third-party runtime dependencies — plain
Android framework plus the Kotlin standard library.

```sh
just --list      # available recipes
just setup       # verify the Gradle setup (gradle help)
just build       # debug APK
just build-release
just test        # unit tests
just lint
just check       # test + lint
just ci          # check + release build
just clean
```

Recipes use `distill gradle` when `distill` is on `PATH`, otherwise
`./gradlew`. See <https://github.com/lycaennaa/distill>.

### Signing

Release signing follows the pattern in `app/build.gradle.kts`: credentials
live in `signing.properties` (mode 600, git-ignored), with an optional
`signing.local.properties` that may override only `storeFile`. Never commit
either file or the keystore. Without `signing.properties`, release builds
stay unsigned; with it, both debug and release builds are signed with the
same release key.
