package com.example.litertgemma.viewmodel

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.litertgemma.GemmaApplication
import com.example.litertgemma.model.*
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMessage(
    val role: String,
    val text: String,
    val isStreaming: Boolean = false
)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isLoading: Boolean = false,
    val isModelReady: Boolean = false,
    val currentModel: ModelInfo? = null,
    val downloadedModels: List<ModelInfo> = emptyList(),
    val statusText: String = "准备中…",
    val ramWarning: String? = null,
    val error: String? = null,
    val downloadState: DownloadState? = null,
    val showModelPicker: Boolean = false,
    val isGenerating: Boolean = false
)

class ChatViewModel : ViewModel() {

    private val app = GemmaApplication.instance
    private val modelManager = app.modelManager
    private val downloader = app.modelDownloader

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var conversation: Conversation? = null
    private var inferenceJob: kotlinx.coroutines.Job? = null

    init {
        checkRamAndStart()
    }

    private fun checkRamAndStart() {
        val activityManager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val totalMemGB = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)

        Log.d(TAG, "Device total RAM: %.1f GB".format(totalMemGB))

        // 监听下载状态
        viewModelScope.launch {
            downloader.downloadState.collect { state ->
                _uiState.update { it.copy(downloadState = state) }
                if (state.isComplete) {
                    val downloaded = downloader.getDownloadedModels()
                    _uiState.update { it.copy(downloadedModels = downloaded) }
                }
            }
        }

        // 刷新已下载模型列表
        val downloaded = downloader.getDownloadedModels()
        _uiState.update { it.copy(downloadedModels = downloaded) }

        // 如果没有任何模型已下载且没有正在下载，显示下载页面
        if (downloaded.isEmpty() && !downloader.downloadState.value.isDownloading) {
            _uiState.update { it.copy(statusText = "请下载一个模型以开始") }
            return
        }

        // 如果正在下载且无可用模型
        if (downloaded.isEmpty() && downloader.downloadState.value.isDownloading) {
            _uiState.update { it.copy(statusText = "等待下载完成…") }
            return
        }

