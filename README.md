# Nova Space — Vertical Flight Simulator

Nova Space is an Android vertical-flight simulator written in Kotlin. The current simulator branch replaces the previous app-shortcut dashboard with a real, deterministic one-dimensional flight model and a portrait telemetry UI.

## Project structure

- `app/`: Android application, portrait dashboard, touch controls and Canvas flight scene.
- `simulation/`: standalone Kotlin/JVM physics engine and unit tests.
- `simulation/src/main/java/app/novaspace/sim/SimulationConfig.kt`: single configuration source for atmosphere, solver limits, vehicle stages and autopilot gains.
- `simulation/src/main/java/app/novaspace/sim/SimulationEngine.kt`: fixed-step flight solver and vehicle state machine.

## Implemented in this branch

- Fixed 1/120-second physics step with frame-delta accumulation and bounded catch-up.
- Altitude-dependent gravity and exponential atmospheric density.
- Signed quadratic aerodynamic drag, variable vehicle mass and propellant consumption.
- Two configurable propulsion stages, ignition, throttle, shutdown and stage separation.
- Pre-launch, ignition, ascent, coast, descent, landing, landed, crash and reset states.
- Basic altitude-target autopilot, pause and 0.25×–8× simulation time scale.
- Telemetry for altitude, vertical speed/acceleration, fuel, mass, stage, throttle, thrust, density and gravity.
- Portrait Android UI, system-bar/display-cutout insets, Choreographer-driven scene rendering and 15 Hz text refresh.
- JVM tests for 60/120 Hz frame-rate independence, thrust/fuel use, pause, staging and reset.

## Build and test

Requires JDK 17, Android SDK with platform 34 and Gradle 8.7.

From the project root:

```bash
gradle :simulation:test
gradle :app:assembleDebug
```

Debug APK output:

```
app/build/outputs/apk/debug/app-debug.apk
```

A GitHub Actions workflow at `.github/workflows/vertical-simulator-ci.yml` runs the simulation tests and assembles the debug APK on pushes to `feature/vertical-flight-simulator`.

## Device notes

The app is portrait-first and uses Android window insets for status/navigation bars and display cutouts. Rendering follows Choreographer/display vsync; therefore it follows the refresh mode selected by Android/HyperOS (60/90/120 Hz where available) rather than forcing 120 Hz continuously. Physics remains fixed-step at 120 Hz. The text telemetry is throttled to roughly 15 updates per second to reduce UI work.

## Model limitations

This is a vertical, one-dimensional educational simulator, not a certified launch-vehicle model. It does not yet model pitch/attitude, wind, orbital mechanics, multi-body collisions, thermal loads, structural failure, or detailed engine transients. The autopilot is a basic vertical target controller. Numerical and device validation must be completed before treating it as production-grade.
