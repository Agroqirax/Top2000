package nl.agroqirax.top2000.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import nl.agroqirax.top2000.container

/** Fires favourite alerts and widget refreshes; re-plans both after a reboot or a clock change. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val container = context.container
        container.scope.launch {
            try {
                container.awaitReady()
                when (intent.action) {
                    ACTION_FAVORITE_ALARM -> container.alarms.onAlarm()
                    ACTION_FAVORITE_START -> container.alarms.onStart()
                    ACTION_WIDGET_TICK -> container.widgets.updateAll()
                    else -> {
                        container.alarms.reschedule()
                        container.widgets.updateAll()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_FAVORITE_ALARM = "nl.agroqirax.top2000.action.FAVORITE_ALARM"
        const val ACTION_FAVORITE_START = "nl.agroqirax.top2000.action.FAVORITE_START"
        const val ACTION_WIDGET_TICK = "nl.agroqirax.top2000.action.WIDGET_TICK"
    }
}
