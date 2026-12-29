package com.worklog.tracker.ui.dialogs

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

object ColorPickerDialog {
    private val SWATCHES = intArrayOf(
        Color.parseColor("#2DD4BF"), // Mint Teal
        Color.parseColor("#38BDF8"), // Sky Cyan
        Color.parseColor("#F59E0B"), // Warm Amber
        Color.parseColor("#A78BFA"), // Soft Violet
        Color.parseColor("#F43F5E"), // Coral Rose
        Color.parseColor("#22C55E"), // Emerald
        Color.parseColor("#60A5FA"), // Cornflower
        Color.parseColor("#FACC15"), // Gold
        Color.parseColor("#E2E8F0"), // Slate White
        Color.parseColor("#94A3B8"), // Muted Slate
        Color.parseColor("#FB7185"), // Salmon
        Color.parseColor("#14B8A6")  // Deep Teal
    )

    fun show(
        context: Context,
        title: String,
        initialColor: Int,
        onColorSelected: (Int) -> Unit
    ) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        if (hsv[2] < 0.15f) hsv[2] = 0.85f

        val dp = context.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(16), px(20), px(12))
            setBackgroundColor(Color.parseColor("#102024"))
        }

        fun makeBar(): SeekBar = SeekBar(context).apply {
            max = 1000
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                px(36)
            ).apply { topMargin = px(4); bottomMargin = px(10) }
        }

        fun makeLabel(text: String) = TextView(context).apply {
            this.text = text
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 14f
        }

        val hueLabel = makeLabel("Hue")
        val hueBar = makeBar()
        val satLabel = makeLabel("Saturation")
        val satBar = makeBar()
        val valLabel = makeLabel("Value")
        val valBar = makeBar()

        val previewRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(6), 0, px(12))
        }
        val previewLabel = TextView(context).apply {
            text = "Chosen color"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val previewBox = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(px(56), px(40))
        }
        previewRow.addView(previewLabel)
        previewRow.addView(previewBox)

        val swatchTitle = makeLabel("Presets")
        val grid = GridLayout(context).apply {
            columnCount = 6
            setPadding(0, px(6), 0, px(4))
        }

        var syncing = false
        fun refreshVisuals() {
            syncing = true
            hueBar.progress = ((hsv[0] % 360f) / 360f * 1000f).toInt().coerceIn(0, 1000)
            satBar.progress = (hsv[1] * 1000f).toInt().coerceIn(0, 1000)
            valBar.progress = (hsv[2] * 1000f).toInt().coerceIn(0, 1000)

            val hueColors = IntArray(7) { i ->
                Color.HSVToColor(floatArrayOf(i * 60f, 1f, 1f))
            }
            hueBar.progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, hueColors).apply {
                cornerRadius = px(8).toFloat()
            }

            val satColors = intArrayOf(
                Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])),
                Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2]))
            )
            satBar.progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, satColors).apply {
                cornerRadius = px(8).toFloat()
            }

            val valColors = intArrayOf(
                Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 0f)),
                Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f))
            )
            valBar.progressDrawable = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, valColors).apply {
                cornerRadius = px(8).toFloat()
            }

            val chosen = Color.HSVToColor(hsv)
            previewBox.background = GradientDrawable().apply {
                setColor(chosen)
                cornerRadius = px(8).toFloat()
                setStroke(px(2), Color.WHITE)
            }
            syncing = false
        }

        for (c in SWATCHES) {
            val dot = View(context).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = px(38)
                    height = px(38)
                    setMargins(px(4), px(4), px(4), px(4))
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    setStroke(px(1), Color.parseColor("#475569"))
                }
                setOnClickListener {
                    Color.colorToHSV(c, hsv)
                    refreshVisuals()
                }
            }
            grid.addView(dot)
        }

        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (syncing || !fromUser) return
                when (seekBar) {
                    hueBar -> hsv[0] = (progress / 1000f) * 360f
                    satBar -> hsv[1] = (progress / 1000f).coerceIn(0f, 1f)
                    valBar -> hsv[2] = (progress / 1000f).coerceIn(0f, 1f)
                }
                refreshVisuals()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
        hueBar.setOnSeekBarChangeListener(listener)
        satBar.setOnSeekBarChangeListener(listener)
        valBar.setOnSeekBarChangeListener(listener)

        refreshVisuals()

        root.addView(hueLabel); root.addView(hueBar)
        root.addView(satLabel); root.addView(satBar)
        root.addView(valLabel); root.addView(valBar)
        root.addView(previewRow)
        root.addView(swatchTitle); root.addView(grid)

        AlertDialog.Builder(context)
            .setTitle(title)
            .setView(root)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Set") { _, _ -> onColorSelected(Color.HSVToColor(hsv)) }
            .show()
    }
}
