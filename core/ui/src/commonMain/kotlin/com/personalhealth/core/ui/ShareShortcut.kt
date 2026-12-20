package com.personalhealth.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.ShareDestination

/** WhatsApp is the one-tap route; the adjacent menu keeps other sharing choices available. */
@Composable fun ShareShortcut(
    title: String,
    instagramAvailable: Boolean,
    onShare: (ShareDestination) -> Unit,
    label: String? = null,
    modifier: Modifier = Modifier
) {
    var showOptions by rememberSaveable(title) { mutableStateOf(false) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (label == null) {
            IconButton(onClick = { onShare(ShareDestination.WHATSAPP) }, modifier = Modifier.size(48.dp)) {
                Glyph(Symbol.Share, description = appTextFormat("Share %s via WhatsApp", title), size = 20.dp,
                    tint = androidx.compose.material3.MaterialTheme.colorScheme.primary)
            }
        } else {
            val shareDescription = appTextFormat("%s via WhatsApp", appText(appText(label)))
            TextButton(onClick = { onShare(ShareDestination.WHATSAPP) },
                modifier = Modifier.semantics { contentDescription = shareDescription }) {
                Glyph(Symbol.Share, size = 17.dp)
                Spacer(Modifier.width(6.dp))
                Text(appText(label))
            }
        }
        IconButton(onClick = { showOptions = true }, modifier = Modifier.size(48.dp)) {
            Glyph(Symbol.More, description = appTextFormat("More ways to share %s", title), size = 19.dp,
                tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (showOptions) PickerPanel("More ways to share", { showOptions = false }) {
        Caption("WhatsApp opens with your reminder ready. Instagram opens their chat; More apps lets you choose another app.")
        if (instagramAvailable) MenuRow(Symbol.Person, "Open Instagram chat") {
            showOptions = false
            onShare(ShareDestination.INSTAGRAM)
        }
        MenuRow(Symbol.Share, "More apps") {
            showOptions = false
            onShare(ShareDestination.OTHER_APPS)
        }
    }
}
