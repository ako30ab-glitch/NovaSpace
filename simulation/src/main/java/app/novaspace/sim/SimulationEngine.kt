package app.novaspace.sim

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Deterministic one-dimensional vertical-flight simulator.
 *
 * Physics uses SI units. The host UI may render at 60/90/120 Hz; simulation
 * advances only in fixed-size steps and interpolates snapshots for display.
 */
data class StageConfig(
    val dryMassKg: Double,
    val fuelMassKg: Double,
    val maxThrustN: Double,
    val specificImpulseSeconds: Double,
    val dragCoefficient: Double,
    val referenceAreaM2: Double
) {
    init {
        require(dryMassKg > 0.0 && fuelMassKg >= 0.0)
        require(maxThrustN > 0.0 && specificImpulseSeconds > 0.0)
        require(dragCoefficient >= 0.0 && referenceAreaM2 > 0.0)
    }
}

/** Single source of truth for vehicle, atmosphere, world and solver parameters. */
data class SimulationConfig(
    val fixedStepSeconds: Double = 1.0 / 120.0,
    val maxFrameDeltaSeconds: Double = 0.25,
    val maxSubStepsPerFrame: Int = 32,
    val earthRadiusMeters: Double = 6_371_000.0,
    val seaLevelGravity: Double = 9.80665,
    val seaLevelAirDensityKgM3: Double = 1.225,
    val atmosphereScaleHeightMeters: Double = 8_500.0,
    val landingDetectionAltitudeMeters: Double = 100.0,
    val safeLandingSpeedMps: Double = 3.0,
    val autopilotKp: Double = 0.08,
    val autopilotKd: Double = 0.18,
    val stages: List<StageConfig> = listOf(
        StageConfig(8_000.0, 72_000.0, 1_850_000.0, 300.0, 0.42, 10.0),
        StageConfig(2_000.0, 18_000.0, 420_000.0, 340.0, 0.38, 5.0)
    )
) {
    init {
        require(fixedStepSeconds > 0.0)
        require(maxFrameDeltaSeconds >= fixedStepSeconds)
        require(maxSubStepsPerFrame > 0)
        require(earthRadiusMeters > 0.0 && seaLevelGravity > 0.0)
        require(seaLevelAirDensityKgM3 >= 0.0 && atmosphereScaleHeightMeters > 0.0)
        require(stages.isNotEmpty())
    }
}

enum class FlightState {
    PRE_LAUNCH, IGNITION, ASCENT, COAST, DESCENT, LANDING, LANDED, CRASHED, RESET
}

data class Telemetry(
    val state: FlightState,
    val simulationTimeSeconds: Double,
    val altitudeMeters: Double,
    val verticalVelocityMps: Double,
    val verticalAccelerationMps2: Double,
    val fuelMassKg: Double,
    val totalMassKg: Double,
    val stageNumber: Int,
    val stageCount: Int,
    val throttle: Double,
    val airDensityKgM3: Double,
    val gravityMps2: Double,
    val thrustN: Double,
    val autopilotEnabled: Boolean,
    val paused: Boolean,
    val timeScale: Double
)

class SimulationEngine(val config: SimulationConfig = SimulationConfig()) {
    private val stageFuel = config.stages.map { it.fuelMassKg }.toMutableList()
    private var accumulator = 0.0
    private var simTime = 0.0
    private var altitude = 0.0
    private var velocity = 0.0
    private var acceleration = 0.0
    private var stageIndex = 0
    private var throttle = 0.0
    private var engineRunning = false
    private var autopilot = false
    private var targetAltitude = 10_000.0
    private var paused = false
    private var timeScale = 1.0
    private var state = FlightState.PRE_LAUNCH
    private var lastThrust = 0.0
    private var lastDensity = config.seaLevelAirDensityKgM3
    private var lastGravity = config.seaLevelGravity

    @Synchronized fun setThrottle(value: Double) {
        throttle = value.coerceIn(0.0, 1.0)
        if (throttle == 0.0 && !autopilot) shutdown()
    }

    @Synchronized fun ignite(): Boolean {
        if (state == FlightState.CRASHED || state == FlightState.LANDED || stageIndex >= config.stages.size) return false
        if (stageFuel[stageIndex] <= 0.0) return false
        engineRunning = true
        state = FlightState.IGNITION
        if (throttle <= 0.0) throttle = 1.0
        return true
    }

    @Synchronized fun shutdown() {
        engineRunning = false
        throttle = 0.0
        if (state == FlightState.ASCENT || state == FlightState.IGNITION) {
            state = if (velocity > 0.0) FlightState.COAST else FlightState.DESCENT
        }
    }

    /** Separates the spent/current stage and discards its dry mass. */
    @Synchronized fun stage(): Boolean {
        if (stageIndex >= config.stages.size - 1) return false
        stageIndex++
        engineRunning = false
        throttle = 0.0
        if (state != FlightState.PRE_LAUNCH) state = if (velocity >= 0.0) FlightState.COAST else FlightState.DESCENT
        return true
    }

    @Synchronized fun enableAutopilot(targetAltitudeMeters: Double): Boolean {
        if (state == FlightState.CRASHED || state == FlightState.LANDED) return false
        targetAltitude = targetAltitudeMeters.coerceAtLeast(0.0)
        autopilot = true
        if (!engineRunning && stageIndex < config.stages.size && stageFuel[stageIndex] > 0.0) ignite()
        return true
    }

    @Synchronized fun disableAutopilot() { autopilot = false }

    @Synchronized fun setPaused(value: Boolean) { paused = value }

    @Synchronized fun setTimeScale(value: Double) {
        timeScale = value.coerceIn(0.25, 8.0)
    }

