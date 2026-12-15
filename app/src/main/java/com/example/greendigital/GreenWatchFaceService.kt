package com.example.greendigital

import android.graphics.Color
import android.graphics.RectF
import android.view.SurfaceHolder
import androidx.wear.watchface.CanvasType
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
import androidx.wear.watchface.style.CurrentUserStyleRepository
import androidx.wear.watchface.style.UserStyleSchema
import androidx.wear.watchface.style.UserStyleSetting
import androidx.wear.watchface.style.WatchFaceLayer

const val SLOT_EVENT = 1
const val SLOT_WEATHER = 2
const val SLOT_STEPS = 3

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

    private fun styledDrawable(): ComplicationDrawable {
        val green = Color.parseColor("#39FF14")
        val px = 13f * resources.displayMetrics.scaledDensity
        return ComplicationDrawable(this).apply {
            setTextColorActive(green); setTextColorAmbient(green)
            setTitleColorActive(green); setTitleColorAmbient(green)
            setIconColorActive(green); setIconColorAmbient(green)
            setRangedValuePrimaryColorActive(green); setRangedValuePrimaryColorAmbient(green)
            setRangedValueSecondaryColorActive(Color.DKGRAY); setRangedValueSecondaryColorAmbient(Color.DKGRAY)
            setBackgroundColorActive(Color.TRANSPARENT); setBackgroundColorAmbient(Color.TRANSPARENT)
            setBorderStyleActive(ComplicationDrawable.BORDER_STYLE_NONE)
            setBorderStyleAmbient(ComplicationDrawable.BORDER_STYLE_NONE)
            setTextSizeActive(px.toInt()); setTextSizeAmbient(px.toInt())
            setTitleSizeActive(px.toInt()); setTitleSizeAmbient(px.toInt())
        }
    }

    private fun slot(
        id: Int, nameRes: Int, types: List<ComplicationType>,
        policy: DefaultComplicationDataSourcePolicy, bounds: RectF
    ) = ComplicationSlot.createRoundRectComplicationSlotBuilder(
        id,
        { ws, invalidate -> CanvasComplicationDrawable(styledDrawable(), ws, invalidate) },
        types, policy, ComplicationSlotBounds(bounds)
    ).setNameResourceId(nameRes).build()

    override fun createComplicationSlotsManager(
        currentUserStyleRepository: CurrentUserStyleRepository
    ): ComplicationSlotsManager {
        val text = listOf(
            ComplicationType.SHORT_TEXT, ComplicationType.RANGED_VALUE,
            ComplicationType.GOAL_PROGRESS
        )
        val event = slot(
            SLOT_EVENT, R.string.slot_event,
            listOf(ComplicationType.LONG_TEXT, ComplicationType.SHORT_TEXT),
            DefaultComplicationDataSourcePolicy(
                SystemDataSources.DATA_SOURCE_NEXT_EVENT, ComplicationType.LONG_TEXT
            ),
            RectF(0.20f, 0.07f, 0.80f, 0.21f)
        )
        val weather = slot(
            SLOT_WEATHER, R.string.slot_weather, text,
            DefaultComplicationDataSourcePolicy(),
            RectF(0.16f, 0.74f, 0.48f, 0.86f)
        )
        val steps = slot(
            SLOT_STEPS, R.string.slot_steps, text,
            DefaultComplicationDataSourcePolicy(
                SystemDataSources.DATA_SOURCE_STEP_COUNT, ComplicationType.SHORT_TEXT
            ),
            RectF(0.52f, 0.74f, 0.84f, 0.86f)
        )
        return ComplicationSlotsManager(listOf(event, weather, steps), currentUserStyleRepository)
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
