package io.github.aaronburt.passing

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Navy = Color(0xFF17204F)
private val Yellow = Color(0xFFFFD83D)
private val Near = Color(0xFFE5402A)

@Composable
fun PassingTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Yellow, onPrimary = Navy, background = Color(0xFF0F1633),
            surface = Color(0xFF0F1633), surfaceVariant = Color(0xFF1D2650),
        )
    } else {
        lightColorScheme(
            primary = Navy, onPrimary = Color.White, background = Color.White,
            surface = Color.White, surfaceVariant = Color(0xFFEEF0FA), onSurface = Navy,
            onBackground = Navy, onSurfaceVariant = Navy,
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun Screen(model: ListsViewModel) {
    var picking by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(model.removed) {
        if (model.removed != null) {
            delay(5_000)
            model.dismissUndo()
        }
    }

    Scaffold(
        snackbarHost = {
            model.removed?.let { (_, item) ->
                Snackbar(
                    modifier = Modifier.padding(12.dp),
                    action = { TextButton(onClick = model::undo) { Text("Undo") } },
                ) { Text("Removed ${item.text}") }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Passing", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                        Text(model.status, fontSize = 14.sp)
                    }
                    Button(onClick = { picking = true; model.loadBrands() }) { Text("New list") }
                }
            }
            item { PermissionPrompt(model) }
            items(sortByDistance(model.lists, model.distances.orEmpty()), key = { it.brand }) {
                ListCard(model, it)
            }
            item { Attribution() }
        }
    }

    if (picking) {
        ShopPicker(model, onDismiss = { picking = false }) {
            model.create(it)
            picking = false
        }
    }
}

/** Asks for one permission at a time, each with its reason. */
@Composable
private fun PermissionPrompt(model: ListsViewModel) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.locate()
    }
    model.checks // read, so this is re-checked after an answer or a trip to Settings

    val (message, permissions) = when {
        !context.hasPreciseLocation() ->
            "Passing needs your precise location to find nearby shops." to arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            )
        Build.VERSION.SDK_INT >= 33 && !context.has(Manifest.permission.POST_NOTIFICATIONS) ->
            "Allow notifications to be told when you're near a shop." to
                arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        !context.hasBackgroundLocation() ->
            "To alert you with the app closed, choose \"Allow all the time\". Your location stays on your phone." to
                arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        else -> return
    }
    Card {
        Column(Modifier.padding(16.dp)) {
            Text(message)
            Row {
                TextButton(onClick = { launcher.launch(permissions) }) { Text("Allow") }
                TextButton(onClick = { openSettings(context) }) { Text("Open settings") }
            }
        }
    }
}

private fun openSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
}

@Composable
private fun ListCard(model: ListsViewModel, list: ShoppingList) {
    val distance = model.distances?.get(list.brand)
    val near = distance != null && distance <= NEAR_METRES
    val open = model.expanded == list.brand
    Card(
        colors = if (near) {
            CardDefaults.cardColors(containerColor = Near, contentColor = Color.White)
        } else {
            CardDefaults.cardColors()
        },
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { model.expanded = if (open) null else list.brand }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(list.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        list.items.isEmpty() -> "Nothing on it yet"
                        list.toGet.isEmpty() -> "All done"
                        list.toGet.size == 1 -> "1 thing to get"
                        else -> "${list.toGet.size} things to get"
                    },
                    fontSize = 14.sp,
                )
            }
            if (model.distances != null) Text(distanceLabel(distance), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        if (open) ListItems(model, list)
    }
}

@Composable
private fun ListItems(model: ListsViewModel, list: ShoppingList) {
    var text by rememberSaveable(list.brand) { mutableStateOf("") }
    val add = {
        model.add(list.brand, text)
        text = ""
    }
    val color = LocalContentColor.current
    Column(Modifier.padding(start = 6.dp, end = 10.dp, bottom = 10.dp)) {
        list.items.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = item.done,
                    onCheckedChange = { model.toggle(list.brand, item.id) },
                    colors = CheckboxDefaults.colors(
                        checkedColor = color, uncheckedColor = color,
                        checkmarkColor = MaterialTheme.colorScheme.surfaceVariant.takeIf { color != Color.White } ?: Near,
                    ),
                )
                Text(
                    item.text,
                    Modifier.weight(1f),
                    textDecoration = if (item.done) TextDecoration.LineThrough else null,
                )
                TextButton(onClick = { model.remove(list.brand, item) }) { Text("Remove", color = color) }
            }
        }
        Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Add something") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = color, unfocusedTextColor = color, cursorColor = color,
                    focusedBorderColor = color, unfocusedBorderColor = color,
                    focusedPlaceholderColor = color, unfocusedPlaceholderColor = color,
                ),
            )
            TextButton(onClick = add) { Text("Add", color = color) }
        }
        TextButton(onClick = { model.delete(list.brand) }) { Text("Delete list", color = color) }
    }
}

@Composable
private fun ShopPicker(model: ListsViewModel, onDismiss: () -> Unit, onPick: (Brand) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val taken = model.lists.map { it.brand }.toSet()
    // brands.json is ordered by number of shops, so the big chains come first.
    val matches = model.brands
        .filter { it.key !in taken && it.name.contains(query.trim(), ignoreCase = true) }
        .take(50)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Which shop?") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search") }, singleLine = true)
                when {
                    model.brandsFailed -> TextButton(onClick = model::loadBrands) {
                        Text("Couldn't download the shops. Try again")
                    }
                    model.brands.isEmpty() -> Text("Downloading shops", Modifier.padding(top = 12.dp))
                    else -> LazyColumn(Modifier.height(320.dp)) {
                        items(matches, key = { it.key }) {
                            Text(it.name, Modifier.fillMaxWidth().clickable { onPick(it) }.padding(vertical = 14.dp))
                        }
                    }
                }
            }
        },
    )
}

/** The data licence asks for this credit. */
@Composable
private fun Attribution() {
    val uri = LocalUriHandler.current
    Text(
        "Shop data © OpenStreetMap contributors",
        Modifier.clickable { uri.openUri("https://www.openstreetmap.org/copyright") }.padding(vertical = 12.dp),
        fontSize = 13.sp,
    )
}
