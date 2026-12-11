package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** One condition, e.g. artist contains "queen" or plays more than 5. */
data class SmartRule(val field: String, val op: String, val value: String)

/**
 * A playlist that fills itself from rules. [matchAll] = every rule must match, otherwise any one is enough.
 * [sort]: random (changes daily), newest, plays, title, artist. [limit]: 0 = no limit.
 */
data class RulePlaylist(
    val name: String,
    val matchAll: Boolean = true,
    val rules: List<SmartRule> = emptyList(),
    val sort: String = "title",
    val limit: Int = 0
)

class RuleStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("pulse_rule_playlists", Context.MODE_PRIVATE)

    fun load(): List<RulePlaylist> = try {
        val arr = JSONArray(sp.getString("all", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val ra = o.optJSONArray("rules") ?: JSONArray()
            RulePlaylist(
                name = o.getString("name"),
                matchAll = o.optBoolean("all", true),
                rules = (0 until ra.length()).map { j ->
                    val r = ra.getJSONObject(j)
                    SmartRule(r.optString("f"), r.optString("o"), r.optString("v"))
                },
                sort = o.optString("sort", "title"),
                limit = o.optInt("limit", 0)
            )
        }
    } catch (t: Throwable) { emptyList() }

    fun save(all: List<RulePlaylist>) {
        val arr = JSONArray()
        for (p in all) {
            val o = JSONObject().put("name", p.name).put("all", p.matchAll).put("sort", p.sort).put("limit", p.limit)
            val ra = JSONArray()
            for (r in p.rules) ra.put(JSONObject().put("f", r.field).put("o", r.op).put("v", r.value))
            o.put("rules", ra)
            arr.put(o)
        }
        sp.edit().putString("all", arr.toString()).apply()
    }
}

object SmartRules {
    // field codes and their labels
    val fields = listOf("title", "artist", "album", "folder", "genre", "duration", "plays", "added", "favorite", "lyrics")

    fun fieldLabel(f: String) = when (f) {
        "title" -> "Title"
        "artist" -> "Artist"
        "album" -> "Album"
        "folder" -> "Folder"
        "genre" -> "Genre"
        "duration" -> "Length (minutes)"
        "plays" -> "Play count"
        "added" -> "Added (days ago)"
        "favorite" -> "Favorite"
        "lyrics" -> "Has lyrics"
        else -> f
    }

    /** 0 = text, 1 = number, 2 = yes / no */
    fun kind(f: String) = when (f) {
        "duration", "plays", "added" -> 1
        "favorite", "lyrics" -> 2
        else -> 0
    }

    fun ops(f: String): List<Pair<String, String>> = when (f) {
        "duration", "plays" -> listOf("gt" to "is more than", "lt" to "is less than", "eq" to "is exactly")
        "added" -> listOf("within" to "in the last", "older" to "more than")
        "favorite", "lyrics" -> listOf("is" to "is")
        else -> listOf("contains" to "contains", "is" to "is", "not_contains" to "does not contain", "starts" to "starts with")
    }

    fun opLabel(f: String, op: String) = ops(f).firstOrNull { it.first == op }?.second ?: ops(f).first().second

    fun defaultRule(f: String): SmartRule = SmartRule(f, ops(f).first().first, if (kind(f) == 2) "yes" else "")

    val sorts = listOf("title" to "Title A-Z", "artist" to "Artist A-Z", "newest" to "Newest first", "plays" to "Most played", "random" to "Random (changes daily)")
    val limits = listOf(0 to "No limit", 25 to "25", 50 to "50", 100 to "100", 200 to "200")

    private fun genresOf(): Map<Long, List<String>> {
        val m = HashMap<Long, MutableList<String>>()
        for (g in GenreCache.list) for (s in g.songs) m.getOrPut(s.id) { ArrayList() }.add(g.name.lowercase())
        return m
    }

