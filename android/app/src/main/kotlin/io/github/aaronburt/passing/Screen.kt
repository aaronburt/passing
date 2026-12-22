package io.github.aaronburt.passing

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Where the "add a shop" sheet was opened from: from the picker, it makes a list too. */
private enum class Adding { NO, FROM_PICKER, FROM_SETTINGS }

@Composable
fun Screen(model: ListsViewModel) {
    var picking by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(Adding.NO) }
    val context = LocalContext.current
    model.checks // read, so permissions are looked at again after an answer or a trip to Settings

    LaunchedEffect(model.undo) {
        if (model.undo != null) {
            delay(5_000)
            model.dismissUndo()
        }
    }

    if (!model.welcomed && model.lists.isEmpty() && !context.hasPreciseLocation()) {
        Welcome(model)
        return
    }

    BackHandler(enabled = model.page != Page.LISTS) {
        model.page = if (model.page == Page.SETTINGS) Page.LISTS else Page.SETTINGS
    }

    Scaffold(
        bottomBar = {
            BottomBar(model.page) { destination ->
                if (destination == null) {
                    model.page = Page.LISTS
                    picking = true
                    model.loadBrands()
                } else {
                    model.page = destination
                }
            }
        },
        snackbarHost = {
            model.undo?.let { undo ->
                Snackbar(
                    modifier = Modifier.padding(12.dp),
                    action = {
                        TextButton(
                            onClick = { model.restore(undo.id) },
                            // A plain text button's colour is unreadable on the dark bar.
                            colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                        ) { Text("Undo") }
                    },
                ) { Text(undo.text) }
            }
        },
    ) { padding ->
        // The map on the lists page goes up behind the status bar.
        val direction = LocalLayoutDirection.current
        val inner = if (model.page != Page.LISTS) {
            padding
        } else {
            PaddingValues(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                bottom = padding.calculateBottomPadding(),
            )
        }
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(padding).imePadding()) {
            when (model.page) {
                Page.LISTS -> Lists(model, padding.calculateTopPadding())
                Page.SETTINGS -> SettingsPage(model, onAddShop = { adding = Adding.FROM_SETTINGS })
                Page.DELETED -> DeletedPage(model)
                Page.PRIVACY -> PrivacyPage(model)
            }
        }
    }

    if (picking) {
        ShopPicker(
            model,
            onDismiss = { picking = false },
            onPick = { key, name ->
                model.create(key, name)
                picking = false
            },
            onAddShop = {
                picking = false
                adding = Adding.FROM_PICKER
            },
        )
    }
    if (adding != Adding.NO) {
        AddShop(model, andList = adding == Adding.FROM_PICKER, onDone = { adding = Adding.NO })
    }
}

/** Lists and Settings, with "New list" between them. A null destination means a new list. */
@Composable
private fun BottomBar(page: Page, go: (Page?) -> Unit) {
    NavigationBar {
        NavigationBarItem(
            selected = page == Page.LISTS,
            onClick = { go(Page.LISTS) },
            icon = { Icon(painterResource(R.drawable.ic_list), contentDescription = null) },
            label = { Text("Lists") },
        )
        Column(
            Modifier.weight(1f).clickable(role = Role.Button) { go(null) }.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primary) {
                Icon(
                    painterResource(R.drawable.ic_add),
                    contentDescription = null,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            Text("New list", style = MaterialTheme.typography.labelMedium)
        }
        NavigationBarItem(
            selected = page != Page.LISTS,
            onClick = { go(Page.SETTINGS) },
            icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
            label = { Text("Settings") },
        )
    }
}

@Composable
private fun Lists(model: ListsViewModel, top: Dp) {
    val state = rememberLazyListState()
    val camera = rememberMapCamera()
    val density = LocalDensity.current
    // The whole window, so the map stays put when the keyboard opens.
    val window = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val panelTop = window * 0.4f
    // No room is kept for a map that isn't coming.
    val map = LocalContext.current.hasPreciseLocation() && (model.position != null || model.problem == null)
    // The gap above the first list, less the space between rows.
    val gap = if (map) panelTop + 2.dp - top else 6.dp
    if (map) {
        val far = with(density) { (gap + 10.dp).toPx() }
        MapBackdrop(
            camera,
            model.position,
            // Furthest first, so the closest is on top.
            sortByDistance(model.lists, model.distances.orEmpty()).reversed()
                .mapNotNull { list -> model.nearest[list.brand]?.copy(name = list.name) },
            model.version,
            model.checks,
            top,
            panelTop,
            // Past the first row the map is out of sight, so it can stay where it is.
            scrolled = { if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset.toFloat() else far },
        )
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(top = top),
        state,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            val touches = if (!map) {
                Modifier
            } else {
                Modifier.movesMap(camera, model.position) { touch ->
                    // This row has moved up with the lists, and the map by half as much.
                    touch + with(density) { Offset(12.dp.toPx(), top.toPx()) } -
                        Offset(0f, state.firstVisibleItemScrollOffset / 2f)
                }
            }
            Box(Modifier.fillMaxWidth().height(gap).then(touches)) {
                if (map) {
                    MapCredit(Modifier.align(Alignment.TopEnd).padding(top = 8.dp))
                    BackToYou(camera, Modifier.align(Alignment.BottomEnd).padding(bottom = 10.dp))
                }
            }
        }
        val note = model.problem ?: "Add a list to get started".takeIf { model.lists.isEmpty() }
        if (note != null) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text(note, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp))
                }
            }
        }
        item { PermissionCard(model) }
        items(sortByDistance(model.lists, model.distances.orEmpty()), key = { it.brand }) {
            ListCard(model, it)
        }
    }
}