        _uiState.update { it.copy(statusText = "请选择模型开始加载") }
    }

    // ── 模型加载 ──

    fun loadModel(model: ModelInfo) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    statusText = "正在加载 ${model.displayName}…",
                    isLoading = true,
                    currentModel = model,
                    ramWarning = null
                )
            }

            // 内存预警检查
            val activityManager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memInfo)
            val totalMemGB = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            
            if (model.id == "gemma4-12b") {
                if (totalMemGB < 11.5) {
                    _uiState.update { it.copy(ramWarning = "严重警告：设备内存不足 12GB，12B 模型加载极可能失败或闪退。") }
                } else if (totalMemGB < 15.5) {
                    _uiState.update { it.copy(ramWarning = "提示：由于内存限制，12B 模型的上下文已动态调整至 8K 以保证稳定运行。") }
                }
            }

            // 前台服务提权
            val serviceIntent = ModelLoadService.createIntent(
                app,
                "正在加载 AI 模型",
                "${model.displayName} 正在加载到内存，请稍候…"
            )
            app.startForegroundService(serviceIntent)
            System.gc()
            System.runFinalization()

            val result = modelManager.initialize(model)

            app.stopService(Intent(app, ModelLoadService::class.java))

            result.onSuccess { engine ->
                Log.d(TAG, "${model.displayName} ready")
                conversation = engine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(
                            Content.Text("你是一个有帮助性且准确的 AI 助手。请用中文回答。")
                        ),
                        samplerConfig = SamplerConfig(
                            topK = 40,
                            topP = 0.95,
                            temperature = 0.7
                        )
                    )
                )

                _uiState.update {
                    it.copy(
                        isModelReady = true,
                        isLoading = false,
                        messages = emptyList(),
                        statusText = "模型就绪 · ${modelManager.getActualBackend()}",
                        error = null,
                        showModelPicker = false
                    )
                }

                warmUpEngine()
            }.onFailure { e ->
                Log.e(TAG, "Init ${model.displayName} failed", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isModelReady = false,
                        statusText = "加载失败",
                        error = e.message
                    )
                }
            }
        }
    }

    private suspend fun warmUpEngine() {
        try {
            withContext(Dispatchers.IO) {
                conversation?.sendMessageAsync("你好")?.collect { /* 丢弃 */ }
            }
            Log.d(TAG, "Warmup done")
        } catch (e: Exception) {
            Log.w(TAG, "Warmup failed (non-fatal): ${e.message}")
        }
    }

    // ── 模型切换 ──

    fun switchModel(model: ModelInfo) {
        if (model.id == _uiState.value.currentModel?.id && _uiState.value.isModelReady) {
            _uiState.update { it.copy(showModelPicker = false) }
            return
        }

        Log.d(TAG, "Switching to ${model.displayName}")
        modelManager.close()
        conversation = null
        _uiState.update { it.copy(isModelReady = false, messages = emptyList()) }
        loadModel(model)
    }

    fun downloadModel(model: ModelInfo) {
        _uiState.update { it.copy(error = null) }
        ModelDownloadService.start(app, model.id)
        downloader.startDownload(model)
    }

    fun cancelDownload() {
        downloader.stop()
        ModelDownloadService.stop(app)
        _uiState.update { it.copy(downloadState = null) }
    }

    // ── 对话 ──

    fun sendMessage(text: String) {
        val conv = conversation ?: run {
            _uiState.update { it.copy(error = "模型尚未就绪") }
            return
        }

        if (text.isBlank()) return

        val userMsg = ChatMessage(role = "user", text = text)
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isLoading = true,
                isGenerating = true,
                error = null
            )
        }

        val assistantMsg = ChatMessage(role = "assistant", text = "", isStreaming = true)
        _uiState.update { it.copy(messages = it.messages + assistantMsg) }

        inferenceJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                var lastUpdateMs = 0L
                // 用于在协程内累积增量文本，避免频繁读取 State 导致竞争
                var accumulatedText = ""
                
                conv.sendMessageAsync(text).collect { message ->
                    val deltaText = message.contents.contents
                        .filterIsInstance<Content.Text>()
                        .joinToString("") { it.text }

                    accumulatedText += deltaText

                    // 节流更新 UI：每 60ms 更新一次，保证流畅度且不超载
                    val now = System.currentTimeMillis()
                    if (now - lastUpdateMs < 60) return@collect
                    lastUpdateMs = now

                    _uiState.update { state ->
                        val updated = state.messages.toMutableList()
                        val lastIdx = updated.lastIndex
                        if (lastIdx >= 0 && updated[lastIdx].role == "assistant") {
                            updated[lastIdx] = updated[lastIdx].copy(
                                text = accumulatedText, 
                                isStreaming = true
                            )
                        }
                        state.copy(messages = updated)
                    }
                }

                // 流结束，确保最终文本完整并关闭流状态
                _uiState.update { state ->
                    val updated = state.messages.toMutableList()
                    val lastIdx = updated.lastIndex
                    if (lastIdx >= 0 && updated[lastIdx].role == "assistant") {
                        updated[lastIdx] = updated[lastIdx].copy(
                            text = accumulatedText,
                            isStreaming = false
                        )
                    }
                    state.copy(messages = updated, isLoading = false, isGenerating = false)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    Log.d(TAG, "Inference cancelled")
                    _uiState.update { state ->
                        val updated = state.messages.toMutableList()
                        if (updated.lastOrNull()?.role == "assistant") {
                            updated[updated.lastIndex] = updated.last().copy(isStreaming = false)
                        }
                        state.copy(messages = updated, isLoading = false, isGenerating = false)
                    }
                } else {
                    Log.e(TAG, "Inference error", e)
                    _uiState.update { state ->
                        val updated = state.messages.toMutableList()
                        if (updated.lastOrNull()?.role == "assistant") updated.removeAt(updated.lastIndex)
                        state.copy(messages = updated, isLoading = false, isGenerating = false, error = "推理失败: ${e.message}")
                    }
                }
            }
        }
    }

    fun stopGeneration() {
        inferenceJob?.cancel()
        inferenceJob = null
    }

    fun toggleModelPicker() {
        _uiState.update {
            it.copy(showModelPicker = !it.showModelPicker)
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun clearChat() {
        Log.d(TAG, "Clearing chat history...")
        // 1. 停止当前生成任务
        stopGeneration()
        
        // 2. 立即清空 UI 状态，确保界面立即响应
        _uiState.update { 
            it.copy(
                messages = emptyList(), 
                isGenerating = false, 
                isLoading = false,
                error = null
            ) 
        }
        
        // 3. 在 IO 线程重置引擎对话上下文（这涉及 Native 操作，耗时较长）
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val engine = modelManager.getEngine()
                if (engine != null) {
                    conversation = engine.createConversation(
                        ConversationConfig(
                            systemInstruction = Contents.of(
                                Content.Text("你是一个有帮助性且准确的 AI 助手。请用中文回答。")
                            ),
                            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.7)
                        )
                    )
                    Log.d(TAG, "Native conversation context reset done")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Reset conversation failed", e)
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(error = "重置对话失败: ${e.message}") }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        modelManager.close()
    }

    companion object {
        private const val TAG = "ChatViewModel"
    }
}