    private fun text(have: String, op: String, want: String): Boolean {
        val h = have.lowercase().trim()
        val w = want.lowercase().trim()
        return when (op) {
            "is" -> h == w
            "not_contains" -> !h.contains(w)
            "starts" -> h.startsWith(w)
            else -> h.contains(w)
        }
    }

    private fun match(vm: PlayerVM, s: Song, r: SmartRule, genres: Map<Long, List<String>>, nowSec: Long): Boolean {
        val v = r.value.trim()
        return when (SmartRules.kind(r.field)) {
            2 -> {
                val want = v.equals("yes", true)
                val have = if (r.field == "favorite") vm.isFavorite(s) else s.key in vm.lyricKeys
                have == want
            }
            1 -> {
                val num = v.replace(',', '.').toDoubleOrNull() ?: return true // an empty rule is ignored
                when (r.field) {
                    "duration" -> cmp(s.durationMs / 60000.0, r.op, num)
                    "plays" -> cmp((vm.playCounts[s.key] ?: 0).toDouble(), r.op, num)
                    else -> {
                        val days = (nowSec - s.dateAdded) / 86400.0
                        if (r.op == "older") days > num else days <= num
                    }
                }
            }
            else -> {
                if (v.isEmpty()) return true
                when (r.field) {
                    "title" -> text(s.title, r.op, v)
                    "artist" -> text(s.artist, r.op, v)
                    "album" -> text(s.album, r.op, v)
                    "folder" -> text(s.folder, r.op, v)
                    else -> {
                        val gs = genres[s.id] ?: emptyList()
                        if (r.op == "not_contains") gs.none { text(it, "contains", v) } else gs.any { text(it, r.op, v) }
                    }
                }
            }
        }
    }

    private fun cmp(have: Double, op: String, want: Double) = when (op) {
        "lt" -> have < want
        "eq" -> kotlin.math.abs(have - want) < 0.5
        else -> have > want
    }

    /** The songs that match right now (Genre rules need the genres to be loaded: opening the Playlists tab does that). */
    fun songs(vm: PlayerVM, p: RulePlaylist): List<Song> {
        val genres = if (p.rules.any { it.field == "genre" }) genresOf() else emptyMap()
        val nowSec = System.currentTimeMillis() / 1000
        val active = p.rules
        val hit = vm.songs.filter { s ->
            if (active.isEmpty()) true
            else if (p.matchAll) active.all { match(vm, s, it, genres, nowSec) }
            else active.any { match(vm, s, it, genres, nowSec) }
        }
        val sorted = when (p.sort) {
            "artist" -> hit.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            "newest" -> hit.sortedByDescending { it.dateAdded }
            "plays" -> hit.sortedByDescending { vm.playCounts[it.key] ?: 0 }
            "random" -> hit.shuffled(Random(System.currentTimeMillis() / 86_400_000L))
            else -> hit.sortedBy { it.title.lowercase() }
        }
        return if (p.limit > 0) sorted.take(p.limit) else sorted
    }

    fun summary(p: RulePlaylist): String {
        if (p.rules.isEmpty()) return "All songs"
        val parts = p.rules.map { r ->
            val v = if (kind(r.field) == 2) (if (r.value == "yes") "yes" else "no") else r.value.ifBlank { "..." }
            fieldLabel(r.field).substringBefore(" (").lowercase() + " " + opLabel(r.field, r.op) + " " + v
        }
        return parts.joinToString(if (p.matchAll) " and " else " or ")
    }
}

/** Which rule playlist the editor is showing (null = closed). */
object RuleEditorHost {
    var open by mutableStateOf<RulePlaylist?>(null)
    var oldName by mutableStateOf<String?>(null)

    fun create() { oldName = null; open = RulePlaylist(name = "", rules = listOf(SmartRules.defaultRule("artist"))) }
    fun edit(p: RulePlaylist?) { if (p != null) { oldName = p.name; open = p } }
    fun close() { open = null; oldName = null }
}

// ---- editor screen -----------------------------------------------------------------------------------------

