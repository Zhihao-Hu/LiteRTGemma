package com.example.litertgemma.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.litertgemma.model.DownloadState
import com.example.litertgemma.model.ModelInfo
import com.example.litertgemma.viewmodel.ChatMessage
import com.example.litertgemma.viewmodel.ChatUiState
import com.example.litertgemma.viewmodel.ChatViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: ChatViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = uiState.currentModel?.displayName ?: "Gemma",
                                fontWeight = FontWeight.Bold
                            )
                            if (uiState.downloadedModels.size > 1 && uiState.isModelReady) {
                                IconButton(
                                    onClick = { viewModel.toggleModelPicker() },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ArrowDropDown,
                                        contentDescription = "切换模型",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        if (uiState.statusText.isNotEmpty()) {
                            Text(
                                text = uiState.statusText,
                                fontSize = 12.sp,
                                color = if (uiState.isModelReady) Color(0xFF4CAF50)
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (uiState.isModelReady) {
                        IconButton(onClick = { viewModel.clearChat() }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "清空对话")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // 模型选择器弹出层
            if (uiState.showModelPicker) {
                ModelPickerSheet(
                    models = ModelInfo.ALL,
                    downloadedModels = uiState.downloadedModels,
                    currentModel = uiState.currentModel,
                    onSelectModel = { viewModel.switchModel(it) },
                    onDownloadModel = { viewModel.downloadModel(it) },
                    onDismiss = { viewModel.toggleModelPicker() }
                )
            }

            // RAM 警告
            uiState.ramWarning?.let { warning ->
                Surface(modifier = Modifier.fillMaxWidth(), color = Color(0xFFFFF3E0)) {
                    Text(
                        text = warning,
                        modifier = Modifier.padding(12.dp),
                        fontSize = 13.sp,
                        color = Color(0xFFE65100)
                    )
                }
            }

            // 错误
            uiState.error?.let { error ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 13.sp
                    )
                }
            }

            // 主内容区
            Box(modifier = Modifier.weight(1f)) {
                when {
                    // 下载中
                    uiState.downloadState?.isDownloading == true -> {
                        DownloadProgressView(uiState.downloadState!!, viewModel::cancelDownload)
                    }
                    // 未就绪且无加载任务
                    !uiState.isModelReady && !uiState.isLoading -> {
                        ModelSelectionScreen(
                            models = ModelInfo.ALL,
                            downloadedModels = uiState.downloadedModels,
                            onAction = { model ->
                                if (uiState.downloadedModels.any { it.id == model.id }) {
                                    viewModel.loadModel(model)
                                } else {
                                    viewModel.downloadModel(model)
                                }
                            }
                        )
                    }
                    // 正在加载模型
                    uiState.isLoading && !uiState.isModelReady && uiState.currentModel != null -> {
                        LoadingScreen(uiState.statusText)
                    }
                    // 聊天中
                    uiState.isModelReady -> {
                        ChatMessages(uiState.messages)
                    }
                    // 其他
                    else -> {
                        LoadingScreen(uiState.statusText)
                    }
                }
            }

            // 输入栏
            if (uiState.isModelReady) {
                InputBar(
                    enabled = !uiState.isLoading || uiState.isGenerating,
                    isGenerating = uiState.isGenerating,
                    onSend = { viewModel.sendMessage(it) },
                    onStop = { viewModel.stopGeneration() }
                )
            }
        }
    }
}

// ── 模型选择页 ──

