package com.giftkapokola.pulsemusic

import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun clock(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/** Lists songs that are on the phone more than once and lets you delete the extra copies. */
@Composable
fun DuplicatesPage(vm: PlayerVM, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var groups by remember { mutableStateOf<List<DupGroup>?>(null) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirm by remember { mutableStateOf(false) }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) vm.afterDelete()
    }

    // search again whenever the library changes (for example after deleting)
    LaunchedEffect(vm.songs) {
        groups = null
        val found = withContext(Dispatchers.Default) { DuplicateFinder.find(ctx, vm.songs) }
        groups = found
        selected = found.flatMap { g -> g.files.filter { it.song.id != g.keepId }.map { it.song.id } }.toSet()
    }

    fun toggle(g: DupGroup, id: Long) {
        if (id in selected) {
            selected = selected - id
        } else {
            val stillKept = g.files.count { it.song.id !in selected && it.song.id != id }
            if (stillKept >= 1) selected = selected + id
            else Toast.makeText(ctx, "Keep at least one copy of each song", Toast.LENGTH_SHORT).show()
        }
    }

    PageFrame(vm, "Duplicate finder", onBack) {
        val g = groups
        if (g == null) {
            PageCard { Text("Looking for duplicates...", color = Color.Gray, modifier = Modifier.padding(vertical = 16.dp)) }
            return@PageFrame
        }
        if (g.isEmpty()) {
            PageCard {
                Text("No duplicates found", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 14.dp))
                Text(
                    "Songs count as duplicates when the title and artist match and the length is within 3 seconds.",
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
                )
            }
            return@PageFrame
        }

        val bytes = g.sumOf { grp -> grp.files.filter { it.song.id in selected }.sumOf { it.sizeBytes } }
        PageCard {
            Text(
                "${g.size} songs have more than one copy",
                color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 12.dp)
            )
            Text(
                "Pulse suggests keeping the best quality copy of each song. Check the copies you want to delete.",
                color = Color.Gray, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    selected = g.flatMap { grp -> grp.files.filter { it.song.id != grp.keepId }.map { it.song.id } }.toSet()
                }) { Text("Suggested") }
                OutlinedButton(onClick = { selected = emptySet() }) { Text("Clear") }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { confirm = true },
                enabled = selected.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (selected.isEmpty()) "Nothing selected"
                    else "Delete ${selected.size} copies (" + Formatter.formatShortFileSize(ctx, bytes) + ")"
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        for (grp in g) {
            Spacer(Modifier.height(12.dp))
            PageCard {
                Text(grp.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                Text(grp.artist, color = Color.Gray, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                for (f in grp.files) {
                    val s = f.song
                    val parts = ArrayList<String>()
                    s.fileName.substringAfterLast('.', "").uppercase().takeIf { it.isNotEmpty() }?.let { parts.add(it) }
                    if (f.bitrateKbps > 0) parts.add("${f.bitrateKbps} kbps")
                    if (f.sizeBytes > 0) parts.add(Formatter.formatShortFileSize(ctx, f.sizeBytes))
                    parts.add(clock(s.durationMs))
                    Row(
                        Modifier.fillMaxWidth().clickable { toggle(grp, s.id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = s.id in selected,
                            onCheckedChange = { toggle(grp, s.id) },
                            colors = CheckboxDefaults.colors(checkedColor = PulsePink, checkmarkColor = Color.White)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(parts.joinToString("  ·  "), color = Color.White, fontSize = 14.sp)
                            Text(
                                (if (s.folder.isNotEmpty()) s.folder else "") + s.fileName,
                                color = Color.Gray, fontSize = 12.sp, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        if (s.id == grp.keepId) Text("Suggested keep", color = PulsePink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirm) {
        val chosen = (groups ?: emptyList()).flatMap { it.files }.filter { it.song.id in selected }.map { it.song }
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete ${chosen.size} copies?") },
            text = {
                Text(
                    "The files are removed from your phone. On Android 11 and newer they go to the phone's trash first, where Android keeps them for about 30 days. " +
                        "Playlists and favorites keep working through the copy you keep."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    if (chosen.isNotEmpty()) vm.trashRequest(chosen)?.let { deleteLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                }) { Text("Delete", color = PulsePink) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}
