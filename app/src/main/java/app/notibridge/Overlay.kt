package app.notibridge

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Pop-up cards drawn over other apps, for devices (many TVs) that cannot show notifications. */
object Overlay {
    private val main = Handler(Looper.getMainLooper())
    private var container: LinearLayout? = null
    private var shownPos = -1

    fun canDraw(c: Context): Boolean = Settings.canDrawOverlays(c)

    /** @return false if the "display over other apps" permission is missing. */
    fun show(ctx: Context, p: Prefs, appName: String, head: String, body: String): Boolean {
        val c = ctx.applicationContext
        if (!canDraw(c)) return false
        val pos = p.popupPos
        val secs = p.popupSeconds
        main.post {
            try { showOnMain(c, pos, secs, appName, head, body) } catch (_: Exception) {}
        }
        return true
    }

    private fun showOnMain(c: Context, pos: Int, secs: Int, appName: String, head: String, body: String) {
        val wm = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = c.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()

        var box = container
        if (box == null || shownPos != pos) {
            box?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
            val width = minOf(dm.widthPixels - dp(48), dp(380))
            val lp = WindowManager.LayoutParams(
                width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            )
            val v = when (pos / 3) { 0 -> Gravity.TOP; 1 -> Gravity.CENTER_VERTICAL; else -> Gravity.BOTTOM }
            val h = when (pos % 3) { 0 -> Gravity.START; 1 -> Gravity.CENTER_HORIZONTAL; else -> Gravity.END }
            lp.gravity = v or h
            lp.x = dp(24)
            lp.y = dp(24)
            wm.addView(box, lp)
            container = box
            shownPos = pos
        }
        val b: LinearLayout = box!!

        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(0xEE1E2A2A.toInt())
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
            alpha = 0f
        }
        card.addView(TextView(c).apply {
            setText(appName); setTextColor(0xFF7FD6C2.toInt()); textSize = 12f
        })
        card.addView(TextView(c).apply {
            setText(head); setTextColor(Color.WHITE); textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        })
        if (body.isNotBlank()) {
            card.addView(TextView(c).apply {
                setText(body); setTextColor(0xFFDDDDDD.toInt()); textSize = 14f
                maxLines = 4; ellipsize = TextUtils.TruncateAt.END
            })
        }
        // Newest card nearest the screen edge's open side.
        if (pos / 3 == 2) b.addView(card) else b.addView(card, 0)
        card.animate().alpha(1f).setDuration(200).start()

        main.postDelayed({
            card.animate().alpha(0f).setDuration(300).withEndAction {
                b.removeView(card)
                if (b.childCount == 0) {
                    try { wm.removeView(b) } catch (_: Exception) {}
                    if (container === b) container = null
                }
            }.start()
        }, secs * 1000L)
    }
}
