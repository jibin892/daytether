package com.personalhealth

import android.app.NotificationManager
import android.content.*

class ReminderReceiver: BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val app=context.applicationContext as HealthApplication
        val key=intent.getStringExtra("key")?:return
        val action=intent.action?:return
        val at=intent.getLongExtra("at",0)
        when(action) {
            "live" -> app.bridge.reminders.showLive(key,at)
            "hideLive" -> app.bridge.reminders.hideLive(key,at)
            "fire" -> app.session.delivery(key, at)?.let { delivery ->
                val rang = app.bridge.reminders.show(delivery) { id, time -> RoutineAlarmService.start(context,id,time) }
                if (rang && app.bridge.activity?.hasWindowFocus() == true) app.session.presentAlarm(key)
            }
            "silence","stop"->if(app.bridge.reminders.active(key)?.optLong("whenMs")==at){
                if(app.bridge.reminders.active(key)?.optString("category") == "test") app.session.handleAlarm(key,"stop")
                else if(action=="silence") app.bridge.reminders.missed(key) else app.bridge.reminders.clear(key)
                app.session.stopIfShowing(key)
            }
            else->{
                if(at!=0L && !app.session.matchesOccurrence(key,at)) return
                app.session.notificationAction(key,action)
                app.bridge.reminders.clear(key)
            }
        }
        app.session.refreshSchedule(true)
    }
}
class ScheduleRestoreReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED,android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED))
            with(context.applicationContext as HealthApplication) {
                bridge.reminders.resetIndex()
                session.refreshSchedule(true)
            }
    }
}
