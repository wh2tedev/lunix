package org.lunix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

class Prefs(private val context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val cursorFile = File(context.filesDir, "cursor.img")

    fun get(setting: Range) = store.getFloat(setting.key, setting.default)
    fun set(setting: Range, value: Float) = store.edit().putFloat(setting.key, value).apply()
    fun get(setting: Toggle) = store.getBoolean(setting.key, setting.default)
    fun set(setting: Toggle, value: Boolean) = store.edit().putBoolean(setting.key, value).apply()
    var greeting: String
        get() = store.getString("greeting", "Your pocket Linux is ready.")!!
        set(value) = store.edit().putString("greeting", value).apply()
    var palette: Int
        get() = store.getInt("palette", 0)
        set(value) = store.edit().putInt("palette", value).apply()
    var keys: List<String>
        get() = store.getString("keys", "ctrl,left,up,down,right")!!.split(',').filter { it in KeyCatalog }
        set(value) = store.edit().putString("keys", value.joinToString(",")).apply()
    var keyAlignment: Int
        get() = store.getInt("keyAlignment", 1)
        set(value) = store.edit().putInt("keyAlignment", value).apply()
    var introSeen: Boolean
        get() = store.getBoolean("introSeen", false)
        set(value) = store.edit().putBoolean("introSeen", value).apply()
    var distro: String
        get() = store.getString("distro", "ubuntu-24.04")!!
        set(value) = store.edit().putString("distro", value).apply()
    var orientation: Int
        get() = store.getInt("orientation", -1)
        set(value) = store.edit().putInt("orientation", value).apply()
    fun reset() { store.edit().clear().apply(); cursorFile.delete() }

    /** Decodes at no more than about 256 px to bound memory use. */
    fun cursorBitmap(file: File = cursorFile): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Keeps the previous cursor if the chosen file is not a readable image. */
    fun importCursor(uri: Uri): Boolean = runCatching {
        val temp = File(context.cacheDir, "cursor.tmp")
        context.contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
        val valid = cursorBitmap(temp) != null
        if (valid) temp.copyTo(cursorFile, overwrite = true)
        temp.delete()
        valid
    }.getOrDefault(false)
}

class Range(val key: String, val label: String, val default: Float, val min: Float, val max: Float, val unit: String)
class Toggle(val key: String, val label: String, val default: Boolean)

val CursorSize = Range("cursorSize", "Size", 1f, 0.5f, 3f, "x")
val CursorSpeed = Range("cursorSpeed", "Speed", 1.3f, 0.5f, 3f, "x")
val HotspotX = Range("hotspotX", "Image click point, horizontal", 0f, 0f, 1f, "")
val HotspotY = Range("hotspotY", "Image click point, vertical", 0f, 0f, 1f, "")
val HoldDelay = Range("holdDelay", "Hold to drag delay", 400f, 200f, 800f, " ms")
val ScrollStep = Range("scrollStep", "Swipe distance per scroll step", 36f, 16f, 80f, " dp")
val KeyWidth = Range("keyWidth", "Key width", 46f, 32f, 90f, " dp")
val KeyHeight = Range("keyHeight", "Key height", 34f, 26f, 56f, " dp")
val KeySpacing = Range("keySpacing", "Space between keys", 6f, 0f, 24f, " dp")
val FontSize = Range("fontSize", "Font size", 14f, 8f, 30f, " sp")
val Scrollback = Range("scrollback", "Scrollback lines (new sessions)", 5000f, 1000f, 20000f, "")
val InvertScroll = Toggle("invertScroll", "Invert scroll direction", false)
val Haptics = Toggle("haptics", "Vibrate when a drag starts", true)
val KeepScreenOn = Toggle("keepScreenOn", "Keep screen on in terminal", false)
val Welcome = Toggle("welcome", "Show welcome banner", true)
val VolumeKeys = Toggle("volumeKeys", "Volume keys as shortcuts", true)
val ShareStorage = Toggle("shareStorage", "Share phone storage at /sdcard (new sessions)", false)
val ShowExtraKeys = Toggle("extraKeys", "Show Ctrl and arrow keys", false)
val ThemeTerminal = Toggle("themeTerminal", "Apply color theme to the terminal", false)
val AutoCheck = Toggle("autoCheck", "Check when Lunix opens", false)
val TapKeyboard = Toggle("tapKeyboard", "Open keyboard on tap in mouse-aware apps", true)
val UseCutout = Toggle("useCutout", "Terminal uses the camera cutout area", true)
val Fullscreen = Toggle("fullscreen", "Fullscreen", true)
