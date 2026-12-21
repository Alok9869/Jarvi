package com.jarvis.assistant.ai

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What JARVIS needs to know about a GGUF model before loading it. Read from the file header only. */
data class GgufInfo(
    val version: Int,
    val architecture: String,
    val name: String?,
    val sizeLabel: String?,
    val fileType: Int?,
    val contextLength: Int?,
    val blockCount: Int?,
    val embeddingLength: Int?,
    val headCount: Int?,
    val headCountKv: Int?,
    val hasChatTemplate: Boolean,
    val tensorCount: Long,
    val parameterCount: Long,
    val fileBytes: Long,
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: architecture

    /** Human label for the dominant quantisation, from general.file_type (llama_ftype). */
    val quantization: String get() = FILE_TYPES[fileType] ?: "unknown"

    /** e.g. "494M" or "1.5B" */
    val parameterLabel: String get() = sizeLabel ?: formatParams(parameterCount)

    companion object {
        val FILE_TYPES = mapOf(
            0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 7 to "Q8_0", 8 to "Q5_0", 9 to "Q5_1",
            10 to "Q2_K", 11 to "Q3_K_S", 12 to "Q3_K_M", 13 to "Q3_K_L", 14 to "Q4_K_S", 15 to "Q4_K_M",
            16 to "Q5_K_S", 17 to "Q5_K_M", 18 to "Q6_K", 19 to "IQ2_XXS", 20 to "IQ2_XS", 24 to "IQ1_S",
            25 to "IQ4_NL", 26 to "IQ3_S", 27 to "IQ3_M", 30 to "IQ4_XS", 32 to "BF16", 36 to "TQ1_0", 37 to "TQ2_0",
            38 to "MXFP4",
        )

        fun formatParams(n: Long): String = when {
            n >= 1_000_000_000 -> "%.1fB".format(n / 1e9)
            n >= 1_000_000 -> "%dM".format(n / 1_000_000)
            n > 0 -> "%dK".format(n / 1_000)
            else -> "?"
        }
    }
}

class GgufFormatException(message: String) : Exception(message)

/**
 * Minimal GGUF (v2/v3) header reader: metadata key/values and tensor shapes. It never loads
 * tensor data, so it is fast even for multi-gigabyte files.
 */
object GgufReader {
    private const val MAGIC = 0x46554747 // "GGUF" little-endian

    fun read(file: File): GgufInfo = file.inputStream().use { read(it, file.length()) }

    fun isGguf(file: File): Boolean = runCatching {
        file.inputStream().use { s -> val b = ByteArray(4); s.read(b) == 4 && le32(b) == MAGIC }
    }.getOrDefault(false)

    fun read(input: InputStream, fileBytes: Long): GgufInfo {
        val r = LeReader(DataInputStream(BufferedInputStream(input, 1 shl 16)))
        if (r.u32() != MAGIC.toLong()) throw GgufFormatException("Not a GGUF model file.")
        val version = r.u32().toInt()
        if (version !in 2..3) throw GgufFormatException("Unsupported GGUF version $version.")
        val tensorCount = r.u64()
        val kvCount = r.u64()
        if (tensorCount > 1_000_000 || kvCount > 100_000) throw GgufFormatException("Corrupt GGUF header.")

        val kv = HashMap<String, Any?>()
        repeat(kvCount.toInt()) {
            val key = r.str()
            val type = r.u32().toInt()
            kv[key] = r.value(type, keep = key.startsWith("general.") || key.endsWith("_length") ||
                key.endsWith(".block_count") || key.contains(".attention.head_count") || key == "tokenizer.chat_template")
        }
        var params = 0L
        repeat(tensorCount.toInt()) {
            r.str()
            val nDims = r.u32().toInt()
            if (nDims !in 1..8) throw GgufFormatException("Corrupt tensor header.")
            var elements = 1L
            repeat(nDims) { elements *= r.u64() }
            r.u32() // ggml type
            r.u64() // offset
            params += elements
        }
        val arch = kv["general.architecture"] as? String ?: throw GgufFormatException("Missing general.architecture.")
        fun num(k: String) = (kv[k] as? Number)?.toInt()
        return GgufInfo(
            version = version,
            architecture = arch,
            name = kv["general.name"] as? String,
            sizeLabel = kv["general.size_label"] as? String,
            fileType = num("general.file_type"),
            contextLength = num("$arch.context_length"),
            blockCount = num("$arch.block_count"),
            embeddingLength = num("$arch.embedding_length"),
            headCount = num("$arch.attention.head_count"),
            headCountKv = num("$arch.attention.head_count_kv"),
            hasChatTemplate = (kv["tokenizer.chat_template"] as? String)?.isNotBlank() == true,
            tensorCount = tensorCount,
            parameterCount = params,
            fileBytes = fileBytes,
        )
    }

