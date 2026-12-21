package com.spacejump.app.ui

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.spacejump.app.R
import com.spacejump.app.agent.AgentStatus
import com.spacejump.app.agent.Phase

/**
 * The floating pill at the top of the screen while a session runs. It turns into an amber
 * card with a Cancel button during the countdown before a sensitive step.
 */
class StatusOverlay(
    private val context: Context,
    private val onStop: () -> Unit,
    private val onCancel: () -> Unit,
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private lateinit var icon: ImageView
    private lateinit var label: TextView
    private lateinit var detail: TextView
    private lateinit var heard: TextView
    private lateinit var button: TextView
    private var confirming = false

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()
    private fun color(hex: String) = Color.parseColor(hex)

    private fun shape(fill: String, stroke: String?, radius: Int, oval: Boolean = false) = GradientDrawable().apply {
        shape = if (oval) GradientDrawable.OVAL else GradientDrawable.RECTANGLE
        if (!oval) cornerRadius = dp(radius).toFloat()
        setColor(color(fill))
        if (stroke != null) setStroke(dp(1), color(stroke))
    }

    fun show() {
        if (root != null) return
        icon = ImageView(context).apply {
            setImageResource(R.drawable.ic_voice)
            background = shape("#2AF82A", null, 0, oval = true)
            setPadding(dp(7), dp(7), dp(7), dp(7))
        }
        label = text(15f, "#F4F7F4", bold = true)
        detail = text(12f, "#9AA89C", bold = false)
        heard = text(12f, "#B7C4B9", bold = false)
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(detail)
            addView(heard)
        }
        button = TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnClickListener { if (confirming) onCancel() else onStop() }
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)))
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
                marginEnd = dp(10)
            })
            addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val params = WindowManager.LayoutParams(
            (context.resources.displayMetrics.widthPixels * 0.92).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(34)
        }
        wm.addView(pill, params)
        root = pill
        update(AgentStatus.listening)
        updateHeard("")
    }

    /** Keeps the pill but shows or hides it, so it appears only while something is happening. */
    fun setShown(shown: Boolean) {
        root?.visibility = if (shown) View.VISIBLE else View.GONE
    }

    fun hide() {
        root?.let { wm.removeView(it) }
        root = null
    }

    fun update(status: AgentStatus) {
        val pill = root ?: return
        confirming = status.phase == Phase.CONFIRMING
        if (confirming) {
            pill.background = shape("#F21E1A10", "#4A3D12", 22)
            icon.visibility = View.GONE
            label.text = (if (status.detail.startsWith("Send")) "Sending in " else "Going ahead in ") + "${status.countdown ?: 3}…"
            label.setTextColor(color("#FFD54F"))
            detail.setTextColor(color("#D9CFA6"))
            button.text = "Cancel"
            button.setTextColor(color("#1E1A10"))
            button.background = shape("#FFD54F", null, 18)
        } else {
            pill.background = shape("#F20B110C", "#1F3A22", 30)
            icon.visibility = View.VISIBLE
            label.text = status.label
            label.setTextColor(
                color(
                    when (status.phase) {
                        Phase.ERROR -> "#FF8A8A"
                        Phase.DONE -> "#2AF82A"
                        else -> "#F4F7F4"
                    }
                )
            )
            detail.setTextColor(color("#9AA89C"))
            button.text = "Stop"
            button.setTextColor(color("#FF8A8A"))
            button.background = shape("#2A1620", null, 18)
        }
        detail.text = status.detail
        detail.visibility = if (status.detail.isEmpty()) View.GONE else View.VISIBLE
        heard.visibility = if (confirming || heard.text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun updateHeard(text: String) {
        if (root == null) return
        heard.text = if (text.isEmpty()) "" else "\u201C$text\u201D"
        heard.visibility = if (text.isEmpty() || confirming) View.GONE else View.VISIBLE
    }

    private fun text(size: Float, hex: String, bold: Boolean) = TextView(context).apply {
        textSize = size
        setTextColor(color(hex))
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}
