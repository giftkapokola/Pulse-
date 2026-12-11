package com.giftkapokola.pulsemusic

import android.content.Context
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/*
 * In-app surveys.
 *
 * Surveys live in Supabase (table "surveys", created by supabase_survey.sql), so you can start, change
 * or stop surveys from the Supabase dashboard without releasing a new app. Any number of surveys can
 * be active at once: the Survey tab lists them all, and the invitation offers one at a time.
 * Answers go to the table "survey_responses". Each phone can answer each survey once.
 *
 * Question types: "rating" (1 to 5 stars), "nps" (0 to 10), "single" (pick one), "multi" (pick any), "text".
 */

class SurveyQuestion(val id: String, val type: String, val text: String, val options: List<String>, val required: Boolean)
class Survey(val id: String, val title: String, val intro: String, val questions: List<SurveyQuestion>)

object SurveyApi {
    private const val SP = "pulse_survey"
    private const val DAY = 24L * 60 * 60 * 1000

    /** Ask only after the app has been installed this many days and opened this many times. */
    private const val MIN_DAYS = 3
    private const val MIN_OPENS = 5
    private const val SNOOZE_DAYS = 7

    /** The prompt is checked once per app start. */
    @Volatile var checkedThisRun = false

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE)

    /** A random id for this install, so one phone answers a survey once. Not linked to the person. */
    fun installId(ctx: Context): String {
        val sp = sp(ctx)
        sp.getString("install_id", null)?.let { return it }
        val id = UUID.randomUUID().toString()
        sp.edit().putString("install_id", id).apply()
        return id
    }

    fun countOpen(ctx: Context) { val sp = sp(ctx); sp.edit().putInt("opens", sp.getInt("opens", 0) + 1).apply() }
    fun answered(ctx: Context, id: String) = sp(ctx).getBoolean("done_$id", false)
    private fun markAnswered(ctx: Context, id: String) = snoozeAnd(ctx) { it.putBoolean("done_$id", true) }
    fun neverAsk(ctx: Context, id: String) = snoozeAnd(ctx) { it.putBoolean("never_$id", true) }
    fun snooze(ctx: Context) = snoozeAnd(ctx) { it }

    /** After any invitation (answered, "Not now" or "Don't ask again") the next one waits a week. */
    private fun snoozeAnd(ctx: Context, more: (android.content.SharedPreferences.Editor) -> android.content.SharedPreferences.Editor) =
        more(sp(ctx).edit()).putLong("snooze_until", System.currentTimeMillis() + SNOOZE_DAYS * DAY).apply()

    /** True when it is a good moment to invite this person to the survey. */
    fun shouldPrompt(ctx: Context, id: String): Boolean {
        val sp = sp(ctx)
        if (sp.getBoolean("done_$id", false) || sp.getBoolean("never_$id", false)) return false
        if (System.currentTimeMillis() < sp.getLong("snooze_until", 0L)) return false
        if (sp.getInt("opens", 0) < MIN_OPENS) return false
        val installed = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).firstInstallTime } catch (t: Throwable) { 0L }
        return System.currentTimeMillis() - installed >= MIN_DAYS * DAY
    }

    /**
     * Blocks. Every active survey, newest first. Empty when none are running; null when offline or
     * the SQL is not set up yet.
     */
    fun fetchActive(ctx: Context): List<Survey>? = try {
        val r = http("GET", "/rest/v1/surveys?select=id,title,intro,questions&active=eq.true&order=created_at.desc&limit=50", null, null)
        if (r.first !in 200..299) null else {
            val arr = JSONArray(r.second)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::parse) }
        }
    } catch (t: Throwable) { null }

    /** The survey to invite this person to now, if any: the oldest active one they have not answered or declined. */
    fun toInvite(ctx: Context, surveys: List<Survey>): Survey? = surveys.lastOrNull { shouldPrompt(ctx, it.id) }

    private fun parse(o: JSONObject): Survey? {
        val qs = o.optJSONArray("questions") ?: return null
        val list = (0 until qs.length()).mapNotNull { i ->
            val q = qs.optJSONObject(i) ?: return@mapNotNull null
            val type = q.optString("type")
            if (type !in setOf("rating", "nps", "single", "multi", "text")) return@mapNotNull null
            val opts = q.optJSONArray("options")
            SurveyQuestion(
                id = q.optString("id").ifBlank { "q${i + 1}" },
                type = type,
                text = q.optString("text"),
                options = if (opts == null) emptyList() else (0 until opts.length()).map { opts.optString(it) },
                required = q.optBoolean("required", type != "text")
            )
        }
        if (list.isEmpty()) return null
        return Survey(o.optString("id"), o.optString("title", "Pulse survey"), o.optString("intro"), list)
    }

    /** Blocks. Sends the answers. A survey this phone already answered counts as sent. */
    fun submit(ctx: Context, survey: Survey, answers: Map<String, Any>): FeedbackApi.Result = try {
        val a = JSONObject()
        answers.forEach { (k, v) ->
            when (v) {
                is List<*> -> a.put(k, JSONArray(v))
                is String -> a.put(k, v.take(1000))
                else -> a.put(k, v)
            }
        }
        val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (t: Throwable) { "" }
        val row = JSONObject()
            .put("survey_id", survey.id)
            .put("install_id", installId(ctx))
            .put("answers", a)
            .put("app_version", version.take(40))
            .put("android", ("Android " + android.os.Build.VERSION.RELEASE).take(40))
            .put("device", (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).take(80))
        val token = try { SupabaseAuth.validToken(ctx.applicationContext) } catch (t: Throwable) { null }
        val r = http("POST", "/rest/v1/survey_responses", row.toString().toByteArray(Charsets.UTF_8), token, mapOf("Prefer" to "return=minimal"))
        when {
            r.first in 200..299 || r.first == 409 -> { markAnswered(ctx, survey.id); FeedbackApi.Result(true) }
            else -> FeedbackApi.Result(false, "Could not send your answers (code " + r.first + "). Please try again.")
        }
    } catch (t: java.io.IOException) {
        FeedbackApi.Result(false, "No internet connection. Please try again.")
    } catch (t: Throwable) {
        FeedbackApi.Result(false, "Something went wrong. Please try again.")
    }

    private fun http(method: String, path: String, body: ByteArray?, token: String?, extra: Map<String, String> = emptyMap()): Pair<Int, String> {
        val c = URL(SupabaseConfig.URL + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("apikey", SupabaseConfig.KEY)
            c.setRequestProperty("Content-Type", "application/json")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val status = c.responseCode
            val stream = if (status >= 400) c.errorStream else c.inputStream
            return Pair(status, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }
}

// ---- Invitation ----------------------------------------------------------------------------------

/**
 * Put once at the root of the app. About 30 seconds after opening, if a survey is running and the
 * person has used Pulse for a few days, it asks politely once. "Not now" waits a week.
 */
@Composable
fun SurveyPrompt() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    var survey by remember { mutableStateOf<Survey?>(null) }
    var ask by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (SurveyApi.checkedThisRun) return@LaunchedEffect
        SurveyApi.checkedThisRun = true
        SurveyApi.countOpen(app)
        delay(30_000)
        val all = withContext(Dispatchers.IO) { SurveyApi.fetchActive(app) } ?: return@LaunchedEffect
        SurveyApi.toInvite(app, all)?.let { survey = it; ask = true }
    }

    val s = survey ?: return
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false; SurveyApi.snooze(app) },
            title = { Text("Help us improve Pulse") },
            text = { Text(s.intro.ifBlank { "Answer a few quick questions. It takes about a minute." }) },
            confirmButton = { TextButton(onClick = { ask = false; open = true }) { Text("Take survey") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { ask = false; SurveyApi.neverAsk(app, s.id) }) { Text("Don't ask again") }
                    TextButton(onClick = { ask = false; SurveyApi.snooze(app) }) { Text("Not now") }
                }
            }
        )
    }
    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Column(Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open = false }) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                    Text(s.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                }
                SurveyForm(s, onClose = { open = false })
            }
        }
    }
}

