package com.mccal.folio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Tellerium: Software Update has two parts. The page above is Tellerium's own updates (this fork's releases, which
 * install over the top). This section is the official Folio: which release Tellerium is built on and whether McCal has
 * published a newer one. An official APK is signed by its author, so it cannot install over Tellerium; a new Folio
 * reaches Tellerium when the fork merges it (weekly, see MOD.md) and Tellerium releases on top of it.
 */
internal object ModOfficialFolio {
    private const val RELEASES = "https://api.github.com/repos/McCal-Codes/folio/releases?per_page=10"

    /** The Folio version this build is built on: the installed version without Tellerium's revision on the end. */
    fun base(installed: String): String = installed.substringBeforeLast('.').takeIf { '.' in it } ?: installed

    data class Official(val version: String, val url: String, val prerelease: Boolean)

    /** The newest official release (betas included only when [betas]); off the main thread. */
    fun latest(betas: Boolean): Official? = runCatching {
        val connection = (java.net.URL(RELEASES).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        val list = org.json.JSONArray(body)
        (0 until list.length()).map { list.getJSONObject(it) }
            .filter { !it.optBoolean("draft") && (betas || !it.optBoolean("prerelease")) }
            .map { Official(it.getString("tag_name").removePrefix("v"), it.optString("html_url"), it.optBoolean("prerelease")) }
            .filterNot { SoftwareUpdate.isRollbackVersion(it.version) }
            .reduceOrNull { a, b -> if (SoftwareUpdate.isNewer(b.version, a.version)) b else a }
    }.getOrNull()
}

@Composable
internal fun ModOfficialFolioSection() {
    val context = LocalContext.current
    val installed = remember { SoftwareUpdate.installedVersion(context) }
    val base = remember(installed) { ModOfficialFolio.base(installed) }
    var tries by remember { mutableIntStateOf(0) }
    val latest by produceState<ModOfficialFolio.Official?>(null, tries) {
        value = withContext(Dispatchers.IO) { ModOfficialFolio.latest(betas = '-' in base || SoftwareUpdate.beta(context)) }
    }
    Text(androidx.compose.ui.res.stringResource(R.string.mod_official_folio), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = FolioSpace.LARGE.dp, top = FolioSpace.MEDIUM.dp, bottom = FolioSpace.SNUG.dp))
    SheetGroup {
        val newer = latest?.takeIf { SoftwareUpdate.isNewer(it.version, base) }
        val detail = when {
            latest == null -> androidx.compose.ui.res.stringResource(R.string.mod_built_on, base)
            newer != null -> androidx.compose.ui.res.stringResource(R.string.mod_folio_is_out, newer.version)
            else -> androidx.compose.ui.res.stringResource(R.string.mod_built_on_latest, base)
        }
        TweakRow(Icons.Rounded.NewReleases, FolioColors.Value.Indigo, androidx.compose.ui.res.stringResource(R.string.mod_folio_by_mccal), "update-official-folio", detail) {
            val url = latest?.url ?: "https://github.com/McCal-Codes/folio/releases"
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        MenuDivider()
        IosActionRow(androidx.compose.ui.res.stringResource(R.string.mod_check_folio_again), "update-official-check") { tries++ }
    }
    Column(Modifier.fillMaxWidth()) {
        CardNote(
            androidx.compose.ui.res.stringResource(R.string.mod_official_note),
            Modifier.padding(horizontal = FolioSpace.LARGE.dp))
    }
}
