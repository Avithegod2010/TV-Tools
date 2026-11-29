package com.tvtools.app.data

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import com.tvtools.app.R
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/** Local crash capture. Persist only the exception metadata that can appear in a report. */
object Diagnostics {
    private const val MAX_LINES = 120
    private const val MAX_EXCEPTIONS = 12
    private const val MAX_MEMBER_NAME = 200
    private const val MAX_FILE_NAME = 100
    private const val MAX_SAVED_BYTES = 64_000
    private const val LEGACY_FILE_NAME = "last-crash.txt"
    private const val FILE_NAME = "last-crash-summary-v1.txt"
    private const val DIR_NAME = "diagnostics"
    private val className = Regex("""[A-Za-z_$][\w$]*(?:\.[A-Za-z_$][\w$]*)*""")
    private val methodName = Regex("""(?:[A-Za-z_$][\w$-]*|<init>|<clinit>)""")
    private val sourceFile = Regex("""[A-Za-z_$][\w$.-]*\.(?:kt|java)""")

    /** Chains onto the previous handler so the system still shows its crash dialog. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(app, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun environment(context: Context): String {
        val info = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionCode = when {
            info == null -> "?"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> info.longVersionCode.toString()
            else -> @Suppress("DEPRECATION") info.versionCode.toString()
        }
        return buildString {
            appendLine("TV Tools ${info?.versionName ?: "?"} ($versionCode)")
            appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString()}")
        }.trim()
    }

    internal fun crashSummary(error: Throwable): List<String> = buildList {
        val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        fun appendException(failure: Throwable, prefix: String) {
            if (size >= MAX_LINES || seen.size >= MAX_EXCEPTIONS || !seen.add(failure)) return
            val type = failure.javaClass.name
            if (type.length <= MAX_MEMBER_NAME && className.matches(type)) add(prefix + type)
            // Leave room for nested exception headers when the outer stack is long.
            failure.stackTrace.asSequence().take(300).mapNotNull(::formatFrame)
                .take(minOf(20, MAX_LINES - size)).forEach(::add)
            failure.cause?.let { appendException(it, "Caused by: ") }
            for (suppressed in failure.suppressed) {
                if (size >= MAX_LINES || seen.size >= MAX_EXCEPTIONS) break
                appendException(suppressed, "Suppressed: ")
            }
        }
        appendException(error, "")
    }

    private fun formatFrame(frame: StackTraceElement): String? {
        if (frame.className.length > MAX_MEMBER_NAME || !className.matches(frame.className) ||
            frame.methodName.length > MAX_MEMBER_NAME || !methodName.matches(frame.methodName)
        ) return null
        val file = frame.fileName
        val location = when {
            frame.isNativeMethod -> "Native Method"
            file == null -> "Unknown Source"
            else -> {
                if (file.length > MAX_FILE_NAME || !sourceFile.matches(file)) return null
                if (frame.lineNumber > 0) "$file:${frame.lineNumber}" else file
            }
        }
        return "at ${frame.className}.${frame.methodName}($location)"
    }

    @Synchronized
    private fun writeCrash(context: Context, error: Throwable) {
        val summary = crashSummary(error).joinToString("\n").toByteArray(Charsets.UTF_8)
        val file = summaryFile(context)
        val output = file.startWrite()
        try {
            output.write(summary)
            file.finishWrite(output)
        } catch (failure: Throwable) {
            file.failWrite(output)
            throw failure
        }
    }

    private fun summaryFile(context: Context) =
        AtomicFile(File(File(context.filesDir, DIR_NAME), FILE_NAME))

    private fun legacyFile(context: Context) = File(File(context.filesDir, DIR_NAME), LEGACY_FILE_NAME)

    @Synchronized
    private fun lastSummary(context: Context): String? = runCatching {
        summaryFile(context).openRead().use { input ->
            val size = input.channel.size()
            if (size !in 1L..MAX_SAVED_BYTES.toLong()) null
            else input.reader(Charsets.UTF_8).readText().takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    fun hasSavedCrash(context: Context): Boolean =
        summaryFile(context).baseFile.exists() || legacyFile(context).exists()

    @Synchronized
    fun clear(context: Context) {
        summaryFile(context).delete()
        legacyFile(context).delete()
    }

    /** The same limited report is used by the clipboard, preview, and ZIP export. */
    fun publicReport(context: Context): String {
        val details = lastSummary(context)
        return buildString {
            appendLine("== ${context.getString(R.string.diagnostics_environment)} ==")
            appendLine(environment(context))
            appendLine()
            appendLine("== ${context.getString(R.string.diagnostics_last_crash)} ==")
            when {
                details != null -> append(details)
                hasSavedCrash(context) ->
                    appendLine(context.getString(R.string.diagnostic_attachment_no_public_crash_details))
                else -> appendLine(context.getString(R.string.diagnostics_no_crash))
            }
        }
    }
}
