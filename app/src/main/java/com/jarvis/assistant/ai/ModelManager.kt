package com.jarvis.assistant.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledModel(val file: File, val info: GgufInfo?, val error: String?) {
    val fileName: String get() = file.name
}

sealed interface TransferState {
    data class Running(val label: String, val doneBytes: Long, val totalBytes: Long) : TransferState
    data class Finished(val fileName: String) : TransferState
    data class Failed(val message: String) : TransferState
}

/**
 * Stores models in the app's private storage (never shared, removed with the app). Imports copy a
 * user-picked GGUF; downloads use Android's DownloadManager from the catalog's URLs and are
 * validated (GGUF header, size, optional SHA-256) before they become usable.
 */
@Singleton
class ModelManager @Inject constructor(@ApplicationContext private val context: Context) {
    val dir: File get() = File(context.filesDir, "models").apply { mkdirs() }
    private val stagingDir: File get() = File(context.getExternalFilesDir(null) ?: context.cacheDir, "model-downloads").apply { mkdirs() }

    private val _installed = MutableStateFlow<List<InstalledModel>>(emptyList())
    val installed: StateFlow<List<InstalledModel>> = _installed.asStateFlow()

    suspend fun refresh(): List<InstalledModel> = withContext(Dispatchers.IO) {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".gguf", true) }.orEmpty().sortedBy { it.name }.map { f ->
            try { InstalledModel(f, GgufReader.read(f), null) } catch (e: Exception) { InstalledModel(f, null, e.message ?: "Unreadable model") }
        }.also { _installed.value = it }
    }

    fun fileFor(name: String): File? = File(dir, name).takeIf { name.isNotBlank() && it.isFile }

    suspend fun delete(name: String) = withContext(Dispatchers.IO) { File(dir, name).delete(); refresh() }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        stagingDir.listFiles()?.forEach { it.delete() }
        refresh()
    }

    fun freeBytes(): Long = dir.usableSpace

    /** Copies a GGUF chosen with the system file picker into private storage. */
    fun import(uri: Uri): Flow<TransferState> = flow {
        val resolver = context.contentResolver
        var name = "imported-model.gguf"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        name = sanitize(name)
        if (!name.endsWith(".gguf", true)) { emit(TransferState.Failed("Choose a .gguf model file.")); return@flow }
        if (size > 0 && size > freeBytes() - 200L * 1024 * 1024) { emit(TransferState.Failed("Not enough free storage for this model.")); return@flow }
        val tmp = File(dir, "$name.part")
        try {
            val input = resolver.openInputStream(uri) ?: run { emit(TransferState.Failed("Couldn't open the file.")); return@flow }
            input.use { ins ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 20)
                    var done = 0L
                    var lastEmit = 0L
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - lastEmit > 16L * 1024 * 1024) { emit(TransferState.Running("Importing $name", done, size)); lastEmit = done }
                    }
                }
            }
            GgufReader.read(tmp) // throws if not a valid GGUF
            val dest = File(dir, name)
            dest.delete()
            if (!tmp.renameTo(dest)) throw IllegalStateException("Couldn't save the model.")
            refresh()
            emit(TransferState.Finished(name))
        } catch (e: Exception) {
            tmp.delete()
            emit(TransferState.Failed(e.message ?: "Import failed."))
        }
    }.flowOn(Dispatchers.IO)

    /** Downloads a catalog model, reporting progress until it is verified and installed. */
    fun download(model: CatalogModel): Flow<TransferState> = flow {
        if (File(dir, model.fileName).exists()) { emit(TransferState.Finished(model.fileName)); return@flow }
        if (model.approxBytes > freeBytes() - 300L * 1024 * 1024) { emit(TransferState.Failed("Not enough free storage (${MemoryEstimator.format(model.approxBytes)} needed).")); return@flow }
        val dm = context.getSystemService(DownloadManager::class.java)
        val staged = File(stagingDir, model.fileName)
        staged.delete()
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(model.url))
                .setTitle("JARVIS model: ${model.name}")
                .setDescription("${model.quant} · ${MemoryEstimator.format(model.approxBytes)}")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(staged))
                .setAllowedOverMetered(true),
        )
        try {
            while (true) {
                val row = dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
                    if (!c.moveToFirst()) DownloadRow(DownloadManager.STATUS_FAILED, 0, 0, -1)
                    else DownloadRow(
                        c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                        c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                    )
                }
                when (row.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> break
                    DownloadManager.STATUS_FAILED -> { emit(TransferState.Failed("Download failed (reason ${row.reason}). Check your connection and try again.")); return@flow }
                    else -> emit(TransferState.Running("Downloading ${model.name}", row.done, row.total.takeIf { it > 0 } ?: model.approxBytes))
                }
                delay(700)
            }
            emit(TransferState.Running("Verifying ${model.name}", 0, 0))
            GgufReader.read(staged)
            model.sha256?.let { expected ->
                val actual = sha256(staged)
                if (!actual.equals(expected, ignoreCase = true)) throw IllegalStateException("Checksum mismatch: the download is corrupt or not the expected file.")
            }
            val dest = File(dir, model.fileName)
            if (!staged.renameTo(dest)) { staged.copyTo(dest, overwrite = true); staged.delete() }
            refresh()
            emit(TransferState.Finished(model.fileName))
        } catch (e: kotlinx.coroutines.CancellationException) {
            dm.remove(id)
            staged.delete()
            throw e
        } catch (e: Exception) {
            staged.delete()
            emit(TransferState.Failed(e.message ?: "Verification failed."))
        }
    }.flowOn(Dispatchers.IO)

    private data class DownloadRow(val status: Int, val done: Long, val total: Long, val reason: Int)

    private fun sanitize(name: String) = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(1 shl 20); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
