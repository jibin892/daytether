package com.personalhealth.core.notifications

import android.app.*
import android.content.*
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import com.personalhealth.core.model.AlertSpec
import com.personalhealth.core.model.AppLanguage
import com.personalhealth.core.model.localizedCopy
import kotlinx.serialization.json.Json

class AndroidReminders(private val context:Context,private val receiver:Class<out BroadcastReceiver>,
    private val host:Class<out Activity>,private val alarmHost:Class<out Activity>) {
    private val alarms=context.getSystemService(AlarmManager::class.java)
    private val notifications=context.getSystemService(NotificationManager::class.java)
    private val prefs=context.getSharedPreferences("health-reminders",0)
    private val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private fun language(item: JSONObject) = AppLanguage.entries.firstOrNull { it.tag == item.optString("language", "en") } ?: AppLanguage.ENGLISH
    private fun copy(item: JSONObject, english: String) = localizedCopy(english, language(item))
    fun exactAllowed()=Build.VERSION.SDK_INT<31 || alarms.canScheduleExactAlarms()
    fun fullScreenAllowed()=Build.VERSION.SDK_INT<34 || notifications.canUseFullScreenIntent()
    private fun uri(key:String,act:String)=Uri.Builder().scheme("personalhealth").authority(act).appendPath(key).build()
    private fun broadcast(key:String,action:String,at:Long=0L)=PendingIntent.getBroadcast(context,0,
        Intent(context,receiver).setAction(action).setData(uri(key,action)).putExtra("key",key).putExtra("at",at),flags)
    private fun open(key:String,ring:Boolean)=PendingIntent.getActivity(context,0,
        Intent(context,if(ring) alarmHost else host).setData(uri(key,if(ring) "alarm" else "review"))
            .putExtra(if(ring) "alarmKey" else "reviewKey",key)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),flags)
    private fun index(payload:String):Map<String,JSONObject> {
        val a=JSONArray(payload)
        return (0 until a.length()).map{a.getJSONObject(it)}.associateBy{it.getString("key")}
    }
    fun resetIndex(){prefs.edit().remove("precision").apply()}
    fun clear(key:String) { notifications.cancel(key,1);prefs.edit().remove("active:"+key).apply() }
    fun active(key:String):JSONObject?=prefs.getString("active:"+key,null)?.let(::JSONObject)
    fun activeKeys()=prefs.all.keys.filter{it.startsWith("active:")}.map{it.removePrefix("active:")}
    fun replace(payload:String, waiting:(String,Long)->Boolean) {
        val old=index(prefs.getString("items","[]")?:"[]")
        val items=index(payload).toMutableMap()
        // Keep a due platform alarm until its receiver consumes it. A UI refresh can win the race with delivery.
        val now=System.currentTimeMillis()
        for((key,item) in old) {
            val at=item.getLong("whenMs")
            if(key !in items && now-at in 0L..7200000L && waiting(key,at)) items[key]=item
        }
        val stored=JSONArray(items.values.toList()).toString()
        val exact=exactAllowed()
        val force=!prefs.contains("precision") || prefs.getBoolean("precision",false)!=exact
        (old.keys-items.keys).forEach{alarms.cancel(broadcast(it,"fire"))}
        items.forEach{(key,item)->
            if(!force && old[key]?.toString()==item.toString()) return@forEach
            val at=item.getLong("whenMs"); val fire=broadcast(key,"fire",at)
            val test = item.optString("category") == "test"
            if (test && !exact) {
                // Also deliver promptly while this process is alive when the OS batches inexact alarms.
                android.os.Handler(context.mainLooper).postDelayed({
                    if (index(prefs.getString("items","[]") ?: "[]")[key]?.optLong("whenMs") == at)
                        try { fire.send() } catch (_: PendingIntent.CanceledException) { }
                }, (at - System.currentTimeMillis()).coerceAtLeast(1))
            }
            if(item.optBoolean("ring") && exact) {
                try { alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at,open(key,false)),fire) }
                catch(_:SecurityException){alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,fire)}
            } else if (exact) {
                try { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,fire) }
                catch (_: SecurityException) { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,fire) }
            } else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,fire)
        }
        if(force || prefs.getString("items",null)!=stored) check(prefs.edit().putString("items",stored).putBoolean("precision",exact).commit())
        refreshLive(items.values.firstOrNull{it.optBoolean("live") && it.getLong("whenMs")-System.currentTimeMillis() in 1L..3600000L})
    }
    private fun builder(channel:String,name:String,importance:Int,ring:Boolean=false):Notification.Builder {
        if(Build.VERSION.SDK_INT>=26){
            val c=NotificationChannel(channel,name,importance)
            if(ring){
                c.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                c.enableVibration(true)
            } else if(channel=="routine-countdown" || channel=="routine-alarm-screen" || channel=="exam-start") c.setSound(null,null)
            notifications.createNotificationChannel(c)
            return Notification.Builder(context,channel)
        }
        @Suppress("DEPRECATION") val b=Notification.Builder(context)
        if(ring) b.setPriority(Notification.PRIORITY_MAX).setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        return b
    }
    private fun refreshLive(item:JSONObject?) {
        val previousKey=prefs.getString("liveKey",null)
        val previousAt=prefs.getLong("liveAt",0L)
        val nextKey=item?.optString("key")?.takeIf{it.isNotBlank()}
        val nextAt=item?.optLong("whenMs") ?: 0L
        val same=previousKey==nextKey && previousAt==nextAt
        if(!same && previousKey!=null) alarms.cancel(broadcast(previousKey,"live",previousAt))
        if(item==null || !notifications.areNotificationsEnabled()) {
            if(previousKey!=null) alarms.cancel(broadcast(previousKey,"live",previousAt))
            notifications.cancel("live",2)
            prefs.edit().remove("liveKey").remove("liveAt").remove("liveHidden").apply()
            return
        }
        if(!same) prefs.edit().remove("liveHidden").apply()
        prefs.edit().putString("liveKey",nextKey).putLong("liveAt",nextAt).apply()
        if(prefs.getString("liveHidden",null)=="$nextKey@$nextAt") return
        val startAt=(nextAt-120_000L).coerceAtLeast(System.currentTimeMillis())
        if(startAt<=System.currentTimeMillis()) {
            postLive(item)
        } else {
            val start=broadcast(requireNotNull(nextKey),"live",nextAt)
            try {
                if(exactAllowed()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,startAt,start)
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,startAt,start)
            } catch(_:SecurityException) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,startAt,start)
            }
        }
    }
    fun showLive(key:String,at:Long) {
        if(prefs.getString("liveKey",null)!=key || prefs.getLong("liveAt",0L)!=at ||
            prefs.getString("liveHidden",null)=="$key@$at") return
        val item=index(prefs.getString("items","[]") ?: "[]")[key] ?: return
        if(item.optLong("whenMs")!=at || at<=System.currentTimeMillis() || !item.optBoolean("live")) return
        postLive(item)
    }
    fun hideLive(key:String,at:Long) {
        if(prefs.getString("liveKey",null)!=key || prefs.getLong("liveAt",0L)!=at) return
        prefs.edit().putString("liveHidden","$key@$at").apply()
        notifications.cancel("live",2)
    }
    private fun postLive(item:JSONObject) {
        if(!notifications.areNotificationsEnabled()) { notifications.cancel("live",2);return }
        val key=item.getString("key")
        val at=item.getLong("whenMs")
        if(at<=System.currentTimeMillis()) { notifications.cancel("live",2);return }
        val detail=item.optString("body").ifBlank { copy(item,"Next reminder") }
        val b=builder("routine-countdown",copy(item,"Live countdown"),NotificationManager.IMPORTANCE_DEFAULT)
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(item.getString("title"))
            .setContentText(detail).setStyle(Notification.BigTextStyle().bigText(detail))
            .setContentIntent(open(key,false)).setCategory(Notification.CATEGORY_REMINDER)
            .setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(Icon.createWithResource(context,android.R.drawable.ic_menu_view),copy(item,"Open reminder"),open(key,false)).build())
            .addAction(Notification.Action.Builder(Icon.createWithResource(context,android.R.drawable.ic_menu_close_clear_cancel),copy(item,"Hide countdown"),broadcast(key,"hideLive",at)).build())
        if(Build.VERSION.SDK_INT>=26) b.setTimeoutAfter((at-System.currentTimeMillis()).coerceAtLeast(1L))
        if(Build.VERSION.SDK_INT>=36)b.setRequestPromotedOngoing(true)
        notifications.notify("live",2,b.build())
    }
    fun show(delivery: AlertSpec, startPlayer: (String,Long) -> Boolean): Boolean {
        val key = delivery.key
        val at = delivery.whenMs
        val remaining=index(prefs.getString("items","[]") ?: "[]").toMutableMap()
        if (remaining[key]?.optLong("whenMs") != at || !notifications.areNotificationsEnabled()) return false
        remaining.remove(key)
        prefs.edit().putString("items",JSONArray(remaining.values.toList()).toString()).apply()
        val item = JSONObject(Json.encodeToString(delivery))
        val now = System.currentTimeMillis()
        val stopAt = minOf(now + 120_000L, delivery.ringUntil ?: Long.MAX_VALUE)
        if (now >= stopAt) return false
        val ring = delivery.ring
        if(ring) {
            prefs.edit().putString("active:"+key,item.toString()).commit()
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,stopAt,broadcast(key,"silence",at))
            if (startPlayer(key,at)) return true
        }
        notifications.notify(key,1,notification(item,ring,false))
        return ring
    }

    fun ringingNotification(key:String): Notification? = active(key)?.let { notification(it,true,true) }
    fun postFallback(key:String) {
        active(key)?.let {
            if (it.optLong("ringUntil", Long.MAX_VALUE) <= System.currentTimeMillis()) clear(key)
            else notifications.notify(key,1,notification(it,true,false))
        }
    }
    fun missed(key:String) {
        val item=active(key) ?: return
        clear(key)
        if (item.optLong("ringUntil", Long.MAX_VALUE) <= System.currentTimeMillis()) return
        notifications.notify(key,1,notification(item,false,false))
    }
    private fun notification(item:JSONObject, ring:Boolean, player:Boolean):Notification {
        val key=item.getString("key")
        val at=item.getLong("whenMs")
        val target=open(key,ring)
        val language=language(item)
        val silent = item.optBoolean("silent") || (!ring && item.optString("category") == "review" && item.has("ringUntil"))
        val channel=when { player -> "routine-alarm-screen";ring -> "routine-alarms";silent -> "exam-start";else -> "personal-routines" }
        val channelName=localizedCopy(if(ring)"Ringing reminders" else if (silent) "Quiet exam reminders" else "Routine reminders",language)
        val b=builder(channel,channelName,
            if(ring) NotificationManager.IMPORTANCE_HIGH else if (silent) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT,ring && !player)
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(item.getString("title")).setContentText(item.getString("body"))
            .setAutoCancel(!ring).setContentIntent(target).setVisibility(Notification.VISIBILITY_PRIVATE)
        if(ring){
            b.setOngoing(true).setCategory(Notification.CATEGORY_ALARM).setDeleteIntent(broadcast(key,"stop",at))
            if(fullScreenAllowed()) b.setFullScreenIntent(target,true)
            if(Build.VERSION.SDK_INT>=26) b.setTimeoutAfter((item.optLong("ringUntil",Long.MAX_VALUE) - System.currentTimeMillis()).coerceIn(1,120000))
            if(Build.VERSION.SDK_INT>=31 && player) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            if(Build.VERSION.SDK_INT<26) b.setPriority(Notification.PRIORITY_MAX)
        }
        if (item.getString("category") == "test") {
            b.addAction(Notification.Action.Builder(null, copy(item,if (ring) "Stop test alarm" else "Dismiss test"),
                broadcast(key, if (ring) "stop" else "dismissTest",at)).build())
        } else if (item.getString("category") == "workBreak") {
            b.addAction(Notification.Action.Builder(null,copy(item,"Took a break"),broadcast(key,"breakTaken",at)).build())
            if(ring) b.addAction(Notification.Action.Builder(null,copy(item,"Stop alarm"),broadcast(key,"stop",at)).build())
            b.addAction(Notification.Action.Builder(null,copy(item,"End session"),broadcast(key,"endWork",at)).build())
        } else if(item.getString("category") !in listOf("review","workEnd")){
            for((action,title) in listOf("done" to "Done","later" to "In 20 minutes",if(ring) "stop" to "Stop" else "skip" to "Skip this reminder"))
                b.addAction(Notification.Action.Builder(null,copy(item,title),broadcast(key,action,at)).build())
        } else if(ring) b.addAction(Notification.Action.Builder(null,copy(item,"Stop"),broadcast(key,"stop",at)).build())
        val result=b.build()
        if(ring && !player) result.flags=result.flags or Notification.FLAG_INSISTENT
        return result
    }
}