@Composable
private fun ModelSelectionScreen(
    models: List<ModelInfo>,
    downloadedModels: List<ModelInfo>,
    onAction: (ModelInfo) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Text(
                text = if (downloadedModels.isEmpty()) "开始使用" else "选择模型",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (downloadedModels.isEmpty()) "请先下载一个 AI 模型（约 3-7 GB）" else "点击已下载的模型开始运行",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        items(models) { model ->
            val isDownloaded = downloadedModels.any { it.id == model.id }
            ModelCard(
                model = model,
                isDownloaded = isDownloaded,
                isCurrent = false,
                onAction = onAction
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

// ── 模型选择器弹出 ──

@Composable
private fun ModelPickerSheet(
    models: List<ModelInfo>,
    downloadedModels: List<ModelInfo>,
    currentModel: ModelInfo?,
    onSelectModel: (ModelInfo) -> Unit,
    onDownloadModel: (ModelInfo) -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("选择模型", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            models.forEach { model ->
                val isDownloaded = downloadedModels.any { it.id == model.id }
                val isCurrent = model.id == currentModel?.id

                ModelCard(
                    model = model,
                    isDownloaded = isDownloaded,
                    isCurrent = isCurrent,
                    onAction = {
                        if (isDownloaded) onSelectModel(model)
                        else onDownloadModel(model)
                    },
                    compact = true
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

// ── 模型卡片 ──

@Composable
private fun ModelCard(
    model: ModelInfo,
    isDownloaded: Boolean,
    isCurrent: Boolean,
    onAction: (ModelInfo) -> Unit,
    compact: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isCurrent)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (compact) 12.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isDownloaded) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                contentDescription = null,
                tint = if (isDownloaded) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (compact) 24.dp else 32.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = model.displayName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 14.sp else 16.sp
                )
                Text(
                    text = model.description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = { onAction(model) },
                modifier = Modifier.height(if (compact) 32.dp else 36.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Text(if (isDownloaded) "加载" else "下载", fontSize = 12.sp)
            }
        }
    }
}

// ── 下载进度 ──

@Composable
private fun DownloadProgressView(state: DownloadState, onCancel: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            progress = { state.progress / 100f },
            modifier = Modifier.size(64.dp),
            strokeWidth = 6.dp
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text("正在下载模型", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(state.statusText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(32.dp))
        OutlinedButton(onClick = onCancel) { Text("取消下载") }
    }
}

// ── 加载中 ──

@Composable
private fun LoadingScreen(statusText: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Spacer(modifier = Modifier.height(24.dp))
        Text(statusText, style = MaterialTheme.typography.bodyLarge)
    }
}

// ── 聊天消息 ──

@Composable
private fun ChatMessages(messages: List<ChatMessage>) {
    val listState = rememberLazyListState()

    // 监控消息数量或最后一条消息的长度变化，实现流式输出时的自动随动
    val lastMessageTextLength = messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(messages.size, lastMessageTextLength) {
        if (messages.isNotEmpty()) {
            // 使用 scrollBy 或 scrollToItem 确保始终看到最底部
            listState.scrollToItem(messages.size - 1)
        }
    }

    if (messages.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("发送消息开始对话", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        itemsIndexed(
            items = messages,
            key = { index, _ -> "msg_$index" } // 极简 Key，确保稳定
        ) { index, msg ->
            MessageBubble(msg, isLast = index == messages.size - 1)
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, isLast: Boolean) {
    val isUser = message.role == "user"
    
    // 使用 Column 包装以确保布局稳定
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Text(
            text = if (isUser) "You" else "Gemma",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(bottom = 4.dp, start = 4.dp, end = 4.dp)
        )
        
        // 核心：移除复杂的 Surface 阴影和过度渲染，改用简单的 Background + Clip
        Box(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(
                    topStart = 16.dp, topEnd = 16.dp,
                    bottomStart = if (isUser) 16.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 16.dp
                ))
                .background(
                    if (isUser) MaterialTheme.colorScheme.primaryContainer 
                    else MaterialTheme.colorScheme.secondaryContainer
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            // 使用 remember 缓存文本，减少重绘压力
            val textContent = remember(message.text, message.isStreaming) {
                if (message.isStreaming) "${message.text} ▊" else message.text
            }
            
            Text(
                text = textContent.ifEmpty { "…" },
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer 
                        else MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

// ── 输入栏 ──

@Composable
private fun InputBar(
    enabled: Boolean,
    isGenerating: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit
) {
    var text by remember { mutableStateOf("") }

    Surface(tonalElevation = 2.dp, shadowElevation = 4.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("输入消息…") },
                enabled = enabled && !isGenerating,
                maxLines = 4,
                shape = RoundedCornerShape(24.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = {
                    if (isGenerating) {
                        onStop()
                    } else if (text.isNotBlank()) {
                        onSend(text)
                        text = ""
                    }
                },
                enabled = enabled && (isGenerating || text.isNotBlank()),
                modifier = Modifier
                    .background(
                        if (isGenerating) MaterialTheme.colorScheme.error
                        else if (text.isNotBlank()) MaterialTheme.colorScheme.primary 
                        else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Default.Stop 
                                  else Icons.AutoMirrored.Filled.Send, 
                    contentDescription = if (isGenerating) "停止生成" else "发送",
                    tint = if (isGenerating) MaterialTheme.colorScheme.onError
                           else if (text.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
