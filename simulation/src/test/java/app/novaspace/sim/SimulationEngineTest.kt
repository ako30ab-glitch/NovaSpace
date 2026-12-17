package app.novaspace.sim

import org.junit.Assert.*
import org.junit.Test

class SimulationEngineTest {
    private fun smallEngine(): SimulationEngine = SimulationEngine(
        SimulationConfig(
            stages = listOf(
                StageConfig(100.0, 20.0, 3_000.0, 300.0, 0.0, 1.0),
                StageConfig(20.0, 5.0, 500.0, 320.0, 0.0, 1.0)
            )
        )
    )

    @Test fun fixedStepProducesTimeIndependentOfRenderRate() {
        val at60 = smallEngine()
        val at120 = smallEngine()
        repeat(60) { at60.advanceFrame(1.0 / 60.0) }
        repeat(120) { at120.advanceFrame(1.0 / 120.0) }
        assertEquals(at60.telemetry().simulationTimeSeconds, at120.telemetry().simulationTimeSeconds, 1e-8)
        assertEquals(at60.telemetry().altitudeMeters, at120.telemetry().altitudeMeters, 1e-6)
    }

    @Test fun idleVehicleRemainsOnLaunchPad() {
        val engine = smallEngine()
        repeat(120) { engine.advanceFrame(1.0 / 120.0) }
        val t = engine.telemetry()
        assertEquals(FlightState.PRE_LAUNCH, t.state)
        assertEquals(0.0, t.altitudeMeters, 0.0)
        assertEquals(0.0, t.verticalVelocityMps, 0.0)
    }

    @Test fun throttleConsumesFuelAndCreatesUpwardMotion() {
        val engine = smallEngine()
        engine.setThrottle(1.0)
        assertTrue(engine.ignite())
        repeat(120) { engine.advanceFrame(1.0 / 120.0) }
        val t = engine.telemetry()
        assertTrue(t.altitudeMeters > 0.0)
        assertTrue(t.fuelMassKg < 25.0)
        assertTrue(t.totalMassKg > 0.0)
    }

    @Test fun pauseFreezesSimulationClock() {
        val engine = smallEngine()
        engine.setThrottle(1.0)
        engine.ignite()
        engine.setPaused(true)
        val before = engine.telemetry().simulationTimeSeconds
        repeat(30) { engine.advanceFrame(1.0 / 60.0) }
        assertEquals(before, engine.telemetry().simulationTimeSeconds, 0.0)
    }

    @Test fun stageSeparationDropsPreviousStageMass() {
        val engine = smallEngine()
        val before = engine.telemetry().totalMassKg
        assertTrue(engine.stage())
        val after = engine.telemetry()
        assertEquals(2, after.stageNumber)
        assertTrue(after.totalMassKg < before)
        assertFalse(engine.stage())
    }

    @Test fun resetRestoresInitialVehicleState() {
        val engine = smallEngine()
        engine.setThrottle(1.0)
        engine.ignite()
        repeat(60) { engine.advanceFrame(1.0 / 60.0) }
        engine.reset()
        val t = engine.telemetry()
        assertEquals(FlightState.RESET, t.state)
        assertEquals(0.0, t.altitudeMeters, 0.0)
        assertEquals(25.0, t.fuelMassKg, 0.0)
        assertEquals(1, t.stageNumber)
    }
}
