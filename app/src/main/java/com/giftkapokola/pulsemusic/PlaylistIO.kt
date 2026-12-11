package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One line of a playlist file: where the file was, plus the title/artist the file says (if it does). */
class ImportEntry(val path: String, val title: String, val artist: String)

class ImportResult(val name: String, val created: String, val total: Int, val matched: Int, val missing: List<String>)

object PlaylistIO {

    // ---- reading -------------------------------------------------------------------------------

    /** Reads M3U / M3U8 and PLS text. Web addresses are skipped (this app plays files on the phone). */
    fun parse(textIn: String): List<ImportEntry> {
        val text = textIn.removePrefix("\uFEFF")
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        return if (lines.first().equals("[playlist]", ignoreCase = true)) parsePls(lines) else parseM3u(lines)
    }

    private fun parseM3u(lines: List<String>): List<ImportEntry> {
        val out = ArrayList<ImportEntry>()
        var title = ""
        var artist = ""
        for (l in lines) {
            if (l.startsWith("#EXTINF", ignoreCase = true)) {
                val info = l.substringAfter(',', "").trim()
                val parts = info.split(" - ", limit = 2)
                if (parts.size == 2) { artist = parts[0].trim(); title = parts[1].trim() } else { artist = ""; title = info }
            } else if (!l.startsWith("#")) {
                if (!l.contains("://") || l.startsWith("file://", ignoreCase = true)) {
                    out.add(ImportEntry(l.removePrefix("file://"), title, artist))
                }
                title = ""; artist = ""
            }
        }
        return out
    }

    private fun parsePls(lines: List<String>): List<ImportEntry> {
        val files = HashMap<Int, String>()
        val titles = HashMap<Int, String>()
        for (l in lines) {
            val eq = l.indexOf('=')
            if (eq < 0) continue
            val k = l.substring(0, eq).trim().lowercase()
            val v = l.substring(eq + 1).trim()
            if (k.startsWith("file")) k.removePrefix("file").toIntOrNull()?.let { files[it] = v }
            else if (k.startsWith("title")) k.removePrefix("title").toIntOrNull()?.let { titles[it] = v }
        }
        return files.keys.sorted().mapNotNull { i ->
            val f = files[i] ?: return@mapNotNull null
            if (f.contains("://") && !f.startsWith("file://", true)) return@mapNotNull null
            val t = titles[i].orEmpty()
            val parts = t.split(" - ", limit = 2)
            if (parts.size == 2) ImportEntry(f.removePrefix("file://"), parts[1].trim(), parts[0].trim()) else ImportEntry(f.removePrefix("file://"), t, "")
        }
    }

    // ---- matching ------------------------------------------------------------------------------

    private fun norm(s: String): String = buildString {
        for (c in s.lowercase()) if (c.isLetterOrDigit()) append(c)
    }

    private fun baseName(path: String): String =
        path.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.', path.replace('\\', '/').substringAfterLast('/'))

    private fun parentName(path: String): String {
        val p = path.replace('\\', '/').trimEnd('/')
        val dir = p.substringBeforeLast('/', "")
        return dir.substringAfterLast('/')
    }

    /** "03 - Song" or "03. Song" becomes "Song". */
    private fun stripTrackNo(s: String): String = s.replace(Regex("^\\s*\\d{1,3}\\s*[-._)]*\\s+"), "")

    /** Finds the library song for each entry: by file name first, then by title and artist. */
    fun match(entries: List<ImportEntry>, songs: List<Song>): Pair<List<Song>, List<String>> {
        val byFile = HashMap<String, MutableList<Song>>()
        val byCombo = HashMap<String, MutableList<Song>>()
        val byTitle = HashMap<String, MutableList<Song>>()
        for (s in songs) {
            if (s.fileName.isNotEmpty()) byFile.getOrPut(norm(s.fileName.substringBeforeLast('.'))) { ArrayList() }.add(s)
            byCombo.getOrPut(norm(s.title) + "|" + norm(s.artist)) { ArrayList() }.add(s)
            byTitle.getOrPut(norm(s.title)) { ArrayList() }.add(s)
        }
        val found = ArrayList<Song>()
        val missing = ArrayList<String>()
        for (e in entries) {
            val base = baseName(e.path)
            var hit: Song? = null
            // 1. same file name (the folder name breaks a tie)
            val files = byFile[norm(base)]
            if (files != null) {
                val parent = norm(parentName(e.path))
                hit = files.firstOrNull { parent.isNotEmpty() && norm(it.folder).contains(parent) } ?: files.first()
            }
            // 2. title + artist from the playlist file
            if (hit == null && e.title.isNotEmpty()) {
                hit = byCombo[norm(e.title) + "|" + norm(e.artist)]?.first()
                if (hit == null && e.artist.isEmpty()) byTitle[norm(e.title)]?.let { if (it.size == 1) hit = it.first() }
            }
            // 3. "Artist - Title" or "Title" taken from the file name
            if (hit == null) {
                val clean = stripTrackNo(base)
                val parts = clean.split(" - ", limit = 2)
                if (parts.size == 2) hit = byCombo[norm(parts[1]) + "|" + norm(parts[0])]?.first()
                if (hit == null) byTitle[norm(clean)]?.let { if (it.size == 1) hit = it.first() }
                if (hit == null && parts.size == 2) byTitle[norm(parts[1])]?.let { if (it.size == 1) hit = it.first() }
            }
            val h = hit
            if (h != null) found.add(h) else missing.add(e.title.ifEmpty { base })
        }
        return found to missing
    }

