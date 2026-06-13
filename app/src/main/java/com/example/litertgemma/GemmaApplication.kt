package com.example.litertgemma

import android.app.Application
import android.util.Log
import com.example.litertgemma.model.ModelDownloader
import com.example.litertgemma.model.ModelManager

class GemmaApplication : Application() {

    lateinit var modelManager: ModelManager
        private set

    lateinit var modelDownloader: ModelDownloader
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        modelManager = ModelManager(this)
        modelDownloader = ModelDownloader(this)
        Log.d(TAG, "Application initialized, modelManager created")
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_COMPLETE) {
            Log.e(TAG, "Detected CRITICAL memory pressure: $level. Notifying manager...")
            // 这里可以尝试调用模型管理器的紧急释放逻辑
            // modelManager.close() // 极端情况下可以考虑自动关闭引擎
        }
    }

    companion object {
        private const val TAG = "GemmaApplication"

        lateinit var instance: GemmaApplication
            private set
    }
}
