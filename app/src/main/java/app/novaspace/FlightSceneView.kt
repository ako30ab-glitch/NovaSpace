package app.novaspace

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import app.novaspace.sim.FlightState
import app.novaspace.sim.Telemetry
import kotlin.math.max
import kotlin.math.min

/** Lightweight Canvas flight scene; no bitmap assets or per-frame allocations. */
class FlightSceneView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(7, 13, 27) }
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(35, 54, 72) }
    private val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 150, 170, 190); strokeWidth = dp(1f); textSize = dp(9f)
    }
    private val rocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(238, 241, 247) }
    private val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(200, 30, 69) }
    private val windowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(58, 174, 220) }
    private val flamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 142, 50) }
    private val innerFlamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 220, 110) }
    private val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = dp(11f); typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
    }
    private val body = RectF()
    private val nose = Path()
    private val flame = Path()
    private var altitudeMeters = 0.0
    private var velocityMps = 0.0
    private var thrustN = 0.0
    private var flightState = FlightState.PRE_LAUNCH
    private var maxDisplayAltitude = 20_000.0

    init { contentDescription = "Live vertical flight visualization" }

    fun setTelemetry(t: Telemetry) {
        altitudeMeters = t.altitudeMeters
        velocityMps = t.verticalVelocityMps
        thrustN = t.thrustN
        flightState = t.state
        maxDisplayAltitude = max(20_000.0, altitudeMeters * 1.25)
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawRect(0f, 0f, w, h, backgroundPaint)

        // Fixed star field: deterministic positions, no random work during frames.
        for (i in 0 until 22) {
            val x = ((i * 73 + 19) % 997) / 997f * w
            val y = ((i * 137 + 41) % 613) / 613f * h * 0.72f
            canvas.drawCircle(x, y, if (i % 5 == 0) dp(1.5f) else dp(0.8f), scalePaint)
        }

        val groundY = h - dp(22f)
        canvas.drawRect(0f, groundY, w, h, horizonPaint)
        canvas.drawLine(0f, groundY, w, groundY, scalePaint)

        // Ruler marks are relative to the visible altitude range.
        for (i in 0..4) {
            val y = groundY - i * (groundY - dp(18f)) / 4f
            canvas.drawLine(dp(12f), y, dp(22f), y, scalePaint)
            val label = String.format(java.util.Locale.US, "%.0f km", maxDisplayAltitude * i / 4_000.0)
            canvas.drawText(label, dp(27f), y + dp(3f), scalePaint)
        }

        val normalized = (altitudeMeters / maxDisplayAltitude).toFloat().coerceIn(0f, 1f)
        val rocketY = groundY - normalized * (groundY - dp(34f))
        val cx = w * 0.68f
        val bodyWidth = dp(17f)
        val bodyHeight = dp(48f)

        if (thrustN > 0.0) {
            flame.reset()
            flame.moveTo(cx - bodyWidth * 0.28f, rocketY + bodyHeight * 0.35f)
            flame.lineTo(cx, rocketY + bodyHeight + dp(20f + min(18.0, thrustN / 120_000.0).toFloat()))
            flame.lineTo(cx + bodyWidth * 0.28f, rocketY + bodyHeight * 0.35f)
            flame.close()
            canvas.drawPath(flame, flamePaint)
            canvas.drawCircle(cx, rocketY + bodyHeight, dp(4f), innerFlamePaint)
        }

        body.set(cx - bodyWidth / 2f, rocketY, cx + bodyWidth / 2f, rocketY + bodyHeight)
        canvas.drawRoundRect(body, dp(5f), dp(5f), rocketPaint)
        nose.reset()
        nose.moveTo(cx - bodyWidth / 2f, rocketY + dp(3f))
        nose.lineTo(cx, rocketY - dp(17f))
        nose.lineTo(cx + bodyWidth / 2f, rocketY + dp(3f))
        nose.close()
        canvas.drawPath(nose, nosePaint)
        canvas.drawCircle(cx, rocketY + dp(19f), dp(3.2f), windowPaint)

        val stateText = flightState.name.replace('_', ' ')
        canvas.drawText(stateText, dp(14f), dp(20f), statusPaint)
        val altitudeText = String.format(java.util.Locale.US, "ALT %.2f km", altitudeMeters / 1000.0)
        canvas.drawText(altitudeText, dp(14f), dp(38f), scalePaint)
        val speedText = String.format(java.util.Locale.US, "V %+.1f m/s", velocityMps)
        canvas.drawText(speedText, dp(14f), dp(54f), scalePaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
