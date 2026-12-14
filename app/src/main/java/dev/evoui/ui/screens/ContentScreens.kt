package dev.evoui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.evoui.data.db.NoteEntity
import dev.evoui.evolution.phenotype.UiPhenotype
import dev.evoui.ui.EvoViewModel
import dev.evoui.ui.components.EvoCard
import dev.evoui.ui.components.SectionHeader
import dev.evoui.ui.theme.LocalEvoSpacing

@Composable
fun NotesScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    var editing by remember { mutableStateOf<NoteEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val filtered = notes.filter {
        query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true)
    }

    Column(Modifier.fillMaxSize().padding(spacing.m)) {
        SectionHeader("Notes", "${notes.size} saved locally · never uploaded")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Search notes") },
            singleLine = true,
        )
        Spacer(Modifier.height(spacing.s))
        FilledTonalButton(onClick = { creating = true }) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(spacing.xs))
            Text("New note")
        }
        Spacer(Modifier.height(spacing.m))

        if (filtered.isEmpty()) {
            Text("No notes yet.", style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(spacing.s)) {
                items(filtered, key = { it.id }) { note ->
                    EvoCard(phenotype) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(note.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                if (note.body.isNotBlank()) {
                                    Text(
                                        note.body,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 4,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(onClick = { editing = note }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit note")
                            }
                            IconButton(onClick = { viewModel.deleteNote(note.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete note")
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NoteDialog(
            title = "",
            body = "",
            heading = "New note",
            onDismiss = { creating = false },
            onConfirm = { title, body ->
                viewModel.addNote(title, body)
                creating = false
            },
        )
    }
    editing?.let { note ->
        NoteDialog(
            title = note.title,
            body = note.body,
            heading = "Edit note",
            onDismiss = { editing = null },
            onConfirm = { title, body ->
                viewModel.updateNote(note.id, title, body)
                editing = null
            },
        )
    }
}

@Composable
private fun NoteDialog(
    title: String,
    body: String,
    heading: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var titleState by remember { mutableStateOf(title) }
    var bodyState by remember { mutableStateOf(body) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = titleState,
                    onValueChange = { titleState = it },
                    label = { Text("Title") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = bodyState,
                    onValueChange = { bodyState = it },
                    label = { Text("Body") },
                    minLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(titleState, bodyState) }, enabled = titleState.isNotBlank() || bodyState.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TasksScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val spacing = LocalEvoSpacing.current
    var draft by remember { mutableStateOf("") }
    val done = tasks.count { it.done }

    Column(Modifier.fillMaxSize().padding(spacing.m)) {
        SectionHeader("Tasks", if (tasks.isEmpty()) "A tiny checklist" else "$done of ${tasks.size} complete")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                label = { Text("Add a task") },
                singleLine = true,
            )
            Spacer(Modifier.size(spacing.s))
            Button(
                onClick = {
                    viewModel.addTask(draft)
                    draft = ""
                },
                enabled = draft.isNotBlank(),
            ) { Text("Add") }
        }
        Spacer(Modifier.height(spacing.m))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            items(tasks, key = { it.id }) { task ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = task.done, onCheckedChange = { viewModel.toggleTask(task.id, it) })
                    Text(
                        task.title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(onClick = { viewModel.deleteTask(task.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete task")
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun FocusScreen(viewModel: EvoViewModel, phenotype: UiPhenotype) {
    val spacing = LocalEvoSpacing.current
    val presets = listOf(5, 15, 25, 45)

    Column(Modifier.fillMaxSize().padding(spacing.m), verticalArrangement = Arrangement.spacedBy(spacing.m)) {
        SectionHeader("Focus", "A local timer. No account, no sync, no tracking.")
        EvoCard(phenotype) {
            Text(
                formatSeconds(viewModel.focusRemainingSeconds),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                if (viewModel.focusRunning) "Running" else "Paused",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(spacing.m))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
                Button(onClick = { viewModel.toggleFocus() }) {
                    Text(if (viewModel.focusRunning) "Pause" else "Start")
                }
                TextButton(onClick = { viewModel.stopFocus() }) { Text("Stop") }
            }
        }
        Text("Session length", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s)) {
            presets.forEach { minutes ->
                FilterChip(
                    selected = viewModel.focusMinutes == minutes,
                    onClick = { viewModel.chooseFocusMinutes(minutes) },
                    label = { Text("$minutes min") },
                )
            }
        }
    }
}