/** What to ask for next, if anything. One permission at a time, each with its reason. */
private fun missingPermission(context: Context): Pair<String, Array<String>>? = when {
    !context.hasPreciseLocation() ->
        "Passing needs your precise location to find nearby shops. It connects to GitHub, OpenStreetMap and " +
            "Google, and nobody else." to arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    Build.VERSION.SDK_INT >= 33 && !context.has(Manifest.permission.POST_NOTIFICATIONS) ->
        "Allow notifications to be told when you're near a shop." to
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
    !context.hasBackgroundLocation() ->
        "To alert you with the app closed, choose \"Allow all the time\"." to
            arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    else -> null
}

@Composable
private fun PermissionCard(model: ListsViewModel) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        model.welcome()
        model.locate()
    }
    model.checks // read, so this is re-checked
    val (message, permissions) = missingPermission(context) ?: return
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message)
            Button(onClick = { launcher.launch(permissions) }, Modifier.fillMaxWidth()) {
                Text(if (context.hasPreciseLocation()) "Allow" else "Allow location")
            }
            TextButton(
                onClick = {
                    model.welcome()
                    openSettings(context)
                },
                Modifier.fillMaxWidth(),
            ) { Text("Open settings") }
        }
    }
}

private fun openSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
}

@Composable
private fun Welcome(model: ListsViewModel) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 64.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Passing", fontSize = 32.sp)
            Spacer(Modifier.height(48.dp))
            Box(
                Modifier.size(96.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_bag),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text("Your list, when you're near the shop", fontSize = 32.sp, lineHeight = 38.sp)
            Text(
                "Make a list for a shop. Passing tells you when you're close to any branch.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(48.dp))
            PermissionCard(model)
        }
    }
}

@Composable
private fun ListCard(model: ListsViewModel, list: ShoppingList) {
    val distance = model.distances?.get(list.brand)
    val near = distance != null && distance <= NEAR_METRES
    val closest = near && distance == model.lists.mapNotNull { model.distances?.get(it.brand) }.minOrNull()
    val open = model.expanded == list.brand
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(if (near) 28.dp else 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (near) colors.primaryContainer else colors.surfaceContainer,
            contentColor = if (near) colors.onPrimaryContainer else colors.onSurface,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { model.expanded = if (open) null else list.brand }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(list.name, fontSize = if (near) 32.sp else 22.sp, lineHeight = if (near) 38.sp else 28.sp)
                Text(
                    when {
                        list.items.isEmpty() -> "Nothing on it yet"
                        list.toGet.isEmpty() -> "All done"
                        list.toGet.size == 1 -> "1 thing to get"
                        else -> "${list.toGet.size} things to get"
                    },
                    fontSize = 15.sp,
                )
            }
            if (near) {
                Surface(shape = CircleShape, color = colors.primary) {
                    Text(
                        if (closest) "Closest" else distanceLabel(distance),
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else if (model.distances != null) {
                Text(distanceLabel(distance), fontSize = 15.sp, color = colors.onSurfaceVariant)
            }
        }
        if (open) ListItems(model, list)
    }
}

@Composable
private fun ListItems(model: ListsViewModel, list: ShoppingList) {
    var text by rememberSaveable(list.brand) { mutableStateOf("") }
    var writing by rememberSaveable(list.brand) { mutableStateOf(false) }
    var deleting by rememberSaveable(list.brand) { mutableStateOf(false) }
    val add = {
        model.add(list.brand, text)
        text = ""
    }
    Surface(
        Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(bottom = 4.dp)) {
            list.items.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f)
                            .toggleable(item.done, role = Role.Checkbox) { model.toggle(list.brand, item.id) }
                            .padding(start = 14.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = item.done, onCheckedChange = null)
                        Text(
                            item.text,
                            Modifier.padding(start = 14.dp),
                            fontSize = 18.sp,
                            color = if (item.done) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            textDecoration = if (item.done) TextDecoration.LineThrough else null,
                        )
                    }
                    IconButton(onClick = { model.remove(list.brand, item) }) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = "Remove ${item.text}",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
            }
            if (writing) {
                NewItem(
                    list.name,
                    text,
                    onChange = { text = it },
                    // Done on an empty row means you've finished.
                    onDone = { if (text.isBlank()) writing = false else add() },
                    onLeave = { if (text.isBlank()) writing = false },
                )
                HorizontalDivider()
            }
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        add()
                        writing = true
                    },
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(20.dp))
                    Text("Add", Modifier.padding(start = 12.dp), fontSize = 16.sp)
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { deleting = true },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) { Text("Delete list") }
            }
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete ${list.name} list?") },
            text = { Text("You can get it back from Recently deleted for 24 hours.") },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        deleting = false
                        model.delete(list.brand)
                    },
                ) { Text("Delete list") }
            },
        )
    }
}

/** An empty row to type the next thing into, lined up with the ones above. */
@Composable
private fun NewItem(
    listName: String,
    text: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    onLeave: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.padding(start = 14.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = false, onCheckedChange = null, enabled = false)
        BasicTextField(
            value = text,
            onValueChange = onChange,
            modifier = Modifier.weight(1f)
                .focusRequester(focus)
                .onFocusChanged {
                    if (focused && !it.isFocused) onLeave()
                    focused = it.isFocused
                }
                .semantics { contentDescription = "Add something to $listName" }
                .padding(start = 14.dp, top = 14.dp, bottom = 14.dp),
            textStyle = LocalTextStyle.current.copy(
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            singleLine = true,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
        )
    }
}