// ---- Survey tab (Help & Feedback) ----------------------------------------------------------------

/** The Survey tab: every running survey, with the ones still to answer first. */
@Composable
fun SurveyTab() {
    val app = LocalContext.current.applicationContext
    var loading by remember { mutableStateOf(true) }
    var surveys by remember { mutableStateOf<List<Survey>?>(null) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        surveys = withContext(Dispatchers.IO) { SurveyApi.fetchActive(app) }
        loading = false
    }
    val list = surveys
    val open = list?.firstOrNull { it.id == openId }
    if (open != null) {
        BackHandler { openId = null; refresh++ }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openId = null; refresh++ }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to surveys", tint = Color.White) }
                Text(open.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            }
            SurveyForm(open, onClose = { openId = null; refresh++ })
        }
        return
    }
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PulsePink) }
        list == null -> SurveyMessage("Can't load surveys", "Check your internet connection and open this tab again.")
        list.isEmpty() -> SurveyMessage("No surveys right now", "When we run a survey it will appear here. You can always send us feedback in the Feedback tab.")
        else -> {
            // still to answer first, then the answered ones
            val sorted = list.sortedBy { SurveyApi.answered(app, it.id) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                val left = sorted.count { !SurveyApi.answered(app, it.id) }
                Text(
                    if (left == 0) "You've answered every survey. Thank you!" else "$left survey" + (if (left == 1) "" else "s") + " to answer",
                    fontSize = 15.sp, color = Color.White.copy(alpha = 0.65f)
                )
                Spacer(Modifier.height(8.dp))
                sorted.forEach { sv ->
                    val done = SurveyApi.answered(app, sv.id)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .clickable(enabled = !done) { openId = sv.id }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(sv.title, fontSize = 17.sp, color = Color.White)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                if (done) "Answered" else "${sv.questions.size} questions",
                                fontSize = 14.sp, color = if (done) Color(0xFF5DCAA5) else Color.White.copy(alpha = 0.55f)
                            )
                        }
                        Icon(
                            if (done) Icons.Filled.Check else Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                            tint = if (done) Color(0xFF5DCAA5) else Color.White.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SurveyMessage(title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, fontSize = 16.sp, lineHeight = 22.sp, color = Color.White.copy(alpha = 0.65f), textAlign = TextAlign.Center)
    }
}

