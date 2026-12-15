package com.example.greendigital

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.util.Log
import android.view.SurfaceHolder
import androidx.wear.watchface.CanvasType
import androidx.wear.watchface.ComplicationSlotsManager
import androidx.wear.watchface.DrawMode
import androidx.wear.watchface.Renderer
import androidx.wear.watchface.WatchState
import androidx.wear.watchface.style.CurrentUserStyleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.log10

private val GREEN = Color.parseColor("#39FF14")

class GreenRenderer(
    private val context: Context,
    surfaceHolder: SurfaceHolder,
    private val styleRepo: CurrentUserStyleRepository,
    watchState: WatchState,
    private val slots: ComplicationSlotsManager
) : Renderer.CanvasRenderer2<GreenRenderer.Assets>(
    surfaceHolder, styleRepo, watchState, CanvasType.HARDWARE, 1000L, false
), SensorEventListener {

    class Assets : Renderer.SharedAssets { override fun onDestroy() {} }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lightSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    @Volatile private var lux = 50f
    private var registered = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // "hh" = 12-hour clock with a leading zero (01:05, 12:33)
    private val timeFmt = DateTimeFormatter.ofPattern("hh:mm", Locale.getDefault())
    private val ampmFmt = DateTimeFormatter.ofPattern("a", Locale.getDefault())
    private val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

    private val timePaint = paint(Typeface.create(Typeface.DEFAULT, Typeface.BOLD))
    private val bodyPaint = paint(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL))
    private val leftPaint = paint(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL))
        .apply { textAlign = Paint.Align.LEFT }

    private var battery = 0
    private var batteryAt = 0L
    private var visible = false
    private var autoMode = true
@Volatile private var ambientNow = false
private var lastAlphaDrawn = -1f
private var lastInvalidateAt = 0L
   init {
    scope.launch {
        watchState.isVisible.collect { v ->
            visible = (v == true)
            updateSensor()
        }
    }
    scope.launch {
        watchState.isAmbient.collect { ambient ->
            if (registered) {
                sensorManager.flush(this@GreenRenderer)
            }
            invalidate()
        }
    }
    scope.launch {
        styleRepo.userStyle.collect {
            autoMode = styleId() == "auto"
            updateSensor()
            invalidate()
        }
    }
}

    /** The light sensor runs only while the face is visible AND set to Auto. */
    private fun updateSensor() {
        if (visible && autoMode) register() else unregister()
    }

    private fun styleId(): String {
        val setting = styleRepo.schema.userStyleSettings.first()
        return styleRepo.userStyle.value[setting]?.id?.value?.decodeToString() ?: "auto"
    }

    private fun paint(tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GREEN; typeface = tf; textAlign = Paint.Align.CENTER
    }

   private fun register() {
    val s = lightSensor ?: return
    if (registered) return
    registered = sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
}

    private fun unregister() {
        if (registered) sensorManager.unregisterListener(this)
        registered = false
    }

  override fun onSensorChanged(event: SensorEvent) {
    lux = event.values[0]
    Log.d("GreenFace", "sensor lux=$lux ambient=$ambientNow visible=$visible")
    if (ambientNow && autoMode) {
        val now = System.currentTimeMillis()
        if (kotlin.math.abs(autoAlpha() - lastAlphaDrawn) > 0.12f && now - lastInvalidateAt > 5_000) {
            lastInvalidateAt = now
            invalidate()
        }
    }
}
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** Maps ambient light (lux) to AOD alpha: dark room ~35%, bright light 100%. */
    private fun autoAlpha(): Float {
    val f = (log10(lux.coerceAtLeast(0f) + 1f) / 2.5f).coerceIn(0f, 1f)
    return 0.55f + 0.45f * f
}

    private fun aodAlpha(): Float {
        val id = styleId()
        return if (id == "auto") autoAlpha() else (id.toIntOrNull() ?: 60) / 100f
    }

    private fun batteryPercent(): Int {
        val now = System.currentTimeMillis()
        if (now - batteryAt > 30_000) {
            val i: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level >= 0) battery = level * 100 / scale
            batteryAt = now
        }
        return battery
    }

    override suspend fun createSharedAssets() = Assets()

    override fun render(canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, sharedAssets: Assets) {
        canvas.drawColor(Color.BLACK)
        val ambient = renderParameters.drawMode == DrawMode.AMBIENT
        ambientNow = ambient
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()

        if (ambient) {
            val a = aodAlpha()
lastAlphaDrawn = a
canvas.saveLayerAlpha(0f, 0f, w, h, (a * 255).toInt())
            // Small position shift every minute to reduce burn-in.
            val m = zonedDateTime.minute % 3 - 1
            canvas.translate(m * 3f, m * 3f)
        } else canvas.save()

        val cx = w / 2f
        val small = h * 0.07f                 // "battery font" size, reused for most text
        bodyPaint.textSize = small
        leftPaint.textSize = small

        val timeText = zonedDateTime.format(timeFmt)
        timePaint.textSize = h * 0.30f
        val tw = timePaint.measureText(timeText)
        if (tw > w * 0.70f) timePaint.textSize = timePaint.textSize * (w * 0.70f / tw)
        val timeBase = h * 0.60f

        try {
            // AM/PM and battery, centred together
            val ampm = zonedDateTime.format(ampmFmt).uppercase(Locale.getDefault())
            canvas.drawText("$ampm  ${batteryPercent()}%", cx, h * 0.255f, bodyPaint)

            // Time, with seconds to the bottom-right of the minutes (interactive only)
            canvas.drawText(timeText, cx, timeBase, timePaint)
            if (!ambient) {
                val right = cx + timePaint.measureText(timeText) / 2f
                canvas.drawText(
                    "%02d".format(zonedDateTime.second), right + w * 0.012f, timeBase, leftPaint
                )
            }

            canvas.drawText(zonedDateTime.format(dateFmt), cx, h * 0.7f, bodyPaint)

            for (slot in slots.complicationSlots.values) {
                if (slot.enabled) {
                    try {
                        slot.render(canvas, zonedDateTime, renderParameters)
                    } catch (e: Exception) {
                        Log.e("GreenFace", "slot render failed", e)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("GreenFace", "render failed", e)
        } finally {
            canvas.restore()
        }
    }

    override fun renderHighlightLayer(canvas: Canvas, bounds: Rect, zonedDateTime: ZonedDateTime, sharedAssets: Assets) {
        canvas.drawColor(renderParameters.highlightLayer!!.backgroundTint)
        for (slot in slots.complicationSlots.values) {
            if (slot.enabled) slot.renderHighlightLayer(canvas, zonedDateTime, renderParameters)
        }
    }

    override fun onDestroy() {
        unregister()
        scope.cancel()
        super.onDestroy()
    }
}
