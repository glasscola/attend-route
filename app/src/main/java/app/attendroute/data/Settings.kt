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

    /** 정확한 시각 알림을 쓸지. 기본은 켬. 권한이 없으면 10분 창으로 예약된다. */
    var exactWanted: Boolean
        get() = prefs.getBoolean(KEY_EXACT, true)
        set(value) = prefs.edit().putBoolean(KEY_EXACT, value).apply()

    /** "오늘은 쉬기"를 누른 날짜(yyyy-MM-dd). */
    var restDay: String
        get() = prefs.getString(KEY_REST, "") ?: ""
        set(value) = prefs.edit().putString(KEY_REST, value).apply()

    /** 자동 등록을 이미 처리한 출석 앱 키(지운 곳을 다시 넣지 않기 위해). */
    var seededKeys: Set<String>
        get() = prefs.getStringSet(KEY_SEEDED, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_SEEDED, value).apply()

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

    private companion object {
        const val KEY_PENDING_PKG = "pending_pkg"
        const val KEY_PENDING_AT = "pending_at"
        const val KEY_SEEDED = "seeded_keys"
        const val KEY_NOTIFY = "notify_time"
        const val KEY_HOURLY = "hourly_repeat"
        const val KEY_EXACT = "exact_wanted"
        const val KEY_REST = "rest_day"
    }
}
