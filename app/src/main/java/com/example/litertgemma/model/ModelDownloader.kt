package com.example.litertgemma.model

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DownloadState(
    val modelId: String = "",
    val progress: Int = 0,
    val statusText: String = "",
    val isDownloading: Boolean = false,
    val isComplete: Boolean = false,
    val error: String? = null
)

class ModelDownloader(private val context: Context) {

    private val _downloadState = MutableStateFlow(DownloadState())
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var downloadJob: Job? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun startDownload(model: ModelInfo) {
        if (_downloadState.value.isDownloading) {
            Log.w(TAG, "Download already in progress")
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            try {
                performDownload(model)
            } catch (e: CancellationException) {
                Log.i(TAG, "Download cancelled")
                _downloadState.value = DownloadState(statusText = "下载已取消")
            } catch (e: Exception) {
                Log.e(TAG, "Download failed: ${e.message}", e)
                _downloadState.value = DownloadState(
                    modelId = model.id,
                    statusText = "下载失败: ${e.message}",
                    error = e.message
                )
            }
        }
    }

    private suspend fun performDownload(model: ModelInfo) {
        val externalDir = context.getExternalFilesDir(null) ?: throw IOException("外部存储不可用")
        val modelDir = File(externalDir, "models").apply { mkdirs() }
        val targetFile = File(modelDir, model.fileName)
        val tmpFile = File(modelDir, model.fileName + ".tmp")

        if (model.isDownloaded(context)) {
            _downloadState.value = DownloadState(modelId = model.id, progress = 100, isComplete = true)
            return
        }

        _downloadState.value = DownloadState(modelId = model.id, statusText = "正在连接…", isDownloading = true)

        val request = Request.Builder()
            .url(model.downloadUrl)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

        Log.d(TAG, "Connecting to ${model.downloadUrl}")
        
        withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")

                val body = response.body ?: throw IOException("Empty body")
                val contentLength = body.contentLength()
                Log.d(TAG, "Connected. Content-Length: $contentLength")

                tmpFile.delete()
                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var totalRead = 0L
                        var lastUpdate = 0L

                        while (true) {
                            yield() // Check for cancellation
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            totalRead += read

                            val now = System.currentTimeMillis()
                            if (now - lastUpdate > 500) {
                                lastUpdate = now
                                val progress = if (contentLength > 0) (totalRead * 100 / contentLength).toInt() else 0
                                _downloadState.value = _downloadState.value.copy(
                                    progress = progress,
                                    statusText = "${formatSize(totalRead)} / ${formatSize(contentLength)}"
                                )
                            }
                        }
                    }
                }

                if (tmpFile.renameTo(targetFile)) {
                    Log.d(TAG, "Download finished and renamed")
                    _downloadState.value = DownloadState(
                        modelId = model.id,
                        progress = 100,
                        isComplete = true,
                        statusText = "下载完成"
                    )
                } else {
                    throw IOException("Failed to save model file")
                }
            }
        }
    }

    fun stop() {
        downloadJob?.cancel()
    }

    fun getDownloadedModels(): List<ModelInfo> =
        ModelInfo.ALL.filter { it.isDownloaded(context) }

    private fun formatSize(bytes: Long): String {
        return when {
            bytes <= 0 -> "未知"
            bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
            bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
            else -> "$bytes B"
        }
    }

    companion object {
        private const val TAG = "ModelDownloader"
    }
}
