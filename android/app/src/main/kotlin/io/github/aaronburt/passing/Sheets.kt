package io.github.aaronburt.passing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private data class Choice(val key: String, val name: String, val yours: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopPicker(
    model: ListsViewModel,
    onDismiss: () -> Unit,
    onPick: (key: String, name: String) -> Unit,
    onAddShop: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val taken = model.lists.map { it.brand }.toSet()
    // Your own first. brands.json is ordered by number of shops, so the big chains come next.
    val matches = (model.myShops.map { Choice(it.key, it.name, true) } + model.brands.map { Choice(it.key, it.name, false) })
        .filter { it.key !in taken && it.name.contains(query.trim(), ignoreCase = true) }
        .take(50)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxHeight(0.9f).padding(horizontal = 24.dp).imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Which shop?", Modifier.weight(1f), fontSize = 28.sp)
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
            Text(
                "A list works at every branch of the chain.",
                Modifier.padding(bottom = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search") },
                singleLine = true,
                shape = CircleShape,
            )
            LazyColumn(Modifier.weight(1f)) {
                items(matches, key = { it.key }) { shop ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(shop.key, shop.name) }.padding(vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(shop.name, Modifier.weight(1f), fontSize = 18.sp)
                        if (shop.yours) {
                            Text("Added by you", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
                item {
                    when {
                        model.brandsFailed -> TextButton(onClick = model::loadBrands) {
                            Text("Couldn't download the shops. Try again")
                        }
                        model.brands.isEmpty() -> Text("Downloading shops", Modifier.padding(vertical = 16.dp))
                        matches.isEmpty() -> Text(
                            "No shop by that name. Check the spelling or try part of it.",
                            Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
            }
            TextButton(onClick = onAddShop, Modifier.padding(vertical = 8.dp)) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(20.dp))
                Text("Shop not listed? Add it", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddShop(model: ListsViewModel, andList: Boolean, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val spot = model.here
    val close = {
        model.forgetHere()
        onDone()
    }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Add a shop", fontSize = 28.sp)
            Text(
                "For a shop that isn't listed. Stand at the shop, then use your location.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Shop name") },
                singleLine = true,
            )
            OutlinedButton(
                onClick = model::findHere,
                modifier = Modifier.fillMaxWidth(),
                enabled = !model.finding && context.hasPreciseLocation(),
            ) {
                Icon(painterResource(R.drawable.ic_place), contentDescription = null, Modifier.size(20.dp))
                Text(
                    when {
                        model.finding -> "Finding you"
                        spot != null -> "Location saved"
                        else -> "Use my current location"
                    },
                    Modifier.padding(start = 8.dp),
                )
            }
            val hint = when {
                !context.hasPreciseLocation() -> "Allow precise location for Passing first."
                model.findFailed -> "Couldn't find where you are. Try again."
                spot != null && spot.hasAccuracy() -> "Accurate to about ${spot.accuracy.roundToInt()} m"
                else -> null
            }
            if (hint != null) Text(hint, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = close) { Text("Cancel") }
                Button(
                    onClick = {
                        model.addShop(name, andList)
                        onDone()
                    },
                    enabled = name.isNotBlank() && spot != null,
                ) { Text("Save shop") }
            }
        }
    }
}
