package com.giftkapokola.pulsemusic

import android.content.Context
import android.os.Build
import android.provider.MediaStore

/** One copy of a song that exists more than once on the phone. */
data class DupFile(val song: Song, val sizeBytes: Long, val bitrateKbps: Int)

/** Several copies of the same song. [keepId] is the copy Pulse suggests keeping (the best quality one). */
data class DupGroup(val title: String, val artist: String, val files: List<DupFile>, val keepId: Long)

/**
 * Finds songs that are on the phone more than once.
 * Two files count as the same song when the title and artist match (ignoring capital letters and punctuation)
 * and their lengths are within 3 seconds. "Song" and "Song (Live)" are different songs, so they are never mixed up.
 */
object DuplicateFinder {
    private const val LENGTH_TOLERANCE_MS = 3_000L

    private fun norm(s: String): String {
        val sb = StringBuilder()
        var space = true
        for (c in s.lowercase()) {
            if (c.isLetterOrDigit()) { sb.append(c); space = false }
            else if (!space) { sb.append(' '); space = true }
        }
        return sb.toString().trim()
    }

    fun find(ctx: Context, songs: List<Song>): List<DupGroup> {
        val buckets = HashMap<String, MutableList<Song>>()
        for (s in songs) {
            val t = norm(s.title)
            if (t.length < 2) continue
            buckets.getOrPut(t + "|" + norm(s.artist)) { ArrayList() }.add(s)
        }
        val clusters = ArrayList<List<Song>>()
        for (list in buckets.values) {
            if (list.size < 2) continue
            var cur = ArrayList<Song>()
            for (s in list.sortedBy { it.durationMs }) {
                if (cur.isEmpty() || s.durationMs - cur.last().durationMs <= LENGTH_TOLERANCE_MS) cur.add(s)
                else {
                    if (cur.size >= 2) clusters.add(cur)
                    cur = ArrayList()
                    cur.add(s)
                }
            }
            if (cur.size >= 2) clusters.add(cur)
        }
        if (clusters.isEmpty()) return emptyList()

        val info = details(ctx, clusters.flatten().map { it.id })
        val groups = clusters.map { c ->
            val files = c.map { s ->
                val d = info[s.id]
                DupFile(s, d?.first ?: 0L, d?.second ?: 0)
            }
            // keep the best quality copy; if equal, the larger file, then the one added first
            val best = files.sortedWith(
                compareByDescending<DupFile> { it.bitrateKbps }
                    .thenByDescending { it.sizeBytes }
                    .thenBy { it.song.dateAdded }
            ).first()
            val sorted = files.sortedWith(compareByDescending<DupFile> { it.song.id == best.song.id }.thenBy { it.song.folder })
            DupGroup(best.song.title, best.song.artist, sorted, best.song.id)
        }
        return groups.sortedBy { it.title.lowercase() }
    }

    /** File size and bitrate (kbps) per song id, read from the phone's media database. */
    private fun details(ctx: Context, ids: List<Long>): Map<Long, Pair<Long, Int>> {
        val out = HashMap<Long, Pair<Long, Int>>()
        val resolver = ctx.contentResolver
        for (chunk in ids.chunked(400)) {
            val where = MediaStore.Audio.Media._ID + " IN (" + chunk.joinToString(",") + ")"
            // the bitrate column exists from Android 11; without it we still know the size
            val withBitrate = Build.VERSION.SDK_INT >= 30
            val projection = if (withBitrate) arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.SIZE, "bitrate")
            else arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.SIZE)
            try {
                resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, where, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val bitrate = if (withBitrate) (c.getLong(2) / 1000L).toInt() else 0
                        out[c.getLong(0)] = c.getLong(1) to bitrate
                    }
                }
            } catch (t: Throwable) {
                try {
                    resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.SIZE), where, null, null)?.use { c ->
                        while (c.moveToNext()) out[c.getLong(0)] = c.getLong(1) to 0
                    }
                } catch (t2: Throwable) { /* sizes are only extra information */ }
            }
        }
        return out
    }
}
