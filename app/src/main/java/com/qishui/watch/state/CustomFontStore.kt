package com.qishui.watch.state

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CustomFontInfo(
    val id: String,
    val displayName: String,
    val filePath: String,
)

data class CustomFontState(
    val activeFontId: String = "",
    val activeFontName: String = "系统默认",
    val activeFamily: FontFamily? = null,
    val availableFonts: List<CustomFontInfo> = emptyList(),
)

object CustomFontStore {
    private const val PREF_NAME = "qishui_custom_font_prefs"
    private const val KEY_ACTIVE_PATH = "active_font_path"

    private val _state = MutableStateFlow(CustomFontState())
    val state: StateFlow<CustomFontState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        if (appContext != null) return
        appContext = ctx
        refreshFonts(ctx)
        val savedPath = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_ACTIVE_PATH, "").orEmpty()
        if (savedPath.isNotBlank()) {
            val f = File(savedPath)
            if (f.exists() && f.isFile) selectFontFile(f)
        }
    }

    fun getFontImportDirs(context: Context): List<File> {
        val dirs = ArrayList<File>()
        dirs.add(File(context.filesDir, "fonts").apply { mkdirs() })
        context.externalMediaDirs.firstOrNull()?.let { media ->
            dirs.add(File(media, "fonts").apply { mkdirs() })
        }
        return dirs
    }

    fun refreshFonts(context: Context) {
        val found = LinkedHashMap<String, CustomFontInfo>()
        for (dir in getFontImportDirs(context)) {
            val files = runCatching { dir.listFiles() }.getOrNull().orEmpty()
            for (f in files) {
                if (f.isFile && (f.name.endsWith(".ttf", true) || f.name.endsWith(".otf", true))) {
                    found[f.absolutePath] = CustomFontInfo(f.absolutePath, f.nameWithoutExtension, f.absolutePath)
                }
            }
        }
        _state.value = _state.value.copy(availableFonts = found.values.sortedBy { it.displayName.lowercase() })
    }

    fun importFontUri(context: Context, uri: Uri): Result<String> {
        return runCatching {
            val name = queryFileName(context, uri) ?: "custom_${System.currentTimeMillis()}.ttf"
            if (!name.endsWith(".ttf", true) && !name.endsWith(".otf", true)) {
                error("仅支持 .ttf 或 .otf 字体")
            }
            val dest = File(File(context.filesDir, "fonts").apply { mkdirs() }, name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            } ?: error("无法读取字体文件")
            Font(dest)
            refreshFonts(context)
            selectFontFile(dest)
            dest.nameWithoutExtension
        }
    }

    fun selectFontFile(file: File?) {
        val ctx = appContext
        if (file == null || !file.exists()) {
            ctx?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)?.edit()?.putString(KEY_ACTIVE_PATH, "")?.apply()
            _state.value = _state.value.copy(activeFontId = "", activeFontName = "系统默认", activeFamily = null)
            return
        }
        val family = runCatching { FontFamily(Font(file)) }.getOrNull() ?: return
        ctx?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)?.edit()?.putString(KEY_ACTIVE_PATH, file.absolutePath)?.apply()
        _state.value = _state.value.copy(activeFontId = file.absolutePath, activeFontName = file.nameWithoutExtension, activeFamily = family)
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}
