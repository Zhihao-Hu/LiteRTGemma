package com.example.litertgemma.model

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

class ModelManager(private val context: Context) {

    private var engine: Engine? = null
    private var currentModel: ModelInfo? = null

    suspend fun initialize(model: ModelInfo): Result<Engine> {
        return withContext(Dispatchers.IO) {
            try {
                // 1. 深度清理旧引擎
                close()
                System.gc()
                System.runFinalization()
                delay(1000) // 增加延迟，确保 Native 资源释放更彻底

                val modelPath = model.localPath(context)
                val modelCacheDir = File(context.cacheDir, model.id).apply { mkdirs() }

                // 2. 内存预检并计算安全上下文
                val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val memInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memInfo)
                val totalMemGB = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
                val availMemGB = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
                
                Log.d(TAG, "Memory Check: Total=%.1fGB, Avail=%.1fGB".format(totalMemGB, availMemGB))

                // 根据可用内存动态缩减上下文长度
                var safeMaxTokens = model.maxTokens
                if (availMemGB < 3.0) {
                    safeMaxTokens = 2048
                } else if (availMemGB < 5.0) {
                    safeMaxTokens = 4096
                } else if (availMemGB < 7.0) {
                    safeMaxTokens = 8192
                }

                // 3. 执行加载逻辑
                // 核心修复：12B 模型必须使用 GPU。我们不再强制将其降级为 CPU 以避免约束冲突报错。
                Log.d(TAG, "Initializing ${model.displayName} on GPU with $safeMaxTokens tokens")
                
                val gpuConfig = EngineConfig(
                    modelPath = modelPath,
                    backend = Backend.GPU(),
                    maxNumTokens = safeMaxTokens,
                    cacheDir = modelCacheDir.absolutePath
                )

                val eng = Engine(gpuConfig)
                try {
                    eng.initialize()
                } catch (e: Exception) {
                    // 如果 GPU 加载失败，只有在非 12B 模型且不是约束错误时才尝试 CPU
                    if (model.id != "gemma4-12b" && e.message?.contains("constraint mismatch") != true) {
                        Log.w(TAG, "GPU failed, attempting CPU fallback: ${e.message}")
                        val cpuConfig = EngineConfig(
                            modelPath = modelPath,
                            backend = Backend.CPU(),
                            maxNumTokens = minOf(safeMaxTokens, 2048),
                            cacheDir = modelCacheDir.absolutePath
                        )
                        val cpuEng = Engine(cpuConfig)
                        cpuEng.initialize()
                        engine = cpuEng
                        currentModel = model
                        return@withContext Result.success(cpuEng)
                    } else {
                        // 12B 或明确要求 GPU 的模型失败，抛出经过转换的友好错误
                        val errorDetail = when {
                            e.message?.contains("constraint mismatch") == true -> "模型约束错误：此模型文件仅支持 GPU 运行，请确保设备支持 OpenCL/Vulkan。"
                            e.message?.contains("RESOURCE_EXHAUSTED") == true -> "显存耗尽：系统无法为 12B 模型分配足够的连续显存，请关闭后台应用后再试。"
                            else -> e.message ?: "模型初始化失败"
                        }
                        throw Exception(errorDetail)
                    }
                }
                
                engine = eng
                currentModel = model
                Log.d(TAG, "${model.displayName} initialized on GPU")
                Result.success(eng)
            } catch (e: Exception) {
                Log.e(TAG, "Initialization failed", e)
                Result.failure(e)
            }
        }
    }

    fun getEngine(): Engine? = engine

    fun getActualBackend(): String {
        return if (engine != null) "GPU 加速" else "None"
    }

    fun close() {
        try {
            engine?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing engine", e)
        } finally {
            engine = null
            currentModel = null
            System.gc()
        }
    }

    companion object {
        private const val TAG = "ModelManager"
    }
}
