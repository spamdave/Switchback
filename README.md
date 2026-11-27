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
| `engine`  | Pure Kotlin, no Android: compass math, hike stats, and the trail-network engine. Unit tested on the JVM. |
| `app`     | The Android app: Compose UI, sensors, location, recording service, Room database.       |

## Trail-network parity

`engine/src/test/resources/parity` holds hike scenarios and the networks the web prototype builds from
them. `PrototypeParityTest` checks that the Kotlin engine builds the same networks. To regenerate after
changing scenarios:

```sh
python3 tools/gen_parity_scenarios.py > engine/src/test/resources/parity/scenarios.json
node tools/proto_net.js "$PWD/docs/prototype/switchback.html" engine/src/test/resources/parity/scenarios.json \
  > engine/src/test/resources/parity/expected.json   # needs Playwright
```

One deliberate difference: the prototype dropped a loop walked where nothing was mapped yet; the port keeps it.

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
