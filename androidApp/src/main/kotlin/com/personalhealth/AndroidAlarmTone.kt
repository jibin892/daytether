package com.personalhealth

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class AndroidAlarmTone(private val context: Context) {
    private val preferences = context.getSharedPreferences("health-options", Context.MODE_PRIVATE)
    private val systemDefault = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    private val customUri: Uri?
        get() = preferences.getString("alarmToneUri", null)?.let(Uri::parse)

    var name by mutableStateOf(preferences.getString("alarmToneName", null) ?: "Device default")
        private set

    fun pickerIntent(): Intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm tone")
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, systemDefault)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, customUri ?: systemDefault)
    }

    fun select(uri: Uri, flags: Int): Boolean {
        if (RingtoneManager.isDefault(uri)) {
            reset()
            return true
        }
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val resolver = context.contentResolver
        val readable = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { true } }.getOrNull() == true
        if (!readable) return false
        if (flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0 &&
            flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
            runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        val label = runCatching {
            resolver.query(uri, arrayOf(android.provider.MediaStore.Audio.Media.TITLE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Selected alarm tone"
        val previous = customUri
        preferences.edit().putString("alarmToneUri", uri.toString()).putString("alarmToneName", label).apply()
        name = label
        if (previous != uri) releaseGrant(previous)
        return true
    }

    fun playbackUris(): List<Uri> = listOfNotNull(customUri, systemDefault).distinct()

    fun reset() {
        val previous = customUri
        preferences.edit().remove("alarmToneUri").remove("alarmToneName").apply()
        name = "Device default"
        releaseGrant(previous)
    }

    private fun releaseGrant(uri: Uri?) {
        if (uri != null) runCatching {
            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
