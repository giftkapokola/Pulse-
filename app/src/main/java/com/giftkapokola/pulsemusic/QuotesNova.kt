package com.giftkapokola.pulsemusic

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class DailyQuote(val text: String, val author: String, val tag: String, val link: String)

private const val SITE = "https://www.quotesnova.com"

private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)

private fun quoteLink(q: JSONObject): String {
    val url = q.str("url")
    if (url.startsWith("http")) return url
    if (url.startsWith("/")) return SITE + url
    val slug = q.str("slug")
    return if (slug.isNotBlank()) "$SITE/quote/$slug" else SITE
}

/** Why the last quote request failed (shown under the error message so a problem can be diagnosed). */
@Volatile var lastQuoteError: String = ""

suspend fun fetchQuoteOfTheDay(): DailyQuote? = withContext(Dispatchers.IO) {
    lastQuoteError = ""
    var conn: HttpURLConnection? = null
    try {
        val c = URL("https://www.quotesnova.com/api/qotd").openConnection() as HttpURLConnection
        conn = c
        c.connectTimeout = 10000
        c.readTimeout = 10000
        c.setRequestProperty("Accept", "application/json")
        c.setRequestProperty("User-Agent", "PulseMusic/1.0 ( contact: support@mail.quotesnova.com )")
        c.setRequestProperty("Accept-Language", "en")
        c.instanceFollowRedirects = true
        val code = c.responseCode
        if (code !in 200..299) { lastQuoteError = "The site answered HTTP $code"; return@withContext null }
        val body = c.inputStream.bufferedReader().use { it.readText() }
        val q = JSONObject(body).optJSONObject("quote")
        if (q == null) { lastQuoteError = "No quote in the reply: " + body.take(120); return@withContext null }
        DailyQuote(
            text = q.optString("text"),
            author = q.optString("author"),
            tag = q.optString("tag"),
            link = quoteLink(q)
        )
    } catch (e: Exception) {
        lastQuoteError = e.javaClass.simpleName + ": " + (e.message ?: "").take(120)
        null
    } finally {
        try { conn?.disconnect() } catch (e: Exception) { }
    }
}

private object QuoteCache {
    var day = ""
    var quote: DailyQuote? = null
}

/** Today's quote, fetched once per day and kept in memory (used by the player screen). */
suspend fun cachedQuote(): DailyQuote? {
    val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    val have = QuoteCache.quote
    if (QuoteCache.day == today && have != null) return have
    val q = fetchQuoteOfTheDay()
    if (q != null) { QuoteCache.day = today; QuoteCache.quote = q }
    return q
}

/** Tab that shows the QuotesNova quote of the day. */
@Composable
fun QuotesNovaTab() {
    val ctx = LocalContext.current
    var quote by remember { mutableStateOf<DailyQuote?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        failed = false
        val q = fetchQuoteOfTheDay()
        quote = q
        failed = q == null
        loading = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(stringResource(R.string.t_quote_of_day_caps), color = Color(0xFFB66FF9), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(20.dp))
        val q = quote
        when {
            loading -> Text(stringResource(R.string.t_loading_dots), color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
            failed || q == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Couldn't load today's quote. Check your connection and try again.",
                    color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = TextAlign.Center
                )
                if (lastQuoteError.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(lastQuoteError, color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
            else -> {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppCard).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("\u201C", color = Color(0xFFA452F6), fontSize = 56.sp, fontWeight = FontWeight.Bold)
                    Text(
                        q.text, color = Color.White, fontSize = 22.sp, lineHeight = 31.sp,
                        fontStyle = FontStyle.Italic, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    Text("\u2014 " + q.author, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (q.tag.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("#" + q.tag, color = Color(0xFFB66FF9), fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuotePill("Share", filled = false) {
                        val text = "\u201C" + q.text + "\u201D\n\u2014 " + q.author + "\n\n" + q.link
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        try {
                            ctx.startActivity(Intent.createChooser(send, "Share quote").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) {
                        }
                    }
                    QuotePill("Share image", filled = false) { ShareCards.quote(ctx, q.text, q.author) }
                    QuotePill("Open on site", filled = false) {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(q.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) {
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            "Refresh",
            color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFA452F6))
                .clickable { reload++ }.padding(horizontal = 28.dp, vertical = 10.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.t_from_quotesnova), color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp)
    }
}

@Composable
private fun QuotePill(label: String, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label,
        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(shape)
            .then(if (filled) Modifier.background(Color(0xFFA452F6)) else Modifier.border(1.dp, Color(0xFFA452F6), shape))
            .clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 10.dp)
    )
}
