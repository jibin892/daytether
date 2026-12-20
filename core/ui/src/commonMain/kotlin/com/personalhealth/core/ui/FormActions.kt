package com.personalhealth.core.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/** The shell draws the current form's actions below the scrollable fields and above the keyboard. */
class FormActionHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
        internal set
}
val LocalFormActionHost = staticCompositionLocalOf<FormActionHost?> { null }

@Composable fun FormSubmit(label:String, enabled:Boolean, cancel:(()->Unit)?=null,
                            cancelLabel:String="Cancel", save:()->Unit) {
    val host = LocalFormActionHost.current
    val actions: @Composable () -> Unit = { FormActionRow(label,enabled,cancel,cancelLabel,save) }
    if(host == null) actions() else {
        val latest by rememberUpdatedState(actions)
        DisposableEffect(host) {
            val draw: @Composable () -> Unit = { latest() }
            host.content = draw
            onDispose { if(host.content === draw) host.content=null }
        }
    }
}

@Composable fun FormActionRow(label:String, enabled:Boolean, cancel:(()->Unit)?=null,
                               cancelLabel:String="Cancel", save:()->Unit) {
    val visibleLabel = appText(label)
    val visibleCancelLabel = appText(cancelLabel)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measure = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        val labelWidth = with(LocalDensity.current) {
            (measure.measure(visibleLabel,style,softWrap=false).size.width +
                measure.measure(visibleCancelLabel,style,softWrap=false).size.width).toDp()
        }
        if (cancel != null && labelWidth + 94.dp > maxWidth) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                FlowButton(onClick=save,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) { Text(visibleLabel) }
                TextButton(onClick=cancel,modifier=Modifier.heightIn(min=48.dp)) { Text(visibleCancelLabel) }
            }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(cancel!=null) TextButton(onClick=cancel,modifier=Modifier.heightIn(min=48.dp)) { Text(visibleCancelLabel) }
            FlowButton(onClick=save,enabled=enabled,modifier=Modifier.weight(1f).heightIn(min=50.dp)) { Text(visibleLabel) }
        }
    }
}
