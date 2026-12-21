package com.jarvis.assistant.ai

/**
 * Thin JNI surface over llama.cpp (see app/src/main/cpp/jarvis_llm.cpp). Not thread-safe:
 * [LlmEngine] serialises all calls. Contains no Android imports so it can be exercised on a JVM.
 */
object LlamaBridge {
    fun interface TokenCallback {
        /** Receives UTF-8 bytes that always end on a complete character. */
        fun onToken(bytes: ByteArray)
    }

    @Volatile private var libraryLoaded = false
    @Volatile private var backendReady = false

    /** Loads libjarvis_llm.so. Returns an error message, or null on success. */
    @Synchronized
    fun loadLibrary(loader: () -> Unit = { System.loadLibrary("jarvis_llm") }): String? {
        if (libraryLoaded) return null
        return try {
            loader()
            libraryLoaded = true
            null
        } catch (e: UnsatisfiedLinkError) {
            "The on-device AI library isn't available for this phone's processor (${e.message})."
        }
    }

    /** [nativeLibDir] is where the per-CPU ggml backend variants live (applicationInfo.nativeLibraryDir). */
    @Synchronized
    fun init(nativeLibDir: String) {
        check(libraryLoaded) { "native library not loaded" }
        if (!backendReady) { nativeInit(nativeLibDir); backendReady = true }
    }

    val isReady: Boolean get() = libraryLoaded && backendReady

    external fun nativeInit(nativeLibDir: String)
    external fun nativeSystemInfo(): String
    external fun nativeLoad(path: String, nCtx: Int, nThreads: Int): String
    external fun nativeModelInfo(): String
    external fun nativeCancel()
    external fun nativeUnload()
    external fun nativeGenerate(
        roles: Array<String>,
        contents: Array<String>,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float,
        seed: Int,
        callback: TokenCallback,
    ): String
}
