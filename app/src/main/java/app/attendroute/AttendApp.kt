package app.attendroute

import android.app.Application
import app.attendroute.alarm.Alarms

class AttendApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Alarms.ensureChannel(this)
        Alarms.scheduleAll(this)
        ShareShortcut.publish(this)
    }
}
