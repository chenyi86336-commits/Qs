package com.qishui.watch.player

import android.net.Uri
import com.qishui.watch.bridge.TrackItem
import java.io.File
import java.nio.charset.Charset

data class CueTrackBounds(
    val audioUri: String,
    val startMs: Long,
    val endMs: Long,
)

object CueSheetParser {
    const val CUE_URI_PREFIX = "cue_track:"

    fun encodeCueTrackId(audioFile: File, startMs: Long, endMs: Long, trackNo: Int): String =
        "$CUE_URI_PREFIX$startMs|$endMs|$trackNo|${Uri.fromFile(audioFile)}"

    fun decodeCueTrackId(trackId: String): CueTrackBounds? {
        if (!trackId.startsWith(CUE_URI_PREFIX)) return null
        val body = trackId.removePrefix(CUE_URI_PREFIX)
        val p1 = body.indexOf('|')
        val p2 = if (p1 > 0) body.indexOf('|', p1 + 1) else -1
        val p3 = if (p2 > p1) body.indexOf('|', p2 + 1) else -1
        if (p1 <= 0 || p2 <= p1 || p3 <= p2) return null
        val startMs = body.substring(0, p1).toLongOrNull() ?: return null
        val endMs = body.substring(p1 + 1, p2).toLongOrNull() ?: 0L
        val uri = body.substring(p3 + 1)
        if (uri.isBlank()) return null
        return CueTrackBounds(uri, startMs, endMs)
    }

    fun scanCueTracksInDirectory(rootDir: File, maxDepth: Int = 3): List<TrackItem> {
        val result = ArrayList<TrackItem>()
        if (!rootDir.exists() || !rootDir.isDirectory) return result
        walkDir(rootDir, 0, maxDepth, result)
        return result
    }

    private fun walkDir(dir: File, depth: Int, maxDepth: Int, out: MutableList<TrackItem>) {
        if (depth > maxDepth || out.size >= 120) return
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (f in files) {
            if (out.size >= 120) break
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) walkDir(f, depth + 1, maxDepth, out)
            else if (f.isFile && f.name.endsWith(".cue", ignoreCase = true)) out.addAll(parseCueFile(f))
        }
    }

    private fun readCueTextSmart(file: File): String {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return ""
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return runCatching { String(bytes, Charset.forName("GBK")) }.getOrDefault(utf8)
    }

    fun parseCueFile(cueFile: File): List<TrackItem> {
        val text = readCueTextSmart(cueFile)
        if (text.isBlank()) return emptyList()
        val parent = cueFile.parentFile ?: return emptyList()
        var albumTitle = cueFile.nameWithoutExtension
        var albumPerformer = ""
        var currentAudioFile: File? = null

        data class RawEntry(val trackNo: Int, var title: String, var performer: String, val audioFile: File, var startMs: Long = -1L)
        val entries = ArrayList<RawEntry>()
        var currentEntry: RawEntry? = null

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val upper = line.uppercase()
            when {
                upper.startsWith("FILE ") -> {
                    val fileName = extractQuotedOrToken(line.substring(5))
                    currentAudioFile = resolveReferencedAudio(parent, fileName, cueFile.nameWithoutExtension)
                }
                upper.startsWith("TRACK ") -> {
                    val no = line.substring(6).trim().substringBefore(' ').toIntOrNull() ?: (entries.size + 1)
                    val audio = currentAudioFile ?: resolveReferencedAudio(parent, "", cueFile.nameWithoutExtension)
                    if (audio != null) {
                        val e = RawEntry(no, "Track %02d".format(no), albumPerformer, audio)
                        entries.add(e)
                        currentEntry = e
                    }
                }
                upper.startsWith("TITLE ") -> {
                    val v = extractQuotedOrToken(line.substring(6))
                    if (currentEntry == null) { if (v.isNotBlank()) albumTitle = v }
                    else if (v.isNotBlank()) currentEntry.title = v
                }
                upper.startsWith("PERFORMER ") -> {
                    val v = extractQuotedOrToken(line.substring(10))
                    if (currentEntry == null) { if (v.isNotBlank()) albumPerformer = v }
                    else if (v.isNotBlank()) currentEntry.performer = v
                }
                upper.startsWith("INDEX 01 ") -> {
                    val ms = parseCueTimestampMs(line.substring(9).trim().substringBefore(' '))
                    if (ms >= 0L && currentEntry != null) currentEntry.startMs = ms
                }
            }
        }

        val valid = entries.filter { it.startMs >= 0L }
        if (valid.isEmpty()) return emptyList()
        return valid.mapIndexed { i, cur ->
            val nextSame = valid.getOrNull(i + 1)?.takeIf { it.audioFile.absolutePath == cur.audioFile.absolutePath }
            val endMs = nextSame?.startMs ?: 0L
            TrackItem(
                id = encodeCueTrackId(cur.audioFile, cur.startMs, endMs, cur.trackNo),
                name = cur.title,
                artist = cur.performer.ifBlank { albumPerformer.ifBlank { "CUE 无损分轨" } },
                album = albumTitle,
                durationMs = if (endMs > cur.startMs) endMs - cur.startMs else 0L,
                cover = "",
                isVip = false,
                isInvalid = false,
            )
        }
    }

    private fun extractQuotedOrToken(s: String): String {
        val trimmed = s.trim()
        val q1 = trimmed.indexOf('"')
        if (q1 >= 0) {
            val q2 = trimmed.indexOf('"', q1 + 1)
            if (q2 > q1) return trimmed.substring(q1 + 1, q2).trim()
        }
        return trimmed.substringBefore(' ').trim()
    }

    private fun parseCueTimestampMs(token: String): Long {
        val parts = token.split(":")
        if (parts.size != 3) return -1L
        val mm = parts[0].toLongOrNull() ?: return -1L
        val ss = parts[1].toLongOrNull() ?: return -1L
        val ff = parts[2].toLongOrNull() ?: 0L
        return mm * 60_000L + ss * 1000L + (ff * 1000L / 75L)
    }

    private fun resolveReferencedAudio(parent: File, fileName: String, cueBase: String): File? {
        if (fileName.isNotBlank()) {
            val exact = File(parent, fileName)
            if (exact.exists() && exact.isFile) return exact
            val baseName = File(fileName).nameWithoutExtension
            for (ext in listOf("flac", "wav", "ape", "m4a", "mp3", "alac")) {
                val cand = File(parent, "$baseName.$ext")
                if (cand.exists() && cand.isFile) return cand
            }
        }
        for (ext in listOf("flac", "wav", "ape", "m4a", "mp3")) {
            val cand = File(parent, "$cueBase.$ext")
            if (cand.exists() && cand.isFile) return cand
        }
        return null
    }
}
