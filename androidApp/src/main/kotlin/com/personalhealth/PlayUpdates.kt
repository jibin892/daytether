package com.personalhealth

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentSender.SendIntentException
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

/** Google Play owns the consent, download, installation and restart. */
internal class PlayUpdates(private val activity: ComponentActivity) {
    private val manager = AppUpdateManagerFactory.create(activity)
    private val prefs = activity.getSharedPreferences("playUpdates", 0)
    private var visible = false
    private var checking = false
    private var launching = false
    private var storeDialog: AlertDialog? = null
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        launching = false
    }

    fun setVisible(value: Boolean) {
        visible = value
        if (!value) {
            storeDialog?.dismiss()
            return
        }
        if (checking || launching) return
        checking = true
        manager.appUpdateInfo.addOnCompleteListener { task ->
            checking = false
            if (task.isSuccessful && visible && !activity.isFinishing &&
                activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) offer(task.result)
        }
    }

    private fun offer(info: AppUpdateInfo) {
        val resumed = info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        if (!resumed && info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return
        val version = info.availableVersionCode()
        val elapsed = System.currentTimeMillis() - prefs.getLong("lastOffer", 0)
        if (!resumed && prefs.getInt("version", -1) == version && elapsed in 0L until 86_400_000L) return

        if (resumed || info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
            launching = try {
                manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build())
            } catch (_: SendIntentException) {
                false
            }
            if (!launching) return
        } else {
            storeDialog = AlertDialog.Builder(activity)
                .setTitle("Daytether update available")
                .setMessage("A newer version is available on Google Play.")
                .setPositiveButton("Open Google Play") { _, _ ->
                    val uri = Uri.parse("https://play.google.com/store/apps/details?id=" + activity.packageName)
                    try { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: ActivityNotFoundException) { }
                }
                .setNegativeButton("Later", null)
                .setOnDismissListener { storeDialog = null }
                .show()
        }
        prefs.edit().putInt("version", version).putLong("lastOffer", System.currentTimeMillis()).apply()
    }
}
