package com.example.greendigital

import android.graphics.Color
import android.graphics.RectF
import android.view.SurfaceHolder
import androidx.wear.watchface.ComplicationSlot
import androidx.wear.watchface.ComplicationSlotsManager
import androidx.wear.watchface.WatchFace
import androidx.wear.watchface.WatchFaceService
import androidx.wear.watchface.WatchFaceType
import androidx.wear.watchface.WatchState
import androidx.wear.watchface.complications.ComplicationSlotBounds
import androidx.wear.watchface.complications.DefaultComplicationDataSourcePolicy
import androidx.wear.watchface.complications.SystemDataSources
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.rendering.CanvasComplicationDrawable
import androidx.wear.watchface.complications.rendering.ComplicationDrawable
import androidx.wear.watchface.complications.rendering.ComplicationStyle
import androidx.wear.watchface.style.CurrentUserStyleRepository
import androidx.wear.watchface.style.UserStyleSchema
import androidx.wear.watchface.style.UserStyleSetting
import androidx.wear.watchface.style.WatchFaceLayer

const val SLOT_EVENT = 1
const val SLOT_WEATHER = 2
const val SLOT_STEPS = 3
const val SLOT_LOW = 4
const val SLOT_FEELS = 5
const val SLOT_HIGH = 6

class GreenWatchFaceService : WatchFaceService() {

    override fun createUserStyleSchema(): UserStyleSchema {
        fun opt(id: String, name: Int) = UserStyleSetting.ListUserStyleSetting.ListOption(
            UserStyleSetting.Option.Id(id), resources, name, name, null
        )
        val options = listOf(
            opt("auto", R.string.aod_auto), opt("20", R.string.aod_20),
            opt("40", R.string.aod_40), opt("60", R.string.aod_60),
            opt("80", R.string.aod_80), opt("100", R.string.aod_100),
        )
        val setting = UserStyleSetting.ListUserStyleSetting(
            UserStyleSetting.Id("aod_brightness"), resources,
            R.string.aod_title, R.string.aod_title, null, options,
            listOf(WatchFaceLayer.BASE), options.first()
        )
        return UserStyleSchema(listOf(setting))
    }

    /** textFraction = text size as a fraction of the screen size (0.07 = same as the battery text). */
    private fun styledDrawable(textFraction: Float): ComplicationDrawable {
        val green = Color.parseColor("#39FF14")
        val dm = resources.displayMetrics
        val px = (minOf(dm.widthPixels, dm.heightPixels) * textFraction).toInt()
        fun applyStyle(style: ComplicationStyle) {
            style.backgroundColor = Color.TRANSPARENT
            style.textColor = green
            style.titleColor = green
            style.iconColor = green
            style.rangedValuePrimaryColor = green
            style.rangedValueSecondaryColor = Color.DKGRAY
            style.borderStyle = ComplicationStyle.BORDER_STYLE_NONE
            style.textSize = px
            style.titleSize = px
        }
        return ComplicationDrawable(this).apply {
            applyStyle(activeStyle)
            applyStyle(ambientStyle)
        }
    }

    private fun slot(
        id: Int, nameRes: Int, types: List<ComplicationType>,
        policy: DefaultComplicationDataSourcePolicy, bounds: RectF, textFraction: Float
    ) = ComplicationSlot.createRoundRectComplicationSlotBuilder(
        id,
        { ws, invalidate -> CanvasComplicationDrawable(styledDrawable(textFraction), ws, invalidate) },
        types, policy, ComplicationSlotBounds(bounds)
    ).setNameResourceId(nameRes).build()

    override fun createComplicationSlotsManager(
        currentUserStyleRepository: CurrentUserStyleRepository
    ): ComplicationSlotsManager {
        val text = listOf(ComplicationType.SHORT_TEXT, ComplicationType.RANGED_VALUE)
        val none = DefaultComplicationDataSourcePolicy()
        val f = 0.07f   // same size as the battery text

        // Top: weather icon + current temperature
        val weather = slot(SLOT_WEATHER, R.string.slot_weather, text, none,
            RectF(0.30f, 0.035f, 0.70f, 0.185f), f)
        // Row under AM/PM + battery: low | feels like | high
        val low = slot(SLOT_LOW, R.string.slot_low, text, none,
            RectF(0.13f, 0.285f, 0.38f, 0.385f), f)
        val feels = slot(SLOT_FEELS, R.string.slot_feels, text, none,
            RectF(0.375f, 0.285f, 0.625f, 0.385f), f)
        val high = slot(SLOT_HIGH, R.string.slot_high, text, none,
            RectF(0.62f, 0.285f, 0.87f, 0.385f), f)
        // Below the date: next event, then steps at the bottom
        val event = slot(SLOT_EVENT, R.string.slot_event,
            listOf(ComplicationType.LONG_TEXT, ComplicationType.SHORT_TEXT),
            DefaultComplicationDataSourcePolicy(
                SystemDataSources.DATA_SOURCE_NEXT_EVENT, ComplicationType.LONG_TEXT
            ),
            RectF(0.21f, 0.795f, 0.8f, 0.875f), 0.058f)
        val steps = slot(SLOT_STEPS, R.string.slot_steps, text,
            DefaultComplicationDataSourcePolicy(
                SystemDataSources.DATA_SOURCE_STEP_COUNT, ComplicationType.SHORT_TEXT
            ),
            RectF(0.30f, 0.885f, 0.70f, 0.975f), f)

        return ComplicationSlotsManager(
            listOf(weather, low, feels, high, event, steps), currentUserStyleRepository
        )
    }

    override suspend fun createWatchFace(
        surfaceHolder: SurfaceHolder,
        watchState: WatchState,
        complicationSlotsManager: ComplicationSlotsManager,
        currentUserStyleRepository: CurrentUserStyleRepository
    ): WatchFace {
        val renderer = GreenRenderer(
            this, surfaceHolder, currentUserStyleRepository, watchState, complicationSlotsManager
        )
        return WatchFace(WatchFaceType.DIGITAL, renderer)
    }
}
