package com.personalhealth

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup.LayoutParams
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

class HealthPrivacyActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val padding = (24 * resources.displayMetrics.density).roundToInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        fun paragraph(value: String, size: Float) {
            content.addView(TextView(this).apply {
                text = value
                textSize = size
                setPadding(0, 0, 0, padding)
            })
        }
        paragraph("How Daytether uses your activity", 24f)
        paragraph("With your permission, Daytether reads your step count and active calories from Health Connect. You can see your daily totals and compare previous days in Activity history.", 18f)
        paragraph("These totals can include activity from a synced watch. Daytether stores your history on this device. You can change either permission in Health Connect at any time.", 18f)
        content.addView(Button(this).apply {
            text = "Read the privacy policy"
            setOnClickListener {
                val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://jibin892.github.io/daytether-support/privacy.html"))
                try {
                    startActivity(link)
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(this@HealthPrivacyActivity, "No browser is available on this device.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        })
        setContentView(ScrollView(this).apply { addView(content, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT) })
    }
}
