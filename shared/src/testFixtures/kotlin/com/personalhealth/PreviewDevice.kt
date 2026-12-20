package com.personalhealth

class PreviewDevice: DeviceBridge {
    var value:String?=null
    var writable=true
    var scheduled=""
    val cleared=mutableListOf<String>()
    override fun readPlan()=value
    override fun writePlan(value:String):Boolean { if(writable) this.value=value;return writable }
    override fun schedule(payload:String){scheduled=payload}
    var alertsAllowed=false
    var accessRequests=0
    override fun notificationsAllowed()=alertsAllowed
    override fun askNotifications(){ accessRequests++ }
    override fun shareText(text:String)=Unit
    override fun alarmAccess()="Test"
    override fun requestAlarmAccess(){ accessRequests++ }
    override fun clearAlert(key:String){cleared+=key}
    override fun clearDeviceExtras()=Unit
    override fun healthReadings()="{}"
    override fun connectHealth()=Unit
}
