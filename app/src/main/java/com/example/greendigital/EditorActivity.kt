package com.example.greendigital

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.wear.watchface.editor.EditorSession
import androidx.wear.watchface.style.UserStyle
import kotlinx.coroutines.launch

/** Simple settings screen opened by the Edit button on the watch face picker. */
class EditorActivity : ComponentActivity() {
    private var session: EditorSession? = null
    private lateinit var aodButton: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }
        setContentView(ScrollView(this).apply { addView(root) })

        fun addButton(label: String, action: () -> Unit): Button {
            val b = Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            }
            root.addView(
                b,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return b
        }

        addButton("Event source") { openChooser(SLOT_EVENT) }
        addButton("Weather source") { openChooser(SLOT_WEATHER) }
        addButton("Low temp source") { openChooser(SLOT_LOW) }
        addButton("Feels-like source") { openChooser(SLOT_FEELS) }
        addButton("High temp source") { openChooser(SLOT_HIGH) }
        addButton("Steps source") { openChooser(SLOT_STEPS) }
        aodButton = addButton("AOD brightness") { nextBrightness() }
        addButton("Done") {
            session?.close()
            finish()
        }

        lifecycleScope.launch {
            session = EditorSession.createOnWatchEditorSession(this@EditorActivity)
            refreshLabel()
        }
    }

    private fun openChooser(slotId: Int) {
        lifecycleScope.launch { session?.openComplicationDataSourceChooser(slotId) }
    }

    private fun currentIdText(): String? {
        val s = session ?: return null
        val setting = s.userStyleSchema.userStyleSettings.first()
        return s.userStyle.value[setting]?.id?.value?.decodeToString()
    }

    private fun refreshLabel() {
        val id = currentIdText() ?: return
        val name = if (id == "auto") "Auto" else "$id percent"
        aodButton.text = "AOD brightness: $name"
    }

    private fun nextBrightness() {
        val s = session ?: return
        val setting = s.userStyleSchema.userStyleSettings.first()
        val current = currentIdText()
        val options = setting.options
        val i = options.indexOfFirst { it.id.value.decodeToString() == current }
        val next = options[(i + 1) % options.size]
        s.userStyle.value = UserStyle(mapOf(setting to next))
        refreshLabel()
    }
}
