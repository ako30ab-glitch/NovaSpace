package app.novaspace.sim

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
    val defaultAutopilotTargetAltitudeMeters: Double = 10_000.0,
    val minimumTimeScale: Double = 0.25,
    val maximumTimeScale: Double = 8.0,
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
        require(defaultAutopilotTargetAltitudeMeters >= 0.0)
        require(autopilotKp >= 0.0 && autopilotKd >= 0.0)
        require(minimumTimeScale > 0.0 && maximumTimeScale >= minimumTimeScale)
        require(stages.isNotEmpty())
    }
}
