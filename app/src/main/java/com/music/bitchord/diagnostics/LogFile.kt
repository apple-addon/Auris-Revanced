package com.music.bitchord.diagnostics

import android.content.Context
import java.io.File

/** The .txt the system log is shared as, in the one folder the app hands files out of. */
internal object LogFile {
    private const val START = "appix-log-"

    private fun folder(context: Context) = File(context.cacheDir, "shared")

    fun write(context: Context, text: String): File {
        clear(context)
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        return File(folder(context).apply { mkdirs() }, "$START$stamp.txt").apply { writeText(text) }
    }

    /** Whatever there is: after the box is closed, and at the app's start what a closed app left behind. */
    fun clear(context: Context) {
        folder(context).listFiles { file -> file.name.startsWith(START) }?.forEach { it.delete() }
    }
}

/**
 * Takes out of a report what opens somebody's account: the addon link with its secret, tokens, keys and
 * e-mail addresses. It goes to other apps and to us, and nobody needs those to find a fault.
 */
internal object LogPrivacy {
    private const val GONE = "\u2022\u2022\u2022"
    private val addonLink = Regex("""(/(?:legacy/)?a/)[^/\s?"'<>)\]]+""")
    private val named = Regex("""(?i)((?:token|sig|signature|secret|password|passwd|cookie|session|auth|authorization|access_token|api_?key|key)["']?\s*[=:]\s*["']?(?:bearer\s+)?)[^\s&"',;)}\]]{6,}""")
    private val bearer = Regex("""(?i)(bearer\s+)[A-Za-z0-9._~+/=-]+""")
    private val jwt = Regex("""eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_.-]+""")
    private val session = Regex("""\bsh_[0-9A-Za-z]{8,}""")
    private val long = Regex("""\b[0-9a-fA-F]{32,}\b""")
    private val mail = Regex("""[\w.+-]+@[\w-]+\.[\w.-]*\w""")

    fun hide(text: String): String = text
        .replace(addonLink) { it.groupValues[1] + GONE }
        .replace(jwt, GONE)
        .replace(bearer) { it.groupValues[1] + GONE }
        .replace(session, GONE)
        .replace(named) { it.groupValues[1] + GONE }
        .replace(long, GONE)
        .replace(mail, GONE)
}
