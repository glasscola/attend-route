package app.attendroute

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView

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
        // 사용자가 준 그림(2026-12-15): 짙은 남색 원 + 책갈피 + '등록'. 닫기 ✕는 빼고 아래로 끌어내면 닫힌다.
        val button = ImageView(app).apply {
            setImageResource(R.drawable.register_bubble)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "출석 루트에 이 앱 등록. 아래로 끌어내면 닫힘"
            setOnClickListener { onRegister() }
            if (Build.VERSION.SDK_INT >= 21) elevation = dp(6).toFloat()
        }
        val params = WindowManager.LayoutParams(
            dp(SIZE_DP),
            dp(SIZE_DP),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(16)
            y = dp(260)
        }
        val drag = DragToMove(
            params,
            slop = dp(8),
            closeZone = dp(CLOSE_ZONE_DP),
            screenHeight = { app.resources.displayMetrics.heightPixels },
            update = { runCatching { wm.updateViewLayout(button, params) } },
            onDropToClose = onClose,
        )
        button.setOnTouchListener(drag)
        runCatching { wm.addView(button, params) }.onSuccess { view = button }
    }

    fun hide() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }

    /**
     * 끌면 창을 옮기고, 거의 안 움직였으면 눌린 것으로 본다(onClick).
     * 화면 맨 아래(closeZone 안)에서 손을 떼면 닫는다. 그 근처에 오면 흐려져 닫힐 것을 알린다.
     */
    private class DragToMove(
        private val p: WindowManager.LayoutParams,
        private val slop: Int,
        private val closeZone: Int,
        private val screenHeight: () -> Int,
        private val update: () -> Unit,
        private val onDropToClose: () -> Unit,
    ) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        private fun inCloseZone(rawY: Float) = rawY >= screenHeight() - closeZone

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (moved || kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) {
                        moved = true
                        // 오른쪽·아래 기준 좌표라 손가락 방향과 반대로 더한다.
                        p.x = (startX - dx).toInt().coerceAtLeast(0)
                        p.y = (startY - dy).toInt().coerceAtLeast(0)
                        v.alpha = if (inCloseZone(e.rawY)) 0.4f else 1f
                        update()
                    }
                }
                MotionEvent.ACTION_UP -> when {
                    !moved -> v.performClick()
                    inCloseZone(e.rawY) -> onDropToClose()
                    else -> v.alpha = 1f
                }
                MotionEvent.ACTION_CANCEL -> v.alpha = 1f
            }
            return true
        }
    }

    private fun dp(v: Int) = (v * app.resources.displayMetrics.density).toInt()

    companion object {
        private const val SIZE_DP = 72
        /** 손가락을 화면 맨 아래 이만큼 안에서 떼면 닫힌다. */
        private const val CLOSE_ZONE_DP = 72

        fun canShow(context: Context) = Settings.canDrawOverlays(context)
    }
}
