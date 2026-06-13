package com.example.litertgemma.model

import android.content.Context
import java.io.File

data class ModelInfo(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeGB: Double,
    val minRamGB: Double,
    val description: String,
    val maxTokens: Int = 2048
) {
    fun localPath(context: Context): String =
        File(context.getExternalFilesDir(null), "models/$fileName").absolutePath

    fun isDownloaded(context: Context): Boolean {
        val file = File(localPath(context))
        return file.exists() && file.length() > 500_000_000L
    }

    companion object {
        val GEMMA_4_12B = ModelInfo(
            id = "gemma4-12b",
            displayName = "Gemma 4 12B",
            fileName = "gemma-4-12B-it.litertlm",
            downloadUrl = "https://hf-mirror.com/litert-community/gemma-4-12B-it-litert-lm/resolve/main/gemma-4-12B-it.litertlm",
            sizeGB = 6.7,
            minRamGB = 12.0,
            description = "旗舰推理 · 32K 上下文 (按需加载)",
            maxTokens = 32768
        )

        val GEMMA_4_E4B = ModelInfo(
            id = "gemma4-e4b",
            displayName = "Gemma 4 E4B",
            fileName = "gemma-4-E4B-it.litertlm",
            downloadUrl = "https://hf-mirror.com/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
            sizeGB = 3.65,
            minRamGB = 8.0,
            description = "轻量快速 · 32K 上下文",
            maxTokens = 32768
        )

        val ALL = listOf(GEMMA_4_12B, GEMMA_4_E4B)
    }
}
