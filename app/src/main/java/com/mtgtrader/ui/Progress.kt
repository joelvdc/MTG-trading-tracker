package com.mtgtrader.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A button's words: [label], or a spinner with [working] while [busy]. Progress belongs in the button that was pressed
 * (or above a list, never as an item in it), so it's in view wherever the page is scrolled; in the accent colour, as the
 * button itself is greyed out meanwhile. Since 1.157.
 */
@Composable
internal fun BusyLabel(busy: Boolean, working: String, label: String, fontWeight: FontWeight? = null) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(16.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(working, color = MaterialTheme.colorScheme.primary, fontWeight = fontWeight)
    } else Text(label, fontWeight = fontWeight)
}
