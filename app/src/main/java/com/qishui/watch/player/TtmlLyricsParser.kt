package com.qishui.watch.player

import android.util.Xml
import com.qishui.watch.bridge.LyricLine
import com.qishui.watch.bridge.LyricWord
import java.io.File
import java.io.StringReader
import org.xmlpull.v1.XmlPullParser

object TtmlLyricsParser {
    fun isTtml(raw: String): Boolean {
        val trimmed = raw.trimStart()
        return trimmed.startsWith("<?xml", ignoreCase = true) ||
            (trimmed.contains("<tt", ignoreCase = true) && trimmed.contains("<p", ignoreCase = true))
    }

    fun parseTtml(raw: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(raw))

            var inP = false
            var pBeginMs = 0L
            var pEndMs = 0L
            val pTextBuilder = StringBuilder()
            val pWords = ArrayList<LyricWord>()

            var inSpan = false
            var spanBeginMs = 0L
            var spanEndMs = 0L
            var spanIsBg = false
            val spanTextBuilder = StringBuilder()

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase().orEmpty()
                        if (tag == "p") {
                            inP = true
                            pBeginMs = parseTimeToMs(parser.getAttributeValue(null, "begin"))
                            pEndMs = parseTimeToMs(parser.getAttributeValue(null, "end"))
                            pTextBuilder.clear()
                            pWords.clear()
                        } else if (tag == "span" && inP) {
                            val role = parser.getAttributeValue(null, "ttm:role")
                                ?: parser.getAttributeValue(null, "role")
                                ?: ""
                            if (role.contains("translation", true) || role.contains("roman", true)) {
                                spanIsBg = true
                            } else {
                                inSpan = true
                                spanIsBg = false
                                spanBeginMs = parseTimeToMs(parser.getAttributeValue(null, "begin"))
                                spanEndMs = parseTimeToMs(parser.getAttributeValue(null, "end"))
                                spanTextBuilder.clear()
                            }
                        }
                    }

                    XmlPullParser.TEXT -> {
                        val txt = parser.text.orEmpty()
                        if (inSpan && !spanIsBg) {
                            spanTextBuilder.append(txt)
                        } else if (inP && !spanIsBg && txt.isNotBlank()) {
                            pTextBuilder.append(txt)
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name?.lowercase().orEmpty()
                        if (tag == "span" && inP) {
                            if (inSpan && !spanIsBg) {
                                val wordTxt = spanTextBuilder.toString()
                                if (wordTxt.isNotEmpty()) {
                                    val dur = (spanEndMs - spanBeginMs).coerceAtLeast(50L)
                                    pWords.add(LyricWord(startMs = spanBeginMs, durationMs = dur, text = wordTxt))
                                    pTextBuilder.append(wordTxt)
                                }
                            }
                            inSpan = false
                            spanIsBg = false
                        } else if (tag == "p" && inP) {
                            val fullText = pTextBuilder.toString().replace(Regex("\\s+"), " ").trim()
                            if (fullText.isNotEmpty()) {
                                val start = if (pBeginMs > 0L) pBeginMs else (pWords.firstOrNull()?.startMs ?: 0L)
                                val dur = if (pEndMs > start) {
                                    (pEndMs - start).coerceAtLeast(400L)
                                } else {
                                    val lastW = pWords.lastOrNull()
                                    if (lastW != null) (lastW.startMs + lastW.durationMs - start).coerceAtLeast(500L) else 3200L
                                }
                                lines.add(LyricLine(start, dur, fullText, pWords.toList()))
                            }
                            inP = false
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    fun loadSidecarLyricsForPath(audioPath: String): String? {
        if (audioPath.isBlank()) return null
        val file = File(audioPath)
        val parent = file.parentFile ?: return null
        val base = file.nameWithoutExtension
        val ttml = File(parent, "$base.ttml")
        if (ttml.exists() && ttml.isFile) return runCatching { ttml.readText(Charsets.UTF_8) }.getOrNull()
        val lrc = File(parent, "$base.lrc")
        if (lrc.exists() && lrc.isFile) return runCatching { lrc.readText(Charsets.UTF_8) }.getOrNull()
        return null
    }

    private fun parseTimeToMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val s = raw.trim()
        if (s.endsWith("s", ignoreCase = true) && !s.contains(":")) {
            val sec = s.dropLast(1).toDoubleOrNull() ?: return 0L
            return (sec * 1000.0).toLong().coerceAtLeast(0L)
        }
        val parts = s.split(":")
        return when (parts.size) {
            3 -> ((parts[0].toLongOrNull() ?: 0L) * 3600_000L + (parts[1].toLongOrNull() ?: 0L) * 60_000L + ((parts[2].toDoubleOrNull() ?: 0.0) * 1000.0).toLong()).coerceAtLeast(0L)
            2 -> ((parts[0].toLongOrNull() ?: 0L) * 60_000L + ((parts[1].toDoubleOrNull() ?: 0.0) * 1000.0).toLong()).coerceAtLeast(0L)
            1 -> ((parts[0].toDoubleOrNull() ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
            else -> 0L
        }
    }
}
