package app.attendroute.data

import android.content.Context
import java.time.LocalTime

/** 작은 설정값. 데이터베이스가 아니라 SharedPreferences에 둔다. */
class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var notifyTime: LocalTime
        get() = LocalTime.parse(prefs.getString(KEY_NOTIFY, "21:00"))
        set(value) = prefs.edit().putString(KEY_NOTIFY, value.toString()).apply()

    /** 남은 출석이 있으면 자정 전까지 1시간마다 다시 알림. 기본 켬. */
    var hourlyRepeat: Boolean
        get() = prefs.getBoolean(KEY_HOURLY, true)
        set(value) = prefs.edit().putBoolean(KEY_HOURLY, value).apply()

    /**
     * 브라우저 탭 [등록] 버튼이 보내는 표식. 이 값이 맞을 때만 받은 주소를 등록한다
     * (출석 루트는 공유를 받으려고 다른 앱에 열려 있어서, 다른 앱이 등록을 흉내 내지 못하게).
     */
    val registerToken: String
        get() = prefs.getString(KEY_TOKEN, null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_TOKEN, it).apply()
        }

    /**
     * 등록하려고 연 앱. 그 앱의 출석 화면에서 공유가 들어오면 이 앱으로 열도록 저장한다.
     * 30분이 지나면 무시한다.
     */
    var pendingPkg: String?
        get() {
            val at = prefs.getLong(KEY_PENDING_AT, 0)
            if (System.currentTimeMillis() - at > 30 * 60 * 1000L) return null
            return prefs.getString(KEY_PENDING_PKG, null)
        }
        set(value) = prefs.edit().putString(KEY_PENDING_PKG, value)
            .putLong(KEY_PENDING_AT, if (value == null) 0 else System.currentTimeMillis()).apply()

    /** 알림이 올 때 진동 한 번. 기본 켬(2026-12-15 사용자: 설정에서 켜고 끔). */
    var vibrate: Boolean
        get() = prefs.getBoolean(KEY_VIBRATE, true)
        set(value) = prefs.edit().putBoolean(KEY_VIBRATE, value).apply()

    /** 알림 권한을 자동으로 물어본 횟수. 안드로이드는 두 번 거절하면 더 묻지 않으므로 그 뒤에는 설정 화면으로 보낸다. */
    var notifyAsks: Int
        get() = prefs.getInt(KEY_NOTIFY_ASKS, 0)
        set(value) = prefs.edit().putInt(KEY_NOTIFY_ASKS, value).apply()

    private companion object {
        const val KEY_NOTIFY_ASKS = "notify_asks"
        const val KEY_VIBRATE = "vibrate"
        const val KEY_PENDING_PKG = "pending_pkg"
        const val KEY_PENDING_AT = "pending_at"
        const val KEY_NOTIFY = "notify_time"
        const val KEY_HOURLY = "hourly_repeat"
        const val KEY_TOKEN = "register_token"
    }
}
