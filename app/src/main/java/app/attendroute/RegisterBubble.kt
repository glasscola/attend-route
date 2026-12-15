package app.attendroute

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * '앱 고르기'로 다른 앱을 열었을 때 화면 아래에 띄우는 둥근 [등록] 버튼.
 * 공유 버튼이 없는 앱에서도 등록할 수 있게 한다(2026-12-15 사용자 요청).
 * 다른 앱이 지금 어느 화면인지는 Android가 알려 주지 않으므로, 누르면 그 '앱'을 등록한다
 * (확인된 출석 앱은 출석 화면 주소로, 나머지는 앱 첫 화면으로). '다른 앱 위에 표시' 권한이 필요하다.
 */
class RegisterBubble(context: Context) {
    private val app = context.applicationContext
    private val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null

    val isShown get() = view != null

    fun show(onRegister: () -> Unit, onClose: () -> Unit) {
        hide()
        if (!canShow(app)) return
        val register = circle("등록", 72, 0xFF2454B8.toInt(), 17f).apply {
            contentDescription = "출석 루트에 이 앱 등록"
            setOnClickListener { onRegister() }
        }
        // 앱의 버튼을 가리면 손가락으로 끌어 옮긴다(2026-12-15 노트9 시계 앱에서 아래 버튼을 가렸다).
        val close = circle("✕", 40, 0xFF526176.toInt(), 15f).apply {
            contentDescription = "등록 버튼 닫기"
            setOnClickListener { onClose() }
        }
        val row = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(register)
            addView(close, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(10) })
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(16)
            y = dp(260)
        }
        val drag = DragToMove(params, slop = dp(8)) { runCatching { wm.updateViewLayout(row, params) } }
        register.setOnTouchListener(drag)
        runCatching { wm.addView(row, params) }.onSuccess { view = row }
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    private fun circle(text: String, sizeDp: Int, color: Int, sp: Float) = TextView(app).apply {
        this.text = text
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(dp(2), Color.WHITE)
        }
        if (Build.VERSION.SDK_INT >= 21) elevation = dp(6).toFloat()
    }

    /** 끌면 창을 옮기고, 거의 안 움직였으면 눌린 것으로 본다(onClick). */
    private class DragToMove(
        private val p: WindowManager.LayoutParams,
        private val slop: Int,
        private val update: () -> Unit,
    ) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(v: View, e: android.view.MotionEvent): Boolean {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (moved || kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) {
                        moved = true
                        // 오른쪽·아래 기준 좌표라 손가락 방향과 반대로 더한다.
                        p.x = (startX - dx).toInt().coerceAtLeast(0)
                        p.y = (startY - dy).toInt().coerceAtLeast(0)
                        update()
                    }
                }
                android.view.MotionEvent.ACTION_UP -> if (!moved) v.performClick()
            }
            return true
        }
    }

    private fun dp(v: Int) = (v * app.resources.displayMetrics.density).toInt()

    companion object {
        fun canShow(context: Context) = Settings.canDrawOverlays(context)
    }
}
