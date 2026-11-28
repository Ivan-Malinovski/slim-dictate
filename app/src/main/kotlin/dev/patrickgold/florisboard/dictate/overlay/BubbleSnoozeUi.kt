/*
 * Local addition: "hide the pill for a while". Dragging the pill into the bottom zone shows a target while the
 * finger is down, and dropping it there asks for how long. Plain views, no resources: it is two small windows.
 */

package dev.patrickgold.florisboard.dictate.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

internal class BubbleSnoozeUi(
    private val context: Context,
    private val windowManager: WindowManager,
    private val noteOwnWindowChange: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density

    private var zone: TextView? = null
    private var menu: View? = null
    private val autoDismiss = Runnable { hideMenu() }

    private fun dp(v: Int) = (v * density).toInt()

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp * density
    }

    private fun overlayParams(flags: Int, width: Int, height: Int) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    )

    /** The target shown while the pill is being dragged. Never touchable, so it cannot take the drag. */
    fun showZone() {
        if (zone != null) return
        val v = TextView(context).apply {
            text = "Hide the pill for a while"
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(14), dp(22), dp(14))
            background = rounded(0xAA000000.toInt(), 28)
            alpha = 0f
        }
        val lp = overlayParams(
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }
        runCatching {
            noteOwnWindowChange()
            windowManager.addView(v, lp)
            zone = v
            v.animate().alpha(1f).setDuration(150).start()
        }
    }

    /** Lit while the pill is over the target. */
    fun setZoneActive(active: Boolean) {
        val v = zone ?: return
        v.background = rounded(if (active) 0xEE1E88E5.toInt() else 0xAA000000.toInt(), 28)
        v.animate().scaleX(if (active) 1.12f else 1f).scaleY(if (active) 1.12f else 1f).setDuration(120).start()
    }

    fun hideZone() {
        val v = zone ?: return
        zone = null
        runCatching {
            noteOwnWindowChange()
            windowManager.removeView(v)
        }
    }

    /** The choice, over a dimmed screen: a tap outside it (or eight seconds) cancels. */
    fun showMenu(onPick: (minutes: Int) -> Unit) {
        if (menu != null) return
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 24)
            elevation = dp(8).toFloat()
            setPadding(dp(8), dp(12), dp(8), dp(8))
        }
        card.addView(TextView(context).apply {
            text = "Hide the pill for"
            setTextColor(0xFF555555.toInt())
            textSize = 13f
            setPadding(dp(16), dp(4), dp(16), dp(8))
        })
        fun row(label: String, bold: Boolean = false, action: () -> Unit) = TextView(context).apply {
            text = label
            setTextColor(if (bold) 0xFF777777.toInt() else Color.BLACK)
            textSize = 17f
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            minimumWidth = dp(220)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { action() }
        }
        card.addView(row("10 minutes") { pick(10, onPick) })
        card.addView(row("1 hour") { pick(60, onPick) })
        card.addView(row("6 hours") { pick(360, onPick) })
        card.addView(row("Cancel", bold = true) { hideMenu() })
        val scrim = FrameLayout(context).apply {
            setBackgroundColor(0x66000000)
            setOnClickListener { hideMenu() }
            addView(
                card,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(140)
                },
            )
        }
        runCatching {
            noteOwnWindowChange()
            windowManager.addView(
                scrim,
                overlayParams(0, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT),
            )
            menu = scrim
            handler.postDelayed(autoDismiss, 8_000L)
        }
    }

    private fun pick(minutes: Int, onPick: (Int) -> Unit) {
        hideMenu()
        onPick(minutes)
    }

    fun hideMenu() {
        handler.removeCallbacks(autoDismiss)
        val v = menu ?: return
        menu = null
        runCatching {
            noteOwnWindowChange()
            windowManager.removeView(v)
        }
    }

    fun hideAll() {
        hideZone()
        hideMenu()
    }
}