    @Synchronized fun reset() {
        stageFuel.indices.forEach { stageFuel[it] = config.stages[it].fuelMassKg }
        accumulator = 0.0
        simTime = 0.0
        altitude = 0.0
        velocity = 0.0
        acceleration = 0.0
        stageIndex = 0
        throttle = 0.0
        engineRunning = false
        autopilot = false
        paused = false
        timeScale = 1.0
        state = FlightState.RESET
        lastThrust = 0.0
        lastDensity = config.seaLevelAirDensityKgM3
        lastGravity = config.seaLevelGravity
        state = FlightState.PRE_LAUNCH
    }

    /** Feed elapsed wall-clock seconds from Choreographer; safe at 60–120 Hz. */
    @Synchronized fun advanceFrame(frameDeltaSeconds: Double): Telemetry {
        if (paused || state == FlightState.CRASHED || state == FlightState.LANDED) return telemetry()
        val acceptedDelta = frameDeltaSeconds.coerceIn(0.0, config.maxFrameDeltaSeconds)
        accumulator += acceptedDelta * timeScale
        var steps = 0
        while (accumulator >= config.fixedStepSeconds && steps < config.maxSubStepsPerFrame) {
            stepPhysics(config.fixedStepSeconds)
            accumulator -= config.fixedStepSeconds
            steps++
            if (state == FlightState.CRASHED || state == FlightState.LANDED) break
        }
        // Avoid an unbounded catch-up spiral after long stalls or thermal throttling.
        if (steps == config.maxSubStepsPerFrame) accumulator = min(accumulator, config.fixedStepSeconds)
        return telemetry()
    }

    @Synchronized fun telemetry(): Telemetry {
        return Telemetry(
            state, simTime, altitude, velocity, acceleration, remainingFuel(),
            totalMass(), stageIndex + 1, config.stages.size, throttle,
            lastDensity, lastGravity, lastThrust, autopilot, paused, timeScale
        )
    }

    private fun stepPhysics(dt: Double) {
        simTime += dt
        val stageConfig = config.stages.getOrNull(stageIndex)
        val massBefore = totalMass().coerceAtLeast(1.0)
        val gravity = config.seaLevelGravity *
            (config.earthRadiusMeters / (config.earthRadiusMeters + max(0.0, altitude))).let { it * it }
        val density = config.seaLevelAirDensityKgM3 * exp(-max(0.0, altitude) / config.atmosphereScaleHeightMeters)

        if (autopilot) updateAutopilot(massBefore, gravity)

        var thrust = 0.0
        if (engineRunning && stageConfig != null && stageFuel[stageIndex] > 0.0) {
            thrust = stageConfig.maxThrustN * throttle
            val massFlowKgPerSecond = thrust / (stageConfig.specificImpulseSeconds * config.seaLevelGravity)
            val consumed = min(stageFuel[stageIndex], massFlowKgPerSecond * dt)
            stageFuel[stageIndex] -= consumed
            if (stageFuel[stageIndex] <= 1e-8) {
                stageFuel[stageIndex] = 0.0
                engineRunning = false
                throttle = 0.0
                if (stageIndex < config.stages.lastIndex) stage()
            }
        }

        val activeConfig = config.stages.getOrNull(stageIndex) ?: stageConfig
        val cd = activeConfig?.dragCoefficient ?: 0.0
        val area = activeConfig?.referenceAreaM2 ?: 0.0
        val dragMagnitude = 0.5 * density * cd * area * velocity * abs(velocity)
        val netAcceleration = (thrust - dragMagnitude) / massBefore - gravity

        acceleration = netAcceleration
        velocity += acceleration * dt
        altitude += velocity * dt
        if (altitude < 0.0) {
            altitude = 0.0
            if (abs(velocity) <= config.safeLandingSpeedMps) {
                velocity = 0.0
                acceleration = 0.0
                state = FlightState.LANDED
            } else {
                state = FlightState.CRASHED
            }
            engineRunning = false
            throttle = 0.0
            autopilot = false
        } else {
            state = when {
                altitude <= config.landingDetectionAltitudeMeters && velocity < 0.0 -> FlightState.LANDING
                velocity < 0.0 -> FlightState.DESCENT
                engineRunning && thrust > 0.0 -> if (state == FlightState.IGNITION) FlightState.ASCENT else FlightState.ASCENT
                velocity > 0.0 -> FlightState.COAST
                else -> state
            }
        }
        lastThrust = thrust
        lastDensity = density
        lastGravity = gravity
    }

    private fun updateAutopilot(mass: Double, gravity: Double) {
        if (altitude >= targetAltitude && velocity <= 0.0) {
            shutdown()
            autopilot = false
            return
        }
        val altitudeError = (targetAltitude - altitude).coerceAtLeast(0.0)
        val desiredVelocity = min(120.0, sqrt(2.0 * gravity * altitudeError))
        val velocityError = desiredVelocity - velocity
        val overspeedDamping = if (velocityError < 0.0) config.autopilotKd * velocityError else 0.0
        val desiredAcceleration = config.autopilotKp * velocityError + overspeedDamping
        val requiredThrust = mass * (gravity + desiredAcceleration)
        val active = config.stages.getOrNull(stageIndex) ?: return
        throttle = (requiredThrust / active.maxThrustN).coerceIn(0.0, 1.0)
        if (stageFuel[stageIndex] > 0.0) engineRunning = true
    }

    private fun remainingFuel(): Double = stageFuel.drop(stageIndex).sum()

    /** Current and future stages only; already separated stages are discarded. */
    private fun totalMass(): Double {
        var mass = 0.0
        for (i in stageIndex until config.stages.size) {
            mass += config.stages[i].dryMassKg + stageFuel[i]
        }
        return mass
    }
}
