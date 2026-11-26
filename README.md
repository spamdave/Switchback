# Switchback

A native Android hiking app: compass, track recording, a trail network built from your own hikes,
and a route planner. Kotlin, Jetpack Compose, Room, Fused Location Provider, MapLibre Native.
Min SDK 29.

- `docs/prototype/switchback.html`: the working web prototype. Its logic and thresholds are the
  reference for the port.
- `docs/RELEASE_SETUP.md`: signing keystore, GitHub secrets, and installing releases on a phone.

## Layout

| Module    | What                                                                                   |
| --------- | -------------------------------------------------------------------------------------- |
| `engine`  | Pure Kotlin, no Android: compass math and the trail-network engine. Unit tested on the JVM. |
| `app`     | The Android app: Compose UI, sensors, location, Room database.                          |

## Database rules

- Room exports every schema version to `app/schemas`. Commit those files.
- Every version bump ships a `Migration` in `SwitchbackDatabase.MIGRATIONS`.
- Destructive migration is never allowed. `MigrationTest` and CI both fail if it appears.

## Building

```sh
./gradlew :engine:test :app:testDebugUnitTest   # all unit tests
./gradlew :app:assembleDebug                    # debug APK
```

Release builds are signed in CI only. See `docs/RELEASE_SETUP.md`.
