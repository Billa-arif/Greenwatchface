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
import android.view.SurfaceHolder
import androidx.wear.watchface.ComplicationSlotsManager
import androidx.wear.watchface.DrawMode
import androidx.wear.watchface.Renderer
import androidx.wear.watchface.WatchState
import androidx.wear.watchface.style.CurrentUserStyleRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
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

    private val timeFmt = DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())
    private val ampmFmt = DateTimeFormatter.ofPattern("a", Locale.getDefault())
    private val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

    private val timePaint = paint(Typeface.create(Typeface.DEFAULT, Typeface.BOLD))
    private val bodyPaint = paint(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL))

    private var battery = 0
    private var batteryAt = 0L

    init {
        scope.launch {
            watchState.isVisible.collect { visible ->
                if (visible == true) register() else unregister()
            }
        }
    }

    private fun paint(tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GREEN; typeface = tf; textAlign = Paint.Align.CENTER
    }

    private fun register() {
        val s = lightSensor ?: return
        if (registered) return
        // Batch readings (up to 15 s) to save battery, also while ambient.
        registered = sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL, 15_000_000)
    }

    private fun unregister() {
        if (registered) sensorManager.unregisterListener(this)
        registered = false
    }

    override fun onSensorChanged(event: SensorEvent) { lux = event.values[0] }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** Maps ambient light (lux) to AOD alpha: dark room ~35%, bright light 100%. */
    private fun autoAlpha(): Float {
        val f = (log10(lux.coerceAtLeast(0f) + 1f) / 3f).coerceIn(0f, 1f)
        return 0.35f + 0.65f * f
    }

    private fun aodAlpha(): Float {
        val setting = styleRepo.schema.userStyleSettings.first()
        val id = styleRepo.userStyle.value[setting]?.id?.value?.decodeToString() ?: "auto"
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
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()

        if (ambient) {
            canvas.saveLayerAlpha(0f, 0f, w, h, (aodAlpha() * 255).toInt())
            // Small position shift every minute to reduce burn-in.
            val m = zonedDateTime.minute % 3 - 1
            canvas.translate(m * 3f, m * 3f)
        } else canvas.save()

        val cx = w / 2f
        timePaint.textSize = h * 0.25f
        bodyPaint.textSize = h * 0.07f

        canvas.drawText(zonedDateTime.format(dateFmt), cx, h * 0.31f, bodyPaint)
        canvas.drawText(zonedDateTime.format(timeFmt), cx, h * 0.56f, timePaint)

        val ampm = zonedDateTime.format(ampmFmt).uppercase(Locale.getDefault())
        val line = if (ambient) ampm else "%s  :%02d".format(ampm, zonedDateTime.second)
        canvas.drawText(line, cx, h * 0.67f, bodyPaint)

        canvas.drawText("${batteryPercent()}%", cx, h * 0.94f, bodyPaint)

        for (slot in slots.complicationSlots.values) {
            if (slot.enabled) slot.render(canvas, zonedDateTime, renderParameters)
        }
        canvas.restore()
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