// ---- The form: one question per step --------------------------------------------------------------

@Composable
private fun SurveyForm(survey: Survey, onClose: (() -> Unit)?) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val answers = remember(survey.id) { mutableStateMapOf<String, Any>() }
    var step by remember(survey.id) { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }

    if (done) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { SurveyMessage("Thank you!", "Your answers help us make Pulse better.") }
            if (onClose != null) {
                SurveyButton("Close", true, Modifier.padding(16.dp)) { onClose() }
            }
        }
        return
    }

    val q = survey.questions[step]
    val last = step == survey.questions.lastIndex
    val answer = answers[q.id]
    val hasAnswer = when (answer) {
        null -> false
        is String -> answer.isNotBlank()
        is List<*> -> answer.isNotEmpty()
        else -> true
    }
    val canGo = !sending && (hasAnswer || !q.required)

    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(
            progress = { (step + 1f) / survey.questions.size },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            color = PulsePink, trackColor = Color.White.copy(alpha = 0.12f)
        )
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text("Question ${step + 1} of ${survey.questions.size}", fontSize = 14.sp, color = Color.White.copy(alpha = 0.5f))
            Spacer(Modifier.height(8.dp))
            Text(q.text + if (q.required) "" else "  (optional)", fontSize = 20.sp, lineHeight = 27.sp, color = Color.White)
            Spacer(Modifier.height(20.dp))
            QuestionInput(q, answer) { v -> if (v == null) answers.remove(q.id) else answers[q.id] = v }
            if (error.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(error, fontSize = 15.sp, color = PulsePink)
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) {
                TextButton(onClick = { error = ""; step-- }, enabled = !sending) { Text("Back", color = Color.White) }
            }
            SurveyButton(if (sending) "Sending…" else if (last) "Send" else "Next", canGo, Modifier.weight(1f)) {
                error = ""
                if (!last) { step++; return@SurveyButton }
                sending = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { SurveyApi.submit(app, survey, answers.toMap()) }
                    sending = false
                    if (r.ok) done = true else error = r.error
                }
            }
        }
    }
}

