package cz.musicsquare.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import cz.musicsquare.MainActivity

/** Naplánuje budík přes AlarmManager.setAlarmClock (zazvoní přesně i v úsporném režimu). */
object AlarmScheduler {

    private const val REQ_ALARM = 7001
    private const val REQ_SNOOZE = 7002
    private const val REQ_SHOW = 7003

    fun firePendingIntent(context: Context, snooze: Boolean): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            if (snooze) REQ_SNOOZE else REQ_ALARM,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE)
                .putExtra(AlarmReceiver.EXTRA_SNOOZE, snooze),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun showIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, REQ_SHOW,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_ALARM)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Smí aplikace plánovat přesné budíky? (Android 12+ to může uživatel zakázat.) */
    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    /** Přeplánuje budík i odložení podle uloženého nastavení. */
    fun reschedule(context: Context, s: AlarmSettings) {
        val am = context.getSystemService(AlarmManager::class.java)
        set(context, am, s.nextTrigger(), snooze = false)
        set(context, am, s.snoozeAt.takeIf { it > System.currentTimeMillis() }, snooze = true)
    }

    private fun set(context: Context, am: AlarmManager, at: Long?, snooze: Boolean) {
        val pi = firePendingIntent(context, snooze)
        am.cancel(pi)
        if (at == null) return
        if (canScheduleExact(context)) {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(context)), pi)
        } else {
            // Bez povolení přesných budíků: co nejblíž požadovanému času
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }
}
