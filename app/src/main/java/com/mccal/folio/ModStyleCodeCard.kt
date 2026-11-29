package com.mccal.folio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tellerium: Settings › Backup › Style Code. Make a code of this Tellerium's look (with the app layout if the switch is
 * on), copy or share it, or paste someone's code to take on their look; the last applied code can be undone.
 */
@Composable
internal fun ModStyleCodeCard(model: LauncherModel) {
    val context = LocalContext.current
    var includeLayout by remember { mutableStateOf(false) }
    var made by remember { mutableStateOf<String?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var canUndo by remember { mutableStateOf(model.canUndoStyleCode()) }

    SettingsCard(stringResource(R.string.mod_style_code)) {
        SettingsSwitch(stringResource(R.string.mod_style_code_include_layout), includeLayout, { includeLayout = it }, "style-code-layout")
        MenuDivider()
        IosActionRow(stringResource(R.string.mod_style_code_create), "style-code-create") {
            made = model.styleCodeState()?.let { ModStyleCode.encode(it, includeLayout) }
            if (made == null) message = context.getString(R.string.mod_style_code_failed)
        }
        MenuDivider()
        IosActionRow(stringResource(R.string.mod_style_code_use), "style-code-use") { pasting = true }
        if (canUndo) {
            MenuDivider()
            IosActionRow(stringResource(R.string.mod_style_code_undo), "style-code-undo") {
                message = context.getString(if (model.undoStyleCode()) R.string.mod_style_code_undone else R.string.mod_style_code_failed)
                canUndo = model.canUndoStyleCode()
            }
        }
    }
    CardNote(stringResource(R.string.mod_style_code_note), Modifier.padding(horizontal = FolioSpace.TINY.dp))

    made?.let { code ->
        AlertDialog(onDismissRequest = { made = null },
            title = { Text(stringResource(R.string.mod_style_code_yours)) },
            text = {
                Column {
                    Text(stringResource(if (includeLayout) R.string.mod_style_code_has_layout else R.string.mod_style_code_style_only), fontSize = FolioType.FOOTNOTE.sp)
                    SelectionContainer(Modifier.padding(top = 8.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                        Text(code, fontFamily = FontFamily.Monospace, fontSize = FolioType.CAPTION.sp, maxLines = 12, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.mod_style_code), code))
                    message = context.getString(R.string.mod_style_code_copied); made = null
                }) { Text(stringResource(R.string.mod_style_code_copy)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code), null)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    made = null
                }) { Text(stringResource(R.string.mod_style_code_share)) }
            })
    }

    if (pasting) StyleCodePasteDialog(onDismiss = { pasting = false }) { payload, layout ->
        pasting = false
        val ok = model.applyStyleCode(payload, layout)
        message = context.getString(if (ok) R.string.mod_style_code_applied else R.string.mod_style_code_failed)
        canUndo = model.canUndoStyleCode()
    }

    message?.let {
        AlertDialog(onDismissRequest = { message = null }, text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.ok)) } })
    }
}

@Composable
private fun StyleCodePasteDialog(onDismiss: () -> Unit, onApply: (ModStyleCode.Payload, Boolean) -> Unit) {
    val context = LocalContext.current
    var text by remember {
        // Starts with what's on the clipboard when it is a code, so a copied code is one tap away.
        val clip = runCatching { context.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
        mutableStateOf(clip?.trim()?.takeIf { it.startsWith(ModStyleCode.PREFIX) } ?: "")
    }
    val read = remember(text) { if (text.isBlank()) null else ModStyleCode.decode(text) }
    val payload = (read as? ModStyleCode.Read.Ok)?.payload
    var moveApps by remember(payload) { mutableStateOf(payload?.layout != null) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mod_style_code_use)) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(max = 140.dp),
                    placeholder = { Text(stringResource(R.string.mod_style_code_paste_hint)) },
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = FolioType.CAPTION.sp))
                val note = when (read) {
                    null -> null
                    is ModStyleCode.Read.Ok -> if (read.payload.layout != null) stringResource(R.string.mod_style_code_has_layout) else stringResource(R.string.mod_style_code_style_only)
                    ModStyleCode.Read.TooLarge -> stringResource(R.string.mod_style_code_too_large)
                    else -> stringResource(R.string.mod_style_code_not_valid)
                }
                note?.let { Text(it, fontSize = FolioType.FOOTNOTE.sp, modifier = Modifier.padding(top = 8.dp)) }
                if (payload?.layout != null) SettingsSwitch(stringResource(R.string.mod_style_code_apply_layout), moveApps, { moveApps = it }, "style-code-apply-layout")
            }
        },
        confirmButton = { TextButton(enabled = payload != null, onClick = { payload?.let { onApply(it, moveApps) } }) { Text(stringResource(R.string.mod_style_code_apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
