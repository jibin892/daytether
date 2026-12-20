package com.personalhealth.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.ContactAction
import com.personalhealth.core.model.Person
import com.personalhealth.core.model.Role

@Composable
fun ReminderContactActions(person: Person, onAction: (ContactAction) -> Unit) {
    if (person.role == Role.SELF || person.whatsappNumber.isNullOrBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Caption(appTextFormat("Contact %s", person.name))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AssistChip(
                onClick = { onAction(ContactAction.WHATSAPP) },
                modifier = Modifier.heightIn(min = 48.dp),
                label = { Text(appText("WhatsApp")) },
                leadingIcon = { Glyph(Symbol.Chat, size = 17.dp, tint = MaterialTheme.colorScheme.primary) },
            )
            AssistChip(
                onClick = { onAction(ContactAction.CALL) },
                modifier = Modifier.heightIn(min = 48.dp),
                label = { Text(appText("Call")) },
                leadingIcon = { Glyph(Symbol.Phone, size = 17.dp, tint = MaterialTheme.colorScheme.primary) },
            )
            AssistChip(
                onClick = { onAction(ContactAction.MESSAGE) },
                modifier = Modifier.heightIn(min = 48.dp),
                label = { Text(appText("Message")) },
                leadingIcon = { Glyph(Symbol.Message, size = 17.dp, tint = MaterialTheme.colorScheme.primary) },
            )
        }
    }
}
