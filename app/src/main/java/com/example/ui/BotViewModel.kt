package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ClanPilotApp
import com.example.input.BotAccessibilityService
import com.example.model.BotSettings
import com.example.model.BotTelemetry
import com.example.model.LogEntry
import com.example.model.ResolutionStatus
import com.example.model.TemplateManifest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BotViewModel : ViewModel() {

    private val app = ClanPilotApp.instance
    private val settingsRepo = app.settingsRepository
    private val templateStore = app.templateStore
    private val botEngine = app.botEngine
    private val logger = app.logger

    val settings: StateFlow<BotSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, BotSettings())

    val telemetry: StateFlow<BotTelemetry> = botEngine.telemetry
    val logs: StateFlow<List<LogEntry>> = logger.entries
    val manifest: StateFlow<TemplateManifest> = templateStore.manifest
    val isCapturing: StateFlow<Boolean> = app.frameBuffer.isCapturing
    val captureResolution: StateFlow<Pair<Int, Int>> = app.frameBuffer.lastResolution
    val isAccessibilityConnected: StateFlow<Boolean> = BotAccessibilityService.isConnected

    private val _resolutionStatus = MutableStateFlow(templateStore.getResolutionStatus())
    val resolutionStatus: StateFlow<ResolutionStatus> = _resolutionStatus.asStateFlow()

    init {
        viewModelScope.launch {
            settings.collect { latest ->
                botEngine.updateSettings(latest)
            }
        }
        viewModelScope.launch {
            manifest.collect {
                _resolutionStatus.value = templateStore.getResolutionStatus()
            }
        }
    }

    fun refreshStatus() {
        templateStore.reload()
        _resolutionStatus.value = templateStore.getResolutionStatus()
    }

    fun startBot() {
        botEngine.start(settings.value)
    }

    fun stopBot() {
        botEngine.stop("تم الإيقاف من لوحة التحكم")
    }

    fun updateSettings(transform: (BotSettings) -> BotSettings) {
        val next = transform(settings.value)
        botEngine.updateSettings(next)
        viewModelScope.launch {
            settingsRepo.save(next)
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            settingsRepo.resetDefaults()
        }
    }

    fun deleteTemplate(name: String) {
        templateStore.deleteTemplate(name)
    }

    fun clearLogs() {
        logger.clear()
    }

    fun getTemplateStoragePath(): String = templateStore.getStoragePath()
}
