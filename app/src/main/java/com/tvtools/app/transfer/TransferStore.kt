package com.tvtools.app.transfer

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import java.io.File

/**
 * Survives process death with the minimum needed to offer a retry: the stage, the bytes
 * already sent, the staged local file and the TV it belonged to. Terminal tasks are not
 * persisted, so the file stays small and never claims work the user already finished.
 */
internal class TransferStore(private val directory: File) {
    private val gson = Gson()
    private val file: File get() = File(directory, FILE_NAME)

    fun load(): List<TransferTask> {
        val source = file
        if (!source.exists()) return emptyList()
        // A corrupt or half-written file must never block the app from starting.
        val text = runCatching { source.readText() }.getOrNull() ?: return emptyList()
        val array = runCatching { JsonParser.parseString(text).asJsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element -> decode(element) }
    }

    private fun decode(element: com.google.gson.JsonElement): TransferTask? = runCatching {
        gson.fromJson(element, TransferTask::class.java)
    }.getOrNull()?.takeIf { it.id.isNotBlank() && it.kind in TransferKind.entries }

    fun save(tasks: List<TransferTask>) {
        val persisted = tasks.filter { it.stage.isActive || it.stage == TransferStage.INTERRUPTED }
        runCatching {
            directory.mkdirs()
            val array = JsonArray()
            persisted.forEach { array.add(gson.toJsonTree(it)) }
            val temporary = File(directory, "$FILE_NAME.tmp")
            temporary.writeText(array.toString())
            if (!temporary.renameTo(file)) {
                file.writeText(array.toString())
                temporary.delete()
            }
        }
    }

    fun clear() {
        runCatching { file.delete() }
    }

    private companion object {
        const val FILE_NAME = "transfers-v1.json"
    }
}
