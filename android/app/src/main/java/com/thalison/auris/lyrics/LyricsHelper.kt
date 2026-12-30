package com.thalison.auris.lyrics

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.thalison.auris.data.model.Track
import java.io.File

data class LyricLine(
    val timestampMs: Long?,
    val text: String,
)

object LyricsHelper {
    private val LRC_LINE_REGEX = Regex("""^\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?](.*)$""")
    private val SRT_INDEX_REGEX = Regex("""^\d+$""")
    private val SRT_TIME_REGEX = Regex("""^\d{2}:\d{2}:\d{2}[.,]\d{3}\s*-->""")
    private val VTT_TIME_REGEX = Regex("""^(?:\d{2}:)?\d{2}:\d{2}[.,]\d{3}\s*-->""")
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

    fun trackLyricsKey(track: Track): String {
        track.spotifyId?.takeIf { it.isNotBlank() }?.let { return "sp:$it" }
        return "ta:${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
    }

    /**
     * Looks for a sidecar .lrc, .srt, or .vtt subtitle/lyrics file next to a local audio file
     * (commonly saved by MeTube / yt-dlp).
     */
    fun readSidecarLyrics(context: Context, track: Track): String? {
        val localUriStr = track.localUri ?: return null
        val audioFileName = track.fileName ?: return null
        val baseStem = audioFileName.substringBeforeLast('.')
        if (baseStem.isBlank()) return null

        val candidateExts = listOf("lrc", "srt", "vtt")

        if (localUriStr.startsWith("file://") || !localUriStr.startsWith("content://")) {
            val audioFile = File(localUriStr.removePrefix("file://"))
            val parent = audioFile.parentFile ?: return null
            for (ext in candidateExts) {
                val sidecar = File(parent, "$baseStem.$ext")
                if (sidecar.isFile && sidecar.length() in 1..512_000) {
                    val raw = runCatching { sidecar.readText() }.getOrNull()
                    if (!raw.isNullOrBlank()) return normalizeLyricsText(raw, ext)
                }
            }
            return null
        }

        // SAF content:// URI -> find sibling in parent if accessible
        val uri = Uri.parse(localUriStr)
        val doc = DocumentFile.fromSingleUri(context, uri) ?: return null
        val parentDoc = doc.parentFile ?: return null
        for (ext in candidateExts) {
            val targetName = "$baseStem.$ext"
            val sidecarDoc = parentDoc.findFile(targetName) ?: continue
            if (sidecarDoc.isFile && sidecarDoc.length() in 1..512_000) {
                val raw = runCatching {
                    context.contentResolver.openInputStream(sidecarDoc.uri)?.bufferedReader()?.use {
                        it.readText()
                    }
                }.getOrNull()
                if (!raw.isNullOrBlank()) return normalizeLyricsText(raw, ext)
            }
        }
        return null
    }

    fun normalizeLyricsText(raw: String, ext: String = ""): String {
        val lowerExt = ext.lowercase()
        if (lowerExt == "lrc") return raw.trim()

        val lines = raw.lines()
        val out = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.equals("WEBVTT", ignoreCase = true)) continue
            if (SRT_INDEX_REGEX.matches(trimmed)) continue
            if (SRT_TIME_REGEX.containsMatchIn(trimmed) || VTT_TIME_REGEX.containsMatchIn(trimmed)) continue
            val clean = HTML_TAG_REGEX.replace(trimmed, "").trim()
            if (clean.isNotEmpty()) out.add(clean)
        }
        return out.joinToString("\n")
    }

    fun parseLines(rawLyrics: String): List<LyricLine> {
        val lines = rawLyrics.lines()
        val parsed = mutableListOf<LyricLine>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val match = LRC_LINE_REGEX.matchEntire(trimmed)
            if (match != null) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val msPart = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val text = match.groupValues[4].trim()
                if (text.isNotEmpty()) {
                    parsed.add(LyricLine(timestampMs = (min * 60_000L) + (sec * 1_000L) + msPart, text = text))
                }
            } else {
                parsed.add(LyricLine(timestampMs = null, text = trimmed))
            }
        }
        return parsed
    }
}
