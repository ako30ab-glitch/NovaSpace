package app.novaspace

import android.os.Bundle
import android.view.Choreographer
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.novaspace.sim.FlightState
import app.novaspace.sim.SimulationEngine
import app.novaspace.sim.Telemetry
import com.google.android.material.button.MaterialButton
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private val engine = SimulationEngine()
    private lateinit var stateView: TextView
    private lateinit var altitudeView: TextView
    private lateinit var velocityView: TextView
    private lateinit var accelerationView: TextView
    private lateinit var fuelView: TextView
    private lateinit var massView: TextView
    private lateinit var stageView: TextView
    private lateinit var thrustView: TextView
    private lateinit var atmosphereView: TextView
    private lateinit var clockView: TextView
    private lateinit var flightScene: FlightSceneView
    private lateinit var throttleBar: SeekBar
    private lateinit var pauseButton: MaterialButton
    private lateinit var speedButton: MaterialButton
    private lateinit var autopilotButton: MaterialButton

    private var frameRunning = false
    private var lastFrameNanos = 0L
    private var lastRenderNanos = 0L
    private var userPaused = false
    private val speeds = doubleArrayOf(0.5, 1.0, 2.0, 4.0, 8.0)
    private var speedIndex = 1

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!frameRunning) return
            val delta = if (lastFrameNanos == 0L) 0.0 else
                (frameTimeNanos - lastFrameNanos).coerceAtLeast(0L) / 1_000_000_000.0
            lastFrameNanos = frameTimeNanos
            val telemetry = engine.advanceFrame(delta)
            flightScene.setTelemetry(telemetry)
            // Physics is stepped at 120 Hz; UI text is refreshed at ~15 Hz to save power.
            if (frameTimeNanos - lastRenderNanos >= 66_000_000L) {
                render(telemetry)
                lastRenderNanos = frameTimeNanos
            }
            if (telemetry.paused || telemetry.state == FlightState.CRASHED || telemetry.state == FlightState.LANDED) {
                frameRunning = false
                lastFrameNanos = 0L
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(safe.left + dp(18), safe.top + dp(8), safe.right + dp(18), safe.bottom + dp(12))
            insets
        }
        ViewCompat.requestApplyInsets(root)

        stateView = findViewById(R.id.state)
        altitudeView = findViewById(R.id.altitude)
        velocityView = findViewById(R.id.velocity)
        accelerationView = findViewById(R.id.acceleration)
        fuelView = findViewById(R.id.fuel)
        massView = findViewById(R.id.mass)
        stageView = findViewById(R.id.stage)
        thrustView = findViewById(R.id.thrust)
        atmosphereView = findViewById(R.id.atmosphere)
        clockView = findViewById(R.id.clock)
        flightScene = findViewById(R.id.flightScene)
        throttleBar = findViewById(R.id.throttle)
        pauseButton = findViewById(R.id.pause)
        speedButton = findViewById(R.id.speed)
        autopilotButton = findViewById(R.id.autopilot)
        autopilotButton.text = autopilotLabel()

        throttleBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) engine.setThrottle(progress / 100.0)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        findViewById<MaterialButton>(R.id.ignite).setOnClickListener {
            if (engine.ignite() && throttleBar.progress == 0) throttleBar.progress = 100
            render(engine.telemetry())
        }
        findViewById<MaterialButton>(R.id.shutdown).setOnClickListener {
            engine.shutdown()
            throttleBar.progress = 0
            render(engine.telemetry())
        }
        findViewById<MaterialButton>(R.id.stageButton).setOnClickListener {
            engine.stage()
            render(engine.telemetry())
        }
        autopilotButton.setOnClickListener {
            val t = engine.telemetry()
            if (t.autopilotEnabled) {
                engine.disableAutopilot()
                autopilotButton.text = autopilotLabel()
            } else if (engine.enableAutopilot(engine.config.defaultAutopilotTargetAltitudeMeters)) {
                autopilotButton.text = "AUTOPILOT ON"
            }
            render(engine.telemetry())
        }
        pauseButton.setOnClickListener {
            userPaused = !userPaused
            engine.setPaused(userPaused)
            pauseButton.text = if (userPaused) "RESUME" else "PAUSE"
            if (!userPaused) startFrameLoop()
            render(engine.telemetry())
        }
        speedButton.setOnClickListener {
            speedIndex = (speedIndex + 1) % speeds.size
            engine.setTimeScale(speeds[speedIndex])
            speedButton.text = "SPEED " + speeds[speedIndex].toString().removeSuffix(".0") + "×"
        }
        findViewById<MaterialButton>(R.id.reset).setOnClickListener {
            engine.reset()
            userPaused = false
            speedIndex = 1
            engine.setTimeScale(1.0)
            throttleBar.progress = 0
            pauseButton.text = "PAUSE"
            speedButton.text = "SPEED 1×"
            autopilotButton.text = autopilotLabel()
            render(engine.telemetry())
            startFrameLoop()
        }
        render(engine.telemetry())
    }

    override fun onResume() {
        super.onResume()
        engine.setPaused(userPaused)
        startFrameLoop()
    }

    override fun onPause() {
        stopFrameLoop()
        engine.setPaused(true)
        super.onPause()
    }

    override fun onDestroy() {
        stopFrameLoop()
        super.onDestroy()
    }

    private fun startFrameLoop() {
        if (frameRunning) return
        frameRunning = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopFrameLoop() {
        frameRunning = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        lastFrameNanos = 0L
    }

    private fun render(t: Telemetry) {
        flightScene.setTelemetry(t)
        stateView.text = t.state.name.replace('_', ' ')
        altitudeView.text = if (t.altitudeMeters >= 10_000.0)
            String.format(Locale.US, "%.2f km", t.altitudeMeters / 1000.0)
        else String.format(Locale.US, "%.0f m", t.altitudeMeters)
        velocityView.text = String.format(Locale.US, "Vertical speed  %+.1f m/s", t.verticalVelocityMps)
        accelerationView.text = String.format(Locale.US, "Acceleration  %+.2f m/s²", t.verticalAccelerationMps2)
        fuelView.text = String.format(Locale.US, "Fuel  %.0f kg", t.fuelMassKg)
        massView.text = String.format(Locale.US, "Mass  %.0f kg", t.totalMassKg)
        stageView.text = "Stage  ${t.stageNumber} / ${t.stageCount}"
        thrustView.text = String.format(Locale.US, "Thrust  %.0f kN", t.thrustN / 1000.0)
        atmosphereView.text = String.format(Locale.US, "Air density  %.4f kg/m³   •   g %.3f m/s²", t.airDensityKgM3, t.gravityMps2)
        val minutes = (t.simulationTimeSeconds / 60.0).toInt()
        val seconds = t.simulationTimeSeconds - minutes * 60.0
        clockView.text = String.format(Locale.US, "T+ %02d:%04.1f", minutes, seconds)
        if (t.paused != userPaused) {
            // App backgrounding may pause the solver independently of the user's pause button.
            pauseButton.text = if (userPaused) "RESUME" else "PAUSE"
        }
        if (t.state == FlightState.CRASHED || t.state == FlightState.LANDED) {
            autopilotButton.text = if (t.state == FlightState.CRASHED) "CRASHED" else "LANDED"
        }
    }

    private fun autopilotLabel(): String = String.format(
        Locale.US,
        "AUTOPILOT %.0f KM",
        engine.config.defaultAutopilotTargetAltitudeMeters / 1000.0
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
