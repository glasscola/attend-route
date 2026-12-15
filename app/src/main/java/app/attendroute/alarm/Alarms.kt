package app.attendroute.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.attendroute.MainActivity
import app.attendroute.R
import app.attendroute.data.Repo
import app.attendroute.data.Settings
import app.attendroute.logic.Rules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

/** 매일 알림(첫 알림, 다시 알림)을 예약한다. */
object Alarms {
    const val KIND_MAIN = 1
    const val KIND_REMIND = 2
    const val EXTRA_KIND = "kind"
    /**
     * 보통 앱 알림처럼 위에 작게 뜨고 소리는 없다(2026-12-15 사용자). 진동은 설정의 스위치로 고른다.
     * 채널의 진동·소리는 만든 뒤 앱이 바꿀 수 없어서 진동 있음/없음 두 채널을 두고 골라 쓴다.
     */
    const val CHANNEL_ID = "daily_attend_vibrate"
    const val CHANNEL_QUIET = "daily_attend_quiet"
    private const val OLD_CHANNEL_ID = "daily_attend"
    private val VIBRATE_ONCE = longArrayOf(0, 300)
    const val NOTIFICATION_ID = 100
    private const val WINDOW_MS = 10 * 60 * 1000L

    fun canExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    /**
     * 첫 알림(매일 정한 시각)과 다시 알림(자정 전까지 1시간마다)을 예약한다.
     * 다시 알림이 울렸을 때 남은 곳이 없으면 아무것도 보내지 않는다.
     */
    fun scheduleAll(context: Context) {
        val settings = Settings(context)
        val now = LocalDateTime.now()
        // '정확한 시각에 알림' 설정은 뺐다(2026-12-15 사용자: 필요 없음). 할 수 있으면 늘 정확히, 못 하면 10분 창.
        scheduleAt(context, KIND_MAIN, Rules.nextTrigger(now, settings.notifyTime))
        val next = if (settings.hourlyRepeat) Rules.nextHourly(now, settings.notifyTime) else null
        if (next != null) scheduleAt(context, KIND_REMIND, next) else cancel(context, KIND_REMIND)
    }

    /** 다음 알림 시각(설정 화면 표시용). */
    fun nextAlarm(context: Context): LocalDateTime {
        val settings = Settings(context)
        val now = LocalDateTime.now()
        val main = Rules.nextTrigger(now, settings.notifyTime)
        val hourly = if (settings.hourlyRepeat) Rules.nextHourly(now, settings.notifyTime) else null
        return if (hourly != null && hourly.isBefore(main)) hourly else main
    }

    private fun scheduleAt(context: Context, kind: Int, time: LocalDateTime) {
        val am = context.getSystemService(AlarmManager::class.java)
        val at = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pending(context, kind)
        if (canExact(context) && kind == KIND_MAIN) {
            // 매일 첫 알림은 알람시계 예약: 설치 직후 재부팅해 앱 대기 버킷이 '안 씀'이어도 미뤄지지 않는다
            // (2026-12-13 노트9에서 일반 정확 예약이 약 24시간 밀림). 기기에 따라 잠금 화면 등에 다음 알람으로 표시된다.
            val show = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        } else if (canExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            // 정확한 시각을 못 쓰는 경우(안드로이드 12에서 사용자가 끈 경우)만 여기로 온다.
            // setAndAllowWhileIdle은 Android 10 노트9에서 창이 5시간 넘게 잡혔다(2026-12-13 확인). 10분 창으로 예약한다.
            am.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, pi)
        }
    }

    fun cancel(context: Context, kind: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, kind))
    }

    private fun pending(context: Context, kind: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, kind,
            Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_KIND, kind),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL_ID)
        // 카톡처럼 위에 창 하나 뜨고(높은 중요도) 진동 한 번, 소리는 없다(2026-12-15 사용자).
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "매일 출석 알림(진동)", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "정한 시각에 오늘 남은 출석을 알려 줍니다. 진동 한 번, 소리 없음."
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = VIBRATE_ONCE
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_QUIET, "매일 출석 알림(진동 없음)", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "정한 시각에 오늘 남은 출석을 알려 줍니다. 진동·소리 없음."
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    /**
     * 알림이 실제로 화면에 나올 수 있는지. 권한(안드로이드 13+)뿐 아니라 앱 알림을 통째로 껐거나
     * 출석 알림 채널을 꺼 둔 경우도 본다(2026-12-15 사용자: 알림창이 안 뜸).
     */
    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val id = if (Settings(context).vibrate) CHANNEL_ID else CHANNEL_QUIET
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(id)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** 오늘 남은 곳을 알린다. 권한이 없으면 아무것도 하지 않는다. */
    fun postReminder(context: Context, remaining: Int, again: Boolean) {
        if (!canNotify(context)) return
        val start = PendingIntent.getActivity(
            context, 10,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_START)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = if (again) "아직 출석 ${remaining}곳 남았어요" else "오늘 출석 ${remaining}곳 남음"
        val vibrate = Settings(context).vibrate
        val n = NotificationCompat.Builder(context, if (vibrate) CHANNEL_ID else CHANNEL_QUIET)
            .setSmallIcon(R.drawable.ic_stat_check)
            .setContentTitle(title)
            .setContentText("누르면 첫 번째 출석 화면부터 차례로 엽니다.")
            .setContentIntent(start)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSilent(false)
            .setVibrate(if (vibrate) VIBRATE_ONCE else null)
            .setOnlyAlertOnce(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
        } catch (_: SecurityException) {
            // 권한이 방금 꺼진 경우. 다음 예약은 그대로 둔다.
        }
    }
}

/** 예약한 시각에 불린다. 다음 날을 다시 예약하고, 남은 곳이 있으면 알린다. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getIntExtra(Alarms.EXTRA_KIND, Alarms.KIND_MAIN)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = Repo(context)
                Alarms.scheduleAll(context)
                val remaining = repo.pendingToday().size
                if (remaining > 0) Alarms.postReminder(context, remaining, again = kind == Alarms.KIND_REMIND)
            } finally {
                pending.finish()
            }
        }
    }
}

/** 재부팅·업데이트·시각 변경·권한 변경 뒤 다시 예약한다. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Alarms.scheduleAll(context)
    }
}
