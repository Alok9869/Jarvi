package com.jarvis.assistant.ai

/**
 * Optional downloads, all from the model publishers' own (or a widely used quantiser's) Hugging
 * Face repositories. Every download is checked against the SHA-256 pinned here (recorded by CI
 * from the files' Hugging Face LFS metadata) and must parse as GGUF; the user can also
 * import any compatible GGUF file instead.
 */
data class CatalogModel(
    val id: String,
    val name: String,
    val params: String,
    val quant: String,
    val url: String,
    val approxBytes: Long,
    val sha256: String?,
    val license: String,
    val publisher: String,
    val note: String,
) {
    val fileName: String get() = url.substringAfterLast('/')
}

object ModelCatalog {
    val models = listOf(
        CatalogModel(
            id = "qwen2.5-0.5b-q4km", name = "Qwen2.5 0.5B Instruct", params = "0.5B", quant = "Q4_K_M",
            url = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            approxBytes = 491_400_032L, sha256 = "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db", license = "Apache-2.0", publisher = "Qwen (Alibaba)",
            note = "Fastest. Good for short answers on any mid-range phone.",
        ),
        CatalogModel(
            id = "llama3.2-1b-q4km", name = "Llama 3.2 1B Instruct", params = "1.2B", quant = "Q4_K_M",
            url = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            approxBytes = 807_694_464L, sha256 = "6f85a640a97cf2bf5b8e764087b1e83da0fdb51d7c9fab7d0fece9385611df83", license = "Llama 3.2 Community License", publisher = "Meta (quantised by bartowski)",
            note = "Balanced speed and quality.",
        ),
        CatalogModel(
            id = "qwen2.5-1.5b-q4km", name = "Qwen2.5 1.5B Instruct", params = "1.5B", quant = "Q4_K_M",
            url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            approxBytes = 1_117_320_736L, sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", license = "Apache-2.0", publisher = "Qwen (Alibaba)",
            note = "Better reasoning and tool use; needs ~2 GB free RAM.",
        ),
        CatalogModel(
            id = "llama3.2-3b-q4km", name = "Llama 3.2 3B Instruct", params = "3.2B", quant = "Q4_K_M",
            url = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            approxBytes = 2_019_377_696L, sha256 = "6c1a2b41161032677be168d354123594c0e6e67d2b9227c84f296ad037c728ff", license = "Llama 3.2 Community License", publisher = "Meta (quantised by bartowski)",
            note = "Best quality here; slow and needs ~3 GB free RAM. 8 GB phones only.",
        ),
    )
}
