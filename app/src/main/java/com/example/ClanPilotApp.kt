package com.example

import android.app.Application
import com.example.capture.FrameBuffer
import com.example.data.SettingsRepository
import com.example.data.TemplateStore
import com.example.engine.BotEngine
import com.example.engine.BotLogger
import com.example.input.InputController
import com.example.vision.VisionEngine

class ClanPilotApp : Application() {

    lateinit var logger: BotLogger
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var templateStore: TemplateStore
        private set
    lateinit var frameBuffer: FrameBuffer
        private set
    lateinit var visionEngine: VisionEngine
        private set
    lateinit var inputController: InputController
        private set
    lateinit var botEngine: BotEngine
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        logger = BotLogger()
        settingsRepository = SettingsRepository(this)
        templateStore = TemplateStore(this)
        frameBuffer = FrameBuffer()
        visionEngine = VisionEngine(templateStore)
        inputController = InputController(this, logger)
        botEngine = BotEngine(
            context = this,
            frameBuffer = frameBuffer,
            vision = visionEngine,
            input = inputController,
            templateStore = templateStore,
            logger = logger,
        )
    }

    companion object {
        lateinit var instance: ClanPilotApp
            private set
    }
}
