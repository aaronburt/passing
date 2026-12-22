package io.github.aaronburt.passing

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Page(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 88.dp)) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(start = if (onBack == null) 24.dp else 12.dp, end = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_back), contentDescription = "Back to settings")
                }
            }
            Text(title, fontSize = 26.sp)
        }
        content()
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

/** A setting: what it is, a line about it, and whatever sits at the end. */
@Composable
private fun Entry(title: String, note: String?, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 17.sp)
            if (note != null) Text(note, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        end()
    }
}

@Composable
private fun Chevron() {
    Icon(
        painterResource(R.drawable.ic_chevron),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun SettingsPage(model: ListsViewModel, onAddShop: () -> Unit) {
    val uri = LocalUriHandler.current
    Page("Settings") {
        Heading("Theme")
        ThemeMode.entries.forEach { mode ->
            Row(
                Modifier.fillMaxWidth()
                    .selectable(model.themeMode == mode, role = Role.RadioButton) { model.chooseTheme(mode) }
                    .heightIn(min = 48.dp).padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = model.themeMode == mode, onClick = null)
                Text(mode.label, Modifier.padding(start = 18.dp), fontSize = 17.sp)
            }
        }
        // Wallpaper colours arrived in Android 12.
        if (Build.VERSION.SDK_INT >= 31) {
            Entry(
                "Wallpaper colours",
                "When off, Passing uses navy and yellow",
                Modifier.toggleable(model.wallpaper, role = Role.Switch, onValueChange = model::chooseWallpaper),
            ) { Switch(checked = model.wallpaper, onCheckedChange = null) }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Heading("My shops")
        model.myShops.forEach { shop ->
            Entry(shop.name, model.distances?.get(shop.key)?.let(::distanceLabel)) {
                IconButton(onClick = { model.deleteShop(shop) }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = "Delete ${shop.name}",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        TextButton(onClick = onAddShop, Modifier.padding(horizontal = 12.dp)) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(20.dp))
            Text("Add a shop", Modifier.padding(start = 8.dp))
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Entry(
            "Recently deleted",
            if (model.deleted.isEmpty()) "Nothing to restore" else "${model.deleted.size} to restore, kept for 24 hours",
            Modifier.clickable { model.page = Page.DELETED },
        ) { Chevron() }
        Entry(
            "Privacy promise",
            "No accounts, ads or tracking",
            Modifier.clickable { model.page = Page.PRIVACY },
        ) { Chevron() }
        UpdateEntry(model)

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Heading("About")
        Entry("Built with AI", "This app was built with AI, and reviewed and orchestrated by a human.")

        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Heading("Credits")
        // The data licence asks for this credit.
        Entry(
            "Shop data",
            "© OpenStreetMap contributors, ODbL 1.0",
            Modifier.clickable { uri.openUri("https://www.openstreetmap.org/copyright") },
        )
    }
}

@Composable
private fun UpdateEntry(model: ListsViewModel) {
    val uri = LocalUriHandler.current
    val have = "You have version ${model.version}"
    when (val update = model.update) {
        is Update.Ready -> Entry("Version ${update.release.version} is ready", have) {
            Button(onClick = { uri.openUri(update.release.url) }) { Text("Download") }
        }
        else -> Entry(
            "Check for update",
            when (update) {
                Update.Checking -> "Checking"
                Update.UpToDate -> "You're up to date with version ${model.version}"
                Update.Failed -> "Couldn't check. Are you online?"
                else -> have
            },
            Modifier.clickable(onClick = model::checkForUpdate),
        ) {
            Icon(
                painterResource(R.drawable.ic_refresh),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun DeletedPage(model: ListsViewModel) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    Page("Recently deleted", onBack = { model.page = Page.SETTINGS }) {
        Text(
            "Deleted things are kept for 24 hours.",
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val now = System.currentTimeMillis()
        model.deleted.forEach { entry ->
            Entry(entry.title, "${entry.detail}, ${timeLeft(entry.at, now)}") {
                TextButton(onClick = { model.restore(entry.id) }) { Text("Restore") }
            }
            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
        }
        if (model.deleted.isEmpty()) {
            Text("Nothing deleted in the last 24 hours.", Modifier.padding(24.dp))
        } else {
            OutlinedButton(
                onClick = { confirming = true },
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            ) { Text("Clear history") }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Clear history?") },
            text = { Text("Everything in Recently deleted will be gone for good. This can't be undone.") },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        model.clearHistory()
                        confirming = false
                    },
                ) { Text("Clear history") }
            },
        )
    }
}

private data class Promise(val does: String, val note: String?, val yes: Boolean)

// Keep these true: check them whenever what the app stores or sends changes.
private val promises = listOf(
    Promise("Need an account", null, false),
    Promise("Show ads", null, false),
    Promise("Track you", "No analytics", false),
    Promise("Send us your location or lists", "We don't have a server", false),
    Promise("Save your lists on your phone", null, true),
)

private data class Connection(val to: String, val why: String, val sees: String)

private val connections = listOf(
    Connection(
        "GitHub",
        "Downloads the shops near you, and new versions of the app.",
        "Sees: which part of the country you're in",
    ),
    Connection(
        "OpenStreetMap",
        "Downloads the map at the top of your lists.",
        "Sees: which streets are on your map",
    ),
    Connection(
        "Google",
        "Runs the alerts, and backs up your lists if Android backup is on.",
        "Sees: your backup, and location if it's on for Google",
    ),
)

@Composable
fun PrivacyPage(model: ListsViewModel) {
    val uri = LocalUriHandler.current
    Page("Privacy promise", onBack = { model.page = Page.SETTINGS }) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            Text("Does Passing", Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text("Answer", fontWeight = FontWeight.Medium, fontSize = 14.sp)
        }
        promises.forEach { promise ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(promise.does)
                    promise.note?.let {
                        Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Icon(
                    painterResource(if (promise.yes) R.drawable.ic_check else R.drawable.ic_close),
                    contentDescription = if (promise.yes) "Yes" else "No",
                    modifier = Modifier.padding(horizontal = 12.dp),
                    tint = if (promise.yes) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
        Heading("Who it connects to")
        Text(
            "They all see your IP address, like any website you visit.",
            Modifier.padding(horizontal = 24.dp),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        connections.forEach { connection ->
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp)) {
                Text(connection.to, fontSize = 17.sp)
                Text(connection.why, fontSize = 14.sp)
                Text(connection.sees, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(
            onClick = { uri.openUri("https://github.com/aaronburt/passing") },
            Modifier.padding(12.dp),
        ) { Text("The code is public, so you can check") }
    }
}
