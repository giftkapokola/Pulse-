package com.giftkapokola.pulsemusic

import android.content.Context
import android.os.Build
import android.net.Uri
import androidx.compose.runtime.getValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Fills in missing cover pictures for songs whose title and artist are already fine.
 * It never changes the text. Songs that already have a cover (inside the file or picked by you) are skipped.
 */
object AutoCovers {
    private const val SP = "pulse_cover_pass"

    private fun hasArt(ctx: Context, s: Song): Boolean {
        if (s.artOverride.isNotEmpty()) return true
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                ctx.contentResolver.loadThumbnail(s.uri, android.util.Size(64, 64), null)
                true
            } else {
                ctx.contentResolver.openFileDescriptor(Uri.parse("content://media/external/audio/albumart/" + s.albumId), "r")?.use { true } ?: false
            }
        } catch (t: Throwable) {
            false
        }
    }

    private fun known(v: String) = v.isNotBlank() && !v.startsWith("unknown", true)

    suspend fun run(ctx: Context, songs: List<Song>, onCover: suspend (Song, String) -> Unit) {
        if (!AutoFix.enabled(ctx)) return
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val checked = HashSet(sp.getStringSet("checked", emptySet()) ?: emptySet())
        val todo = songs.filter { known(it.artist) && known(it.title) && !it.title.startsWith("Unknown title", true) && it.key !in checked }
        if (todo.isEmpty()) return
        val lock = Any()
        fun save() { sp.edit().putStringSet("checked", HashSet(checked)).apply() }

        val missing = withContext(Dispatchers.IO) { todo.filter { !hasArt(ctx, it) } }
        val missingKeys = missing.map { it.key }.toSet()
        synchronized(lock) { todo.forEach { if (it.key !in missingKeys) checked.add(it.key) }; save() }

        val gate = Semaphore(DeviceTier.workers(ctx, 6))
        coroutineScope {
            for (s in missing) {
                launch {
                    gate.withPermit {
                        if (!AutoFix.enabled(ctx)) return@withPermit
                        var best: SongMatch? = null
                        var okSteps = 0
                        val steps = listOf<() -> List<SongMatch>>(
                            { Deezer.search(s.title, s.artist, false) },
                            { Deezer.search(s.title, s.artist, true) }
                        )
                        for (step in steps) {
                            try {
                                val r = withContext(Dispatchers.IO) { step() }
                                okSteps++
                                best = AutoFix.pick(r, s.title, s.artist, s.durationMs)?.takeIf { it.artUrl.isNotEmpty() }
                                if (best != null) break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                // source busy or offline: try the next one
                            }
                        }
                        val m = best
                        if (m == null) {
                            // a real miss is remembered; a network failure is left for the next run
                            if (okSteps > 0) synchronized(lock) { checked.add(s.key); save() }
                            return@withPermit
                        }
                        val art = withContext(Dispatchers.IO) { CoverArt.download(ctx, "", m.artUrl) }
                        if (art != null) {
                            onCover(s, art)
                            synchronized(lock) { checked.add(s.key); save() }
                        }
                    }
                }
            }
        }
    }
}