    // ---- writing -------------------------------------------------------------------------------

    fun toM3u(list: List<Song>): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (s in list) {
            sb.append("#EXTINF:").append(s.durationMs / 1000).append(',').append(s.artist).append(" - ").append(s.title).append('\n')
            sb.append(if (s.fileName.isNotEmpty()) s.folder + s.fileName else s.title).append('\n')
        }
        return sb.toString()
    }
}

// ---- screens -----------------------------------------------------------------------------------------------

/** Buttons above the playlist list: new playlist, import from a file, new rule playlist. */
@Composable
fun PlaylistActions(vm: PlayerVM, onNew: () -> Unit) {
    val ctx = LocalContext.current
    var result by remember { mutableStateOf<ImportResult?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
                val name = try {
                    ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                } catch (t: Throwable) { null } ?: "Imported playlist"
                val entries = PlaylistIO.parse(text)
                if (entries.isEmpty()) {
                    Toast.makeText(ctx, "No songs found in that file.", Toast.LENGTH_LONG).show()
                } else {
                    val (found, missing) = PlaylistIO.match(entries, vm.songs)
                    val title = name.substringBeforeLast('.', name)
                    if (found.isEmpty()) {
                        result = ImportResult(title, "", entries.size, 0, missing)
                    } else {
                        val made = vm.createPlaylistFrom(title, found)
                        result = ImportResult(title, made, entries.size, found.distinctBy { it.id }.size, missing)
                    }
                }
            } catch (t: Throwable) {
                Toast.makeText(ctx, "Could not read that file.", Toast.LENGTH_LONG).show()
            }
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(onClick = onNew) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.t_new_playlist))
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/x-scpls", "text/plain", "*/*")) }) {
            Icon(Icons.Filled.FileDownload, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.t_import_word))
        }
        OutlinedButton(onClick = { RuleEditorHost.create() }) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.t_rule_playlist))
        }
    }
    val r = result
    if (r != null) {
        AlertDialog(
            onDismissRequest = { result = null },
            title = { Text(if (r.matched == 0) "Nothing matched" else "Playlist imported") },
            text = {
                Column {
                    if (r.matched == 0) {
                        Text("None of the ${r.total} songs in \"${r.name}\" were found on this phone.")
                    } else {
                        Text("Added ${r.matched} of ${r.total} songs to \"${r.created}\".")
                    }
                    if (r.missing.isNotEmpty()) {
                        Spacer(Modifier.padding(top = 8.dp))
                        Text("Not found:", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        r.missing.take(6).forEach { Text("\u2022 $it", fontSize = 13.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (r.missing.size > 6) Text("and ${r.missing.size - 6} more", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { result = null }) { Text(stringResource(R.string.t_ok)) } }
        )
    }
}

/** Header button of a playlist page: saves the playlist as an .m3u8 file other players can open. */
@Composable
fun PlaylistExportButton(list: List<Song>, name: String) {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(PlaylistIO.toM3u(list).toByteArray(Charsets.UTF_8)) }
                Toast.makeText(ctx, "Playlist saved.", Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                Toast.makeText(ctx, "Could not save the playlist.", Toast.LENGTH_LONG).show()
            }
        }
    }
    IconButton(onClick = { launcher.launch(name.replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".m3u8") }, enabled = list.isNotEmpty()) {
        Icon(Icons.Filled.Share, "Export as M3U", tint = Color.White)
    }
}
