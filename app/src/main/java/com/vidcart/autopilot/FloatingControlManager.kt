package com.vidcart.autopilot

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class FloatingControlManager(
    private val context: Context,
    private val onTogglePause: () -> Unit,
    private val onSkipStep: () -> Unit,
    private val onStop: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var statusText: TextView? = null
    private var pauseBtn: Button? = null

    fun show(initialStatus: String) {
        if (!Settings.canDrawOverlays(context)) return
        if (rootView != null) {
            updateStatus(initialStatus, false)
            return
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 20, 28, 20)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6181A1F"))
                cornerRadius = 32f
                setStroke(2, Color.parseColor("#EE4D2D"))
            }
        }

        val titleView = TextView(context).apply {
            text = "VidCart Autopilot"
            setTextColor(Color.parseColor("#FF6533"))
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val statusView = TextView(context).apply {
            text = initialStatus
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(0, 6, 0, 14)
        }

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val btnPause = Button(context).apply {
            text = "Pause"
            textSize = 11f
            setAllCaps(false)
            setOnClickListener { onTogglePause() }
        }

        val btnSkip = Button(context).apply {
            text = "Lewati"
            textSize = 11f
            setAllCaps(false)
            setOnClickListener { onSkipStep() }
        }

        val btnStop = Button(context).apply {
            text = "Stop"
            textSize = 11f
            setAllCaps(false)
            setTextColor(Color.parseColor("#EF4444"))
            setOnClickListener { onStop() }
        }

        btnRow.addView(btnPause)
        btnRow.addView(btnSkip)
        btnRow.addView(btnStop)

        container.addView(titleView)
        container.addView(statusView)
        container.addView(btnRow)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 110
        }

        try {
            windowManager.addView(container, params)
            rootView = container
            statusText = statusView
            pauseBtn = btnPause
        } catch (_: Exception) {
        }
    }

    fun updateStatus(message: String, isPaused: Boolean) {
        statusText?.text = message
        pauseBtn?.text = if (isPaused) "Lanjut" else "Pause"
    }

    fun hide() {
        rootView?.let { v: View ->
            try {
                windowManager.removeView(v)
            } catch (_: Exception) {
            }
        }
        rootView = null
        statusText = null
        pauseBtn = null
    }
}