@Composable
private fun PickBox(text: String, options: List<Pair<String, String>>, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(text, maxLines = 1, color = Color.White, fontSize = 13.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (code, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onPick(code) })
            }
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) PulsePink else Color.White.copy(alpha = 0.12f))
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
fun RuleEditorScreen(vm: PlayerVM, start: RulePlaylist, oldName: String?, onClose: () -> Unit) {
    var name by remember(start) { mutableStateOf(start.name) }
    var matchAll by remember(start) { mutableStateOf(start.matchAll) }
    val rules = remember(start) { mutableStateListOf<SmartRule>().apply { addAll(start.rules) } }
    var sort by remember(start) { mutableStateOf(start.sort) }
    var limit by remember(start) { mutableStateOf(start.limit) }
    var error by remember { mutableStateOf("") }
    BackHandler { onClose() }

    val draft = RulePlaylist(name.trim(), matchAll, rules.toList(), sort, limit)
    val preview = remember(draft, vm.songs, vm.playCounts, vm.favorites, vm.lyricKeys, GenreCache.list) { SmartRules.songs(vm, draft).size }

    Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(if (oldName == null) "New rule playlist" else "Edit rule playlist", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                name, { name = it; error = "" }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.t_playlist_name)) }
            )
            if (error.isNotEmpty()) Text(error, color = androidx.compose.material3.MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.t_songs_must_match), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("All rules", matchAll) { matchAll = true }
                Pill("Any rule", !matchAll) { matchAll = false }
            }
            Spacer(Modifier.height(16.dp))
            rules.forEachIndexed { i, r ->
                val kind = SmartRules.kind(r.field)
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.07f)).padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PickBox(SmartRules.fieldLabel(r.field), SmartRules.fields.map { it to SmartRules.fieldLabel(it) }, Modifier.weight(1f)) { f ->
                            if (f != r.field) rules[i] = SmartRules.defaultRule(f)
                        }
                        IconButton(onClick = { rules.removeAt(i) }) { Icon(Icons.Filled.Close, "Remove rule", tint = Color.White.copy(alpha = 0.7f)) }
                    }
                    Spacer(Modifier.height(6.dp))
                    PickBox(SmartRules.opLabel(r.field, r.op), SmartRules.ops(r.field)) { o -> rules[i] = r.copy(op = o) }
                    Spacer(Modifier.height(6.dp))
                    if (kind == 2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Yes", r.value == "yes") { rules[i] = r.copy(value = "yes") }
                            Pill("No", r.value != "yes") { rules[i] = r.copy(value = "no") }
                        }
                    } else {
                        OutlinedTextField(
                            r.value, { rules[i] = r.copy(value = it) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text(if (kind == 1) "Number" else "Text") },
                            keyboardOptions = KeyboardOptions(keyboardType = if (kind == 1) KeyboardType.Number else KeyboardType.Text)
                        )
                    }
                }
            }
            OutlinedButton(onClick = { rules.add(SmartRules.defaultRule("artist")) }) {
                Icon(Icons.Filled.Add, null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.t_add_rule), color = Color.White)
            }
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.t_order), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            ChipRow { SmartRules.sorts.forEach { (code, label) -> Pill(label, sort == code) { sort = code } } }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.t_max_songs), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            ChipRow { SmartRules.limits.forEach { (n, label) -> Pill(label, limit == n) { limit = n } } }
            Spacer(Modifier.height(20.dp))
            Text("$preview songs match right now", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "The playlist updates by itself when your music, favorites or play counts change.",
                color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.t_cancel), color = Color.White) }
            Button(
                onClick = {
                    if (draft.name.isEmpty()) error = "Give the playlist a name."
                    else if (!vm.saveRuleList(oldName, draft)) error = "A rule playlist with that name already exists."
                    else onClose()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = PulsePink, contentColor = Color.White)
            ) { Text(stringResource(R.string.t_save)) }
        }
    }
}

@Composable
private fun ChipRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}
