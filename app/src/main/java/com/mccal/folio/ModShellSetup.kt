package com.mccal.folio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Tellerium: the guided setup for Quick Toggles (ModShell). Each step checks itself every second and ticks off on its
 * own as you do it in Android's Settings, so you can go back and forth without pressing anything here.
 */
@Composable
internal fun ModShellSetupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var step by remember { mutableStateOf(ModShell.step(context)) }
    val message by ModShell.message.collectAsStateWithLifecycle()
    val ready by ModShell.ready.collectAsStateWithLifecycle()
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        var n = 0
        while (true) {
            if (n++ % 3 == 0 && ModShell.paired(context)) withContext(Dispatchers.IO) { ModShell.ping(context) }
            step = ModShell.step(context)
            delay(1_000)
        }
    }
    FolioDialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(FolioRadius.PANEL.dp)).background(FolioColors.SecondaryBackground)
            .verticalScroll(rememberScrollState()).padding(FolioSpace.LARGE.dp), verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp)) {
            Text(stringResource(R.string.mod_shell_title), color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.mod_shell_intro), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodyMedium)
            val order = ModShell.Step.entries
            fun done(s: ModShell.Step) = order.indexOf(step) > order.indexOf(s)
            SetupStep(1, stringResource(R.string.mod_shell_step_dev), stringResource(R.string.mod_shell_step_dev_text), done(ModShell.Step.DEV_OPTIONS),
                step == ModShell.Step.DEV_OPTIONS, stringResource(R.string.mod_shell_open)) { ModShell.openAboutPhone(context) }
            SetupStep(2, stringResource(R.string.mod_shell_step_wireless), stringResource(R.string.mod_shell_step_wireless_text), done(ModShell.Step.WIRELESS_DEBUGGING),
                step == ModShell.Step.WIRELESS_DEBUGGING, stringResource(R.string.mod_shell_open)) { ModShell.openWirelessDebugging(context) }
            SetupStep(3, stringResource(R.string.mod_shell_step_pair), stringResource(R.string.mod_shell_step_pair_text), done(ModShell.Step.PAIR),
                step == ModShell.Step.PAIR, stringResource(R.string.mod_shell_start)) { ModShell.startPairing(context); ModShell.openWirelessDebugging(context) }
            if (step == ModShell.Step.PAIR) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, Modifier.weight(1f), singleLine = true,
                    placeholder = { Text(stringResource(R.string.mod_shell_code_hint)) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                FolioButton(stringResource(R.string.mod_shell_pair), { ModShell.pairWith(context, code) }, enabled = code.length == 6)
            }
            SetupStep(4, stringResource(R.string.mod_shell_step_start), stringResource(R.string.mod_shell_step_start_text), ready,
                step == ModShell.Step.START, stringResource(R.string.mod_shell_start)) { Thread { ModShell.startHelper(context) }.start() }
            message?.let { Text(it, color = Color.White.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall) }
            if (ready) Text(stringResource(R.string.mod_shell_ready_text), color = FolioColors.Green, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            FolioButton(stringResource(R.string.mod_shell_done), onDismiss, Modifier.fillMaxWidth(), style = FolioButtonStyle.TONAL)
        }
    }
}

@Composable
private fun SetupStep(number: Int, title: String, text: String, done: Boolean, current: Boolean, action: String, onAction: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(if (done) FolioColors.Green else if (current) Color.White.copy(alpha = .22f) else Color.White.copy(alpha = .08f)),
            contentAlignment = Alignment.Center) {
            if (done) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
            else Text(number.toString(), color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
            Text(title, color = Color.White.copy(alpha = if (done || current) 1f else .55f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (!done) Text(text, color = Color.White.copy(alpha = if (current) .75f else .45f), style = MaterialTheme.typography.bodySmall)
            if (current) FolioButton(action, onAction, Modifier.padding(top = FolioSpace.TINY.dp))
        }
    }
}