    private fun le32(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int

    private class LeReader(private val s: DataInputStream) {
        private val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        private fun fill(n: Int) { buf.clear(); s.readFully(buf.array(), 0, n); buf.limit(n) }
        fun u8(): Int { fill(1); return buf.get(0).toInt() and 0xFF }
        fun u16(): Int { fill(2); return buf.getShort(0).toInt() and 0xFFFF }
        fun u32(): Long { fill(4); return buf.getInt(0).toLong() and 0xFFFFFFFFL }
        fun u64(): Long { fill(8); return buf.getLong(0) }
        fun f32(): Float { fill(4); return buf.getFloat(0) }
        fun f64(): Double { fill(8); return buf.getDouble(0) }
        fun skip(n: Long) {
            var left = n
            while (left > 0) {
                val k = s.skip(left)
                if (k <= 0) { if (s.read() < 0) throw EOFException(); left-- } else left -= k
            }
        }
        fun str(): String {
            val len = u64()
            if (len < 0 || len > 64L * 1024 * 1024) throw GgufFormatException("Corrupt string in header.")
            val b = ByteArray(len.toInt()); s.readFully(b); return String(b, Charsets.UTF_8)
        }
        fun skipStr() { val len = u64(); if (len < 0) throw GgufFormatException("Corrupt string."); skip(len) }

        /** Reads one value of GGUF type [type]; arrays are skipped (returned as null) unless tiny. */
        fun value(type: Int, keep: Boolean): Any? = when (type) {
            0 -> u8(); 1 -> u8().toByte().toInt(); 2 -> u16(); 3 -> u16().toShort().toInt()
            4 -> u32(); 5 -> u32().toInt(); 6 -> f32(); 7 -> u8() != 0
            8 -> if (keep) str() else { skipStr(); null }
            9 -> {
                val elemType = u32().toInt()
                val count = u64()
                when (elemType) {
                    8 -> { var i = 0L; while (i < count) { skipStr(); i++ } }
                    0, 1, 7 -> skip(count)
                    2, 3 -> skip(count * 2)
                    4, 5, 6 -> skip(count * 4)
                    10, 11, 12 -> skip(count * 8)
                    else -> throw GgufFormatException("Unsupported array type $elemType.")
                }
                null
            }
            10 -> u64(); 11 -> u64(); 12 -> f64()
            else -> throw GgufFormatException("Unknown metadata type $type.")
        }
    }
}

/** Rough RAM needed to run a model: mapped weights + KV cache (f16) + compute buffers. */
object MemoryEstimator {
    fun bytes(info: GgufInfo, nCtx: Int): Long {
        val layers = info.blockCount ?: 24
        val embd = info.embeddingLength ?: 1024
        val heads = info.headCount ?: 16
        val kvHeads = info.headCountKv ?: heads
        val kvDim = embd.toLong() / heads.coerceAtLeast(1) * kvHeads
        val kvCache = 2L * layers * nCtx * kvDim * 2
        val compute = 48L * 1024 * 1024 + nCtx.toLong() * embd * 8
        return info.fileBytes + kvCache + compute
    }

    fun format(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        else -> "%d MB".format(bytes / (1L shl 20))
    }
}
