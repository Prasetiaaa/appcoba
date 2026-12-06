package com.instasaver.id

import android.app.Application
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class InstaSaverApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@InstaSaverApplication)
                FFmpeg.getInstance().init(this@InstaSaverApplication)
                _engineState.value = EngineState.Ready
            } catch (e: Exception) {
                Log.e("InstaSaverApp", "Gagal menginisialisasi engine unduhan", e)
                _engineState.value = EngineState.Error(
                    e.localizedMessage ?: "Gagal memuat komponen pengunduh."
                )
            }
        }
    }

    sealed interface EngineState {
        data object Loading : EngineState
        data object Ready : EngineState
        data class Error(val message: String) : EngineState
    }

    companion object {
        private val _engineState = MutableStateFlow<EngineState>(EngineState.Loading)
        val engineState: StateFlow<EngineState> = _engineState
    }
}
