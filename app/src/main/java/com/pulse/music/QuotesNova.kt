package com.pulse.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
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

private data class DailyQuote(val text: String, val author: String, val tag: String)

private suspend fun fetchQuoteOfTheDay(): DailyQuote? = withContext(Dispatchers.IO) {
    val conn = URL("https://www.quotesnova.com/api/qotd").openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/json")
        if (conn.responseCode !in 200..299) return@withContext null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val q = JSONObject(body).optJSONObject("quote") ?: return@withContext null
        DailyQuote(
            text = q.optString("text"),
            author = q.optString("author"),
            tag = q.optString("tag")
        )
    } catch (e: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

/** Tab that shows the QuotesNova quote of the day. */
@Composable
fun QuotesNovaTab() {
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
        Text("QUOTE OF THE DAY", color = Color(0xFFB66FF9), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(20.dp))
        val q = quote
        when {
            loading -> Text("Loading…", color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
            failed || q == null -> Text(
                "Couldn't load today's quote. Check your connection and try again.",
                color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, textAlign = TextAlign.Center
            )
            else -> {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1C)).padding(24.dp),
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
        Text("from quotesnova.com", color = Color.White.copy(alpha = 0.4f), fontSize = 12.sp)
    }
}