@Composable
private fun SurveyButton(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(25.dp),
        colors = ButtonDefaults.buttonColors(containerColor = PulsePink, disabledContainerColor = Color.White.copy(alpha = 0.12f))
    ) { Text(label, fontSize = 17.sp, color = Color.White) }
}

@Composable
private fun QuestionInput(q: SurveyQuestion, value: Any?, set: (Any?) -> Unit) {
    when (q.type) {
        "rating" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            val n = value as? Int ?: 0
            for (i in 1..5) {
                Icon(
                    if (i <= n) Icons.Filled.Star else Icons.Outlined.StarBorder, "$i stars",
                    tint = if (i <= n) Color(0xFFFFC233) else Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).clickable { set(i) }.padding(4.dp)
                )
            }
        }
        "nps" -> Column {
            val n = value as? Int
            listOf(0..5, 6..10).forEach { range ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (i in range) {
                        val on = n == i
                        Box(
                            Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (on) PulsePink else Color.White.copy(alpha = 0.08f))
                                .clickable { set(i) },
                            contentAlignment = Alignment.Center
                        ) { Text("$i", fontSize = 17.sp, color = Color.White) }
                    }
                    // keeps the 6..10 buttons the same width as 0..5
                    if (range.first == 6) Spacer(Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("0 = Not likely", fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f))
                Text("10 = Very likely", fontSize = 13.sp, color = Color.White.copy(alpha = 0.5f))
            }
        }
        "single" -> Column {
            q.options.forEach { opt ->
                OptionRow(opt, value == opt, { set(opt) }) {
                    RadioButton(selected = value == opt, onClick = { set(opt) },
                        colors = RadioButtonDefaults.colors(selectedColor = PulsePink, unselectedColor = Color.White.copy(alpha = 0.6f)))
                }
            }
        }
        "multi" -> Column {
            @Suppress("UNCHECKED_CAST")
            val picked = (value as? List<String>) ?: emptyList()
            q.options.forEach { opt ->
                val on = opt in picked
                val toggle = { set((if (on) picked - opt else picked + opt).ifEmpty { null }) }
                OptionRow(opt, on, toggle) {
                    Checkbox(checked = on, onCheckedChange = { toggle() },
                        colors = CheckboxDefaults.colors(checkedColor = PulsePink, uncheckedColor = Color.White.copy(alpha = 0.6f)))
                }
            }
        }
        else -> Box(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF262626)).padding(14.dp)
        ) {
            val text = value as? String ?: ""
            BasicTextField(
                value = text, onValueChange = { set(it.take(1000).ifEmpty { null }) },
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(PulsePink),
                modifier = Modifier.fillMaxSize(),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("Type your answer", fontSize = 16.sp, color = Color.White.copy(alpha = 0.3f))
                    inner()
                }
            )
        }
    }
}

@Composable
private fun OptionRow(label: String, selected: Boolean, onClick: () -> Unit, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
            .border(1.dp, if (selected) PulsePink else Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        control()
        Text(label, fontSize = 16.sp, color = Color.White)
    }
}
