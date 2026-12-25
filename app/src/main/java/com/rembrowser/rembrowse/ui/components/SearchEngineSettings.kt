package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.CustomSearchEngines

/** One of the user's own engines in the list of choices, with buttons to change and remove it. */
@Composable
internal fun CustomSearchEngineRow(
    engine: CustomSearchEngine,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    place: RowPlace
) {
    RadioRow(
        title = engine.name,
        // The site, which says where searches go without the length of the whole address
        description = engine.template.substringAfter("://").substringBefore('/').substringBefore('?'),
        selected = selected,
        onClick = onSelect,
        testTag = "search_engine_${engine.id}",
        place = place,
        trailing = {
            Row {
                RemIconButton(
                    icon = Icons.Outlined.Edit,
                    label = "Edit ${engine.name}",
                    onClick = onEdit,
                    modifier = Modifier.testTag("search_engine_edit_${engine.id}")
                )
                RemIconButton(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Remove ${engine.name}",
                    onClick = onRemove,
                    modifier = Modifier.testTag("search_engine_remove_${engine.id}")
                )
            }
        }
    )
}

@Composable
internal fun AddSearchEngineButton(onClick: () -> Unit) {
    RemOutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("search_engine_add")
    ) {
        Text("Add search engine")
    }
}

/** The name and address of an engine, new (no id yet) or being changed, checked when saved. */
@Composable
internal fun SearchEngineDialog(
    engine: CustomSearchEngine,
    onSave: (name: String, address: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(engine.name) }
    var address by remember { mutableStateOf(engine.template) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var addressError by remember { mutableStateOf<String?>(null) }
    val save = {
        nameError = CustomSearchEngines.nameProblem(name)
        addressError = CustomSearchEngines.addressProblem(address)
        if (nameError == null && addressError == null) onSave(name, address)
    }
    RemDialog(
        title = if (engine.id.isEmpty()) "Add search engine" else "Edit search engine",
        onDismiss = onDismiss,
        maxWidth = 480.dp,
        testTag = "search_engine_dialog"
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(CustomSearchEngines.MAX_NAME)
                    nameError = null
                },
                label = { Text("Name") },
                singleLine = true,
                isError = nameError != null,
                supportingText = nameError?.let { { Problem(it) } },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { nameError?.let { error(it) } }
                    .testTag("search_engine_name")
            )
            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it
                    addressError = null
                },
                label = { Text("Address") },
                placeholder = { Text("https://example.com/search?q=%s") },
                isError = addressError != null,
                supportingText = {
                    val problem = addressError
                    if (problem != null) {
                        Problem(problem)
                    } else {
                        Text("Search on the site, then copy the address and put %s in place of your words.")
                    }
                },
                maxLines = 3,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false
                ),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { addressError?.let { error(it) } }
                    .testTag("search_engine_address")
            )
            PrimaryDialogButton(
                "Save",
                onClick = save,
                modifier = Modifier
                    .align(Alignment.End)
                    .heightIn(min = 48.dp)
                    .testTag("search_engine_save")
            )
        }
    }
}

@Composable
private fun Problem(message: String) {
    Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}
