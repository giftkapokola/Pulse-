package com.giftkapokola.pulsemusic

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val track: Int,
    val dateAdded: Long = 0L,
    /** Set when you corrected this song: the original key, so playlists keep working. */
    val fixKey: String = "",
    /** A cover picture you picked (file:// address inside the app). Empty = the phone's own art. */
    val artOverride: String = "",
    /** The folder the file lives in, e.g. "Music/Rock/" (empty if the phone does not say). */
    val folder: String = "",
    /** The file name on the phone, e.g. "Song.mp3" (used to match imported playlists and to write tags). */
    val fileName: String = ""
) {
    /** Stays the same if MediaStore hands out new ids (rescan, restore on a new phone). */
    val key: String get() = fixKey.ifEmpty { "${title.lowercase()}|${artist.lowercase()}|${durationMs / 1000}" }
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val artUri: Uri get() = if (artOverride.isNotEmpty()) Uri.parse(artOverride)
        else ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

    fun toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artUri)
                .setIsPlayable(true)
                .build()
        )
        .build()
}

data class AlbumInfo(val id: Long, val name: String, val artist: String, val songs: List<Song>)
data class ArtistInfo(val name: String, val songs: List<Song>)
data class FolderInfo(val path: String, val songs: List<Song>) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifEmpty { "Storage" }
}
data class Playlist(val name: String, val ids: List<Long>, val keys: List<String> = emptyList())

/** Songs shorter than this are hidden from every list (kept on the phone, never touches your files). */
object MinDuration {
    private const val SP = "pulse_min_duration"
    const val DEFAULT_SEC = 10
    val options = listOf(10, 30, 60, 90, 120, 180)

    fun get(ctx: Context): Int = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).getInt("sec", DEFAULT_SEC)
    fun set(ctx: Context, sec: Int) { ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit().putInt("sec", sec).apply() }
}

object Library {
    fun load(ctx: Context): List<Song> {
        val out = ArrayList<Song>()
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            if (android.os.Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        )
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ${MinDuration.get(ctx) * 1000L}"
        try {
            ctx.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, sel, null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val iPath = c.getColumnIndexOrThrow(
                    if (android.os.Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
                )
                while (c.moveToNext()) {
                    val artist = clean(c.getString(iArtist), "Unknown artist")
                    val album = clean(c.getString(iAlbum), "Unknown album")
                    out.add(
                        Song(
                            id = c.getLong(iId),
                            title = clean(c.getString(iTitle), "Unknown title"),
                            artist = artist,
                            album = album,
                            albumId = c.getLong(iAlbumId),
                            durationMs = c.getLong(iDur),
                            track = c.getInt(iTrack) % 1000,
                            dateAdded = c.getLong(iAdded),
                            folder = folderOf(c.getString(iPath)),
                            fileName = c.getString(iName) ?: ""
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            // no permission or a store problem: return what we have
        }
        return out
    }

    /** RELATIVE_PATH is already a folder ("Music/Rock/"); older phones give the full file path. */
    private fun folderOf(raw: String?): String {
        val p = raw ?: return ""
        return if (android.os.Build.VERSION.SDK_INT >= 29) p
        else p.substringBeforeLast('/', "").removePrefix("/storage/emulated/0/").let { if (it.isEmpty()) "" else "$it/" }
    }

    fun folders(songs: List<Song>): List<FolderInfo> =
        songs.groupBy { it.folder }
            .map { (path, list) -> FolderInfo(path, list.sortedBy { it.title.lowercase() }) }
            .sortedBy { it.path.lowercase() }

    private fun clean(s: String?, fallback: String): String {
        val t = s?.trim() ?: ""
        return if (t.isEmpty() || t == "<unknown>") fallback else t
    }

    fun albums(songs: List<Song>): List<AlbumInfo> =
        songs.groupBy { it.albumId }
            .map { (id, list) ->
                val sorted = list.sortedBy { it.track }
                AlbumInfo(id, sorted.first().album, sorted.first().artist, sorted)
            }
            .sortedBy { it.name.lowercase() }

    fun artists(songs: List<Song>): List<ArtistInfo> =
        songs.groupBy { it.artist }
            .map { (name, list) -> ArtistInfo(name, list.sortedBy { it.title.lowercase() }) }
            .sortedBy { it.name.lowercase() }
}
