package com.example.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import com.example.capture.FrameBuffer
import com.example.data.TemplateStore
import com.example.input.BotAccessibilityService
import com.example.input.InputController
import com.example.model.AttackStrategy
import com.example.model.BotSettings
import com.example.model.BotState
import com.example.model.BotTelemetry
import com.example.model.LogLevel
import com.example.model.RequiredTemplates
import com.example.vision.VisionEngine
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Explicit 11-state finite state machine controlling Clash of Clans automation.
 * Every state defines: entry condition, action, timeout, exit condition, and retry limit.
 */
class BotEngine(
    private val context: Context,
    private val frameBuffer: FrameBuffer,
    private val vision: VisionEngine,
    private val input: InputController,
    private val templateStore: TemplateStore,
    private val logger: BotLogger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var activeSettings: BotSettings = BotSettings()
    private var receiverRegistered = false

    private val _telemetry = MutableStateFlow(BotTelemetry())
    val telemetry: StateFlow<BotTelemetry> = _telemetry.asStateFlow()

    private var stateEnteredMs: Long = 0L
    private var stateRetryCount: Int = 0
    private var searchAttempts: Int = 0
    private var battlesCompleted: Int = 0
    private var nextBreakAtMs: Long = 0L
    private var breakEndsAtMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                stop("تم إطفاء الشاشة — إيقاف أمان تلقائي")
            }
        }
    }

    fun updateSettings(settings: BotSettings) {
        activeSettings = settings
    }

    fun onForegroundPackageChanged(pkg: String) {
        val isGame = pkg == activeSettings.targetPackageName
        _telemetry.update { it.copy(isGameInForeground = isGame) }
        if (_telemetry.value.isRunning && !isGame && pkg.isNotEmpty()) {
            // Stop automatically when user switches away from the game
            stop("خرجت اللعبة من المقدمة ($pkg)")
        }
    }

    fun start(settings: BotSettings) {
        if (_telemetry.value.isRunning) return
        activeSettings = settings

        if (!frameBuffer.isCapturing.value) {
            logger.log(BotState.IDLE, "لا يمكن التشغيل: امنح إذن تصوير الشاشة أولاً", LogLevel.ERROR)
            _telemetry.update { it.copy(stopReason = "تصوير الشاشة غير نشط") }
            return
        }
        if (BotAccessibilityService.instance == null) {
            logger.log(BotState.IDLE, "لا يمكن التشغيل: فعّل خدمة إمكانية الوصول أولاً", LogLevel.ERROR)
            _telemetry.update { it.copy(stopReason = "إمكانية الوصول غير مفعّلة") }
            return
        }

        val res = templateStore.getResolutionStatus()
        if (res.isMismatch) {
            logger.log(
                BotState.IDLE,
                "تحذير دقة: الحالية ${res.currentWidth}x${res.currentHeight} ≠ المعايرة ${res.referenceWidth}x${res.referenceHeight}",
                LogLevel.WARN,
            )
        }

        registerScreenReceiver()

        val now = System.currentTimeMillis()
        searchAttempts = 0
        battlesCompleted = 0
        nextBreakAtMs = scheduleNextBreak(now, settings)
        breakEndsAtMs = 0L
        transitionTo(BotState.HOME_CHECK, "بدء التشغيل من حالة فحص القرية")

        _telemetry.value = BotTelemetry(
            isRunning = true,
            currentState = BotState.HOME_CHECK,
            sessionStartedMs = now,
            nextBreakMs = nextBreakAtMs,
            isGameInForeground = BotAccessibilityService.foregroundPackage.value == settings.targetPackageName,
        )

        BotAccessibilityService.instance?.showStopOverlay(BotState.HOME_CHECK.labelAr)
        logger.log(BotState.HOME_CHECK, "بدأ البوت — الاستراتيجية: ${settings.strategy.labelAr}", LogLevel.SUCCESS)

        loopJob = scope.launch {
            runStateMachine()
        }
    }

    fun stop(reason: String = "تم الإيقاف يدويًا") {
        val wasRunning = _telemetry.value.isRunning
        loopJob?.cancel()
        loopJob = null
        unregisterScreenReceiver()
        BotAccessibilityService.instance?.hideStopOverlay()

        _telemetry.update {
            it.copy(
                isRunning = false,
                isPausedForBreak = false,
                currentState = BotState.IDLE,
                stateRetryCount = 0,
                breakEndsMs = 0L,
                stopReason = reason,
            )
        }
        if (wasRunning) {
            logger.log(BotState.IDLE, reason, LogLevel.WARN)
        }
    }

    private suspend fun runStateMachine() {
        try {
            while (scope.isActive && _telemetry.value.isRunning) {
                val now = System.currentTimeMillis()

                // Safety check: lockscreen / screen off / active phone call
                val safety = input.isSafeToInteract(activeSettings.targetPackageName, requireForeground = true)
                if (!safety.allowed) {
                    logger.log(_telemetry.value.currentState, "انتظار أمان: ${safety.reason}", LogLevel.WARN)
                    if (safety.reason?.contains("مطفأة") == true) {
                        stop("الشاشة أُطفئت")
                        return
                    }
                    delay(1_500L)
                    continue
                }

                // Human-like random break every 20–40 min for 2–5 min
                if (handleHumanBreakIfNeeded(now)) {
                    delay(2_000L)
                    continue
                }

                val state = _telemetry.value.currentState
                val elapsed = now - stateEnteredMs

                // Per-state timeout guard
                if (elapsed > state.timeoutMs) {
                    handleStateTimeout(state)
                    delay(600L)
                    continue
                }

                val frame = frameBuffer.snapshot()
                if (frame == null) {
                    delay(450L)
                    continue
                }

                try {
                    executeState(state, frame)
                } finally {
                    frame.recycle()
                }

                delay(450L)
            }
        } catch (_: CancellationException) {
            // Normal stop
        } catch (t: Throwable) {
            logger.log(_telemetry.value.currentState, "خطأ غير متوقع: ${t.message}", LogLevel.ERROR)
            stop("خطأ: ${t.message}")
        }
    }

    private fun handleHumanBreakIfNeeded(now: Long): Boolean {
        if (breakEndsAtMs > now) {
            if (!_telemetry.value.isPausedForBreak) {
                _telemetry.update { it.copy(isPausedForBreak = true, breakEndsMs = breakEndsAtMs) }
                BotAccessibilityService.instance?.updateOverlayState("استراحة بشرية")
            }
            return true
        }
        if (_telemetry.value.isPausedForBreak && now >= breakEndsAtMs) {
            nextBreakAtMs = scheduleNextBreak(now, activeSettings)
            breakEndsAtMs = 0L
            _telemetry.update {
                it.copy(isPausedForBreak = false, breakEndsMs = 0L, nextBreakMs = nextBreakAtMs)
            }
            logger.log(_telemetry.value.currentState, "انتهت الاستراحة — استئناف اللعب", LogLevel.SUCCESS)
            BotAccessibilityService.instance?.updateOverlayState(_telemetry.value.currentState.labelAr)
            return false
        }
        if (nextBreakAtMs > 0L && now >= nextBreakAtMs) {
            val minD = activeSettings.breakDurationMinMinutes.coerceAtLeast(1)
            val maxD = activeSettings.breakDurationMaxMinutes.coerceAtLeast(minD)
            val durationMin = Random.nextInt(minD, maxD + 1)
            breakEndsAtMs = now + durationMin * 60_000L
            _telemetry.update { it.copy(isPausedForBreak = true, breakEndsMs = breakEndsAtMs) }
            logger.log(
                _telemetry.value.currentState,
                "بدء استراحة بشرية عشوائية لمدة $durationMin دقيقة",
                LogLevel.INFO,
            )
            BotAccessibilityService.instance?.updateOverlayState("استراحة ${durationMin}د")
            return true
        }
        return false
    }

    private suspend fun executeState(state: BotState, frame: Bitmap) {
        when (state) {
            BotState.IDLE -> Unit

            BotState.HOME_CHECK -> {
                // Entry: running | Exit: attack_button detected
                val attack = vision.findTemplate(frame, RequiredTemplates.ATTACK_BUTTON)
                if (attack != null) {
                    updateConfidence(attack.confidence)
                    logger.log(state, "تم التحقق من شاشة القرية", LogLevel.SUCCESS, attack.confidence)
                    transitionTo(nextAfterHomeCheck(), "القرية جاهزة")
                } else {
                    val confirm = vision.findTemplate(frame, RequiredTemplates.CONFIRM_BUTTON)
                    val returnHome = vision.findTemplate(frame, RequiredTemplates.RETURN_HOME_BUTTON)
                    when {
                        returnHome != null -> input.tapBounds(returnHome.bounds, activeSettings, state, "العودة للقرية", returnHome.confidence)
                        confirm != null -> input.tapBounds(confirm.bounds, activeSettings, state, "إغلاق نافذة منبثقة", confirm.confidence)
                        else -> registerRetry(state, "لم يظهر زر الهجوم بعد")
                    }
                }
            }

            BotState.COLLECT_RESOURCES -> {
                // Entry: enableCollectResources == true | Exit: all bubbles tapped or none left
                if (!activeSettings.enableCollectResources) {
                    transitionTo(nextAfterCollect(), "تم تخطي جمع الموارد")
                    return
                }
                val bubbles = vision.findAll(frame, RequiredTemplates.COLLECT_BUBBLE, maxResults = 8)
                if (bubbles.isEmpty()) {
                    logger.log(state, "لا توجد علامات موارد جاهزة للجمع", LogLevel.INFO)
                    transitionTo(nextAfterCollect(), "انتهاء جمع الموارد")
                } else {
                    for (bubble in bubbles) {
                        input.tapBounds(bubble.bounds, activeSettings, state, "جمع مورد", bubble.confidence)
                        updateConfidence(bubble.confidence)
                    }
                    transitionTo(nextAfterCollect(), "تم جمع ${bubbles.size} موارد")
                }
            }

            BotState.CLEAR_OBSTACLES -> {
                // Entry: enableClearObstacles == true | Exit: after obstacle tap pass or disabled
                if (!activeSettings.enableClearObstacles) {
                    transitionTo(nextAfterObstacles(), "تم تخطي إزالة العوائق")
                    return
                }
                val confirm = vision.findTemplate(frame, RequiredTemplates.CONFIRM_BUTTON)
                if (confirm != null) {
                    input.tapBounds(confirm.bounds, activeSettings, state, "تأكيد إزالة عائق", confirm.confidence)
                    updateConfidence(confirm.confidence)
                } else {
                    logger.log(state, "فحص العوائق: لا توجد نافذة تأكيد مفتوحة — استمرار", LogLevel.INFO)
                }
                transitionTo(nextAfterObstacles(), "انتهاء خطوة العوائق")
            }

            BotState.TRAIN_TROOPS -> {
                // Entry: enableTrainTroops == true | Exit: train flow triggered
                if (!activeSettings.enableTrainTroops) {
                    transitionTo(nextAfterTrain(), "تم تخطي تدريب الجيش")
                    return
                }
                val trainBtn = vision.findTemplate(frame, RequiredTemplates.TRAIN_BUTTON)
                if (trainBtn != null) {
                    updateConfidence(trainBtn.confidence)
                    input.tapBounds(trainBtn.bounds, activeSettings, state, "فتح قائمة التدريب", trainBtn.confidence)
                    delay(700L)
                    val confirm = vision.findTemplate(frame, RequiredTemplates.CONFIRM_BUTTON)
                    if (confirm != null) {
                        input.tapBounds(confirm.bounds, activeSettings, state, "تأكيد التدريب", confirm.confidence)
                    }
                    transitionTo(nextAfterTrain(), "تم إرسال أمر التدريب")
                } else {
                    registerRetry(state, "زر التدريب غير ظاهر")
                }
            }

            BotState.REQUEST_TROOPS -> {
                // Entry: enableRequestTroops == true | Exit: request button clicked or skipped
                if (!activeSettings.enableRequestTroops) {
                    transitionTo(BotState.FIND_MATCH, "تم تخطي طلب القوات")
                    return
                }
                val reqBtn = vision.findTemplate(frame, RequiredTemplates.REQUEST_TROOPS_BUTTON)
                if (reqBtn != null) {
                    updateConfidence(reqBtn.confidence)
                    input.tapBounds(reqBtn.bounds, activeSettings, state, "طلب دعم الكلان", reqBtn.confidence)
                    transitionTo(BotState.FIND_MATCH, "تم طلب القوات")
                } else {
                    registerRetry(state, "زر طلب القوات غير ظاهر")
                }
            }

            BotState.FIND_MATCH -> {
                // Entry: ready to attack | Exit: attack + find match tapped -> SCAN_LOOT
                val findMatch = vision.findTemplate(frame, RequiredTemplates.FIND_MATCH_BUTTON)
                if (findMatch != null) {
                    updateConfidence(findMatch.confidence)
                    input.tapBounds(findMatch.bounds, activeSettings, state, "بدء البحث عن خصم", findMatch.confidence)
                    searchAttempts = 0
                    transitionTo(BotState.SCAN_LOOT, "جارٍ البحث عن خصم مناسب")
                    return
                }
                val attack = vision.findTemplate(frame, RequiredTemplates.ATTACK_BUTTON)
                if (attack != null) {
                    updateConfidence(attack.confidence)
                    input.tapBounds(attack.bounds, activeSettings, state, "فتح نافذة الهجوم", attack.confidence)
                } else {
                    registerRetry(state, "انتظار زر الهجوم أو البحث")
                }
            }

            BotState.SCAN_LOOT -> {
                // Entry: enemy base visible | Exit: loot >= target OR attempts >= maxSearchAttempts
                val endBtn = vision.findTemplate(frame, RequiredTemplates.END_BATTLE_BUTTON)
                val nextBtn = vision.findTemplate(frame, RequiredTemplates.NEXT_BUTTON)
                if (endBtn == null && nextBtn == null) {
                    delay(800L)
                    return
                }

                val loot = vision.readLoot(frame)
                _telemetry.update {
                    it.copy(lastLoot = loot, searchAttempts = searchAttempts, lastConfidence = loot.confidence)
                }

                val meetsGold = loot.gold >= activeSettings.minGold
                val meetsElixir = loot.elixir >= activeSettings.minElixir
                val meetsDark = loot.dark >= activeSettings.minDark
                val meetsTarget = meetsGold && meetsElixir && meetsDark

                if (meetsTarget || searchAttempts >= activeSettings.maxSearchAttempts) {
                    val reason = if (meetsTarget) {
                        "قبول الهدف (${loot.gold} ذهب / ${loot.elixir} إكسير / ${loot.dark} دارك)"
                    } else {
                        "بلوغ الحد الأقصى للبحث ($searchAttempts/${activeSettings.maxSearchAttempts}) — قبول الهدف الحالي"
                    }
                    logger.log(state, reason, LogLevel.SUCCESS, loot.confidence)
                    transitionTo(BotState.IN_BATTLE, reason)
                } else if (nextBtn != null) {
                    searchAttempts++
                    _telemetry.update { it.copy(searchAttempts = searchAttempts) }
                    logger.log(
                        state,
                        "نهب منخفض (${loot.gold}/${loot.elixir}/${loot.dark}) — محاولة تالية $searchAttempts/${activeSettings.maxSearchAttempts}",
                        LogLevel.INFO,
                        loot.confidence,
                    )
                    input.tapBounds(nextBtn.bounds, activeSettings, state, "تخطي الخصم (Next)", nextBtn.confidence)
                    delay(1_400L)
                } else {
                    registerRetry(state, "تعذر العثور على زر التالي")
                }
            }

            BotState.IN_BATTLE -> {
                // Entry: target accepted | Action: deploy troops inside 120px circle along richest edge
                val edge = vision.findBestLootEdge(frame)
                val strategy = activeSettings.strategy
                val taps = activeSettings.deployTaps.coerceIn(4, 60)
                val radius = strategy.spreadRadiusPx.coerceAtMost(120)

                logger.log(
                    state,
                    "نشر $taps نقرة على الحافة ${edge.name} (${strategy.labelAr}) ضمن دائرة ${radius}px",
                    LogLevel.ACTION,
                )

                for (i in 0 until taps) {
                    if (!scope.isActive || !_telemetry.value.isRunning) return
                    val point = computeStrategyDeployPoint(
                        strategy = strategy,
                        index = i,
                        total = taps,
                        center = edge.center,
                        start = edge.start,
                        end = edge.end,
                        radiusPx = radius,
                        frameW = frame.width,
                        frameH = frame.height,
                    )
                    input.tapPoint(
                        point = point,
                        settings = activeSettings,
                        state = state,
                        reason = "نشر قوات ${i + 1}/$taps (${strategy.id})",
                        intervalScale = strategy.tapIntervalScale,
                    )
                }
                transitionTo(BotState.END_BATTLE, "انتهى نشر القوات — انتظار نهاية المعركة")
            }

            BotState.END_BATTLE -> {
                // Entry: troops deployed | Exit: return_home_button detected OR 3-min forced exit timeout
                val returnHome = vision.findTemplate(frame, RequiredTemplates.RETURN_HOME_BUTTON)
                if (returnHome != null) {
                    updateConfidence(returnHome.confidence)
                    logger.log(state, "ظهور زر العودة للقرية", LogLevel.SUCCESS, returnHome.confidence)
                    transitionTo(BotState.RETURN_HOME, "انتهت المعركة بنجاح")
                }
            }

            BotState.RETURN_HOME -> {
                // Entry: return button expected | Exit: village restored -> HOME_CHECK
                val returnHome = vision.findTemplate(frame, RequiredTemplates.RETURN_HOME_BUTTON)
                if (returnHome != null) {
                    updateConfidence(returnHome.confidence)
                    input.tapBounds(returnHome.bounds, activeSettings, state, "العودة إلى القرية", returnHome.confidence)
                    battlesCompleted++
                    _telemetry.update { it.copy(battlesCompleted = battlesCompleted, searchAttempts = 0) }
                    delay(1_800L)
                    transitionTo(BotState.HOME_CHECK, "تمت العودة للقرية بعد المعركة #$battlesCompleted")
                } else {
                    val attack = vision.findTemplate(frame, RequiredTemplates.ATTACK_BUTTON)
                    if (attack != null) {
                        battlesCompleted++
                        _telemetry.update { it.copy(battlesCompleted = battlesCompleted, searchAttempts = 0) }
                        transitionTo(BotState.HOME_CHECK, "القرية ظاهرة بالفعل")
                    } else {
                        registerRetry(state, "انتظار زر العودة للقرية")
                    }
                }
            }
        }
    }

    private suspend fun handleStateTimeout(state: BotState) {
        logger.log(state, "انتهت مهلة الحالة (${state.timeoutMs / 1000}ث)", LogLevel.WARN)
        when (state) {
            BotState.END_BATTLE -> {
                // Mandatory 3-minute timeout forced exit
                val frame = frameBuffer.snapshot()
                if (frame != null) {
                    try {
                        val endBtn = vision.findTemplate(frame, RequiredTemplates.END_BATTLE_BUTTON)
                        if (endBtn != null) {
                            input.tapBounds(endBtn.bounds, activeSettings, state, "خروج قسري: إنهاء المعركة", endBtn.confidence)
                            delay(700L)
                        }
                        val confirm = vision.findTemplate(frame, RequiredTemplates.CONFIRM_BUTTON)
                        if (confirm != null) {
                            input.tapBounds(confirm.bounds, activeSettings, state, "خروج قسري: تأكيد", confirm.confidence)
                        }
                    } finally {
                        frame.recycle()
                    }
                }
                transitionTo(BotState.RETURN_HOME, "خروج قسري بعد مهلة 3 دقائق")
            }
            BotState.SCAN_LOOT -> transitionTo(BotState.IN_BATTLE, "انتهاء مهلة البحث — بدء الهجوم")
            else -> transitionTo(BotState.HOME_CHECK, "إعادة التزامن مع القرية بعد timeout")
        }
    }

    private fun registerRetry(state: BotState, message: String) {
        stateRetryCount++
        _telemetry.update { it.copy(stateRetryCount = stateRetryCount) }
        logger.log(state, "$message (محاولة $stateRetryCount/${state.maxRetries})", LogLevel.WARN)
        if (stateRetryCount >= state.maxRetries) {
            val fallback = when (state) {
                BotState.COLLECT_RESOURCES -> nextAfterCollect()
                BotState.CLEAR_OBSTACLES -> nextAfterObstacles()
                BotState.TRAIN_TROOPS -> nextAfterTrain()
                BotState.REQUEST_TROOPS -> BotState.FIND_MATCH
                else -> BotState.HOME_CHECK
            }
            transitionTo(fallback, "تجاوز الحد الأقصى للمحاولات — انتقال آمن")
        }
    }

    private fun transitionTo(next: BotState, reason: String) {
        stateEnteredMs = System.currentTimeMillis()
        stateRetryCount = 0
        _telemetry.update {
            it.copy(currentState = next, stateRetryCount = 0)
        }
        BotAccessibilityService.instance?.updateOverlayState(next.labelAr)
        logger.log(next, "انتقال → ${next.labelAr}: $reason", LogLevel.INFO)
    }

    private fun nextAfterHomeCheck(): BotState = when {
        activeSettings.enableCollectResources -> BotState.COLLECT_RESOURCES
        activeSettings.enableClearObstacles -> BotState.CLEAR_OBSTACLES
        activeSettings.enableTrainTroops -> BotState.TRAIN_TROOPS
        activeSettings.enableRequestTroops -> BotState.REQUEST_TROOPS
        else -> BotState.FIND_MATCH
    }

    private fun nextAfterCollect(): BotState = when {
        activeSettings.enableClearObstacles -> BotState.CLEAR_OBSTACLES
        activeSettings.enableTrainTroops -> BotState.TRAIN_TROOPS
        activeSettings.enableRequestTroops -> BotState.REQUEST_TROOPS
        else -> BotState.FIND_MATCH
    }

    private fun nextAfterObstacles(): BotState = when {
        activeSettings.enableTrainTroops -> BotState.TRAIN_TROOPS
        activeSettings.enableRequestTroops -> BotState.REQUEST_TROOPS
        else -> BotState.FIND_MATCH
    }

    private fun nextAfterTrain(): BotState =
        if (activeSettings.enableRequestTroops) BotState.REQUEST_TROOPS else BotState.FIND_MATCH

    private fun computeStrategyDeployPoint(
        strategy: AttackStrategy,
        index: Int,
        total: Int,
        center: Point,
        start: Point,
        end: Point,
        radiusPx: Int,
        frameW: Int,
        frameH: Int,
    ): Point {
        val raw = when (strategy) {
            AttackStrategy.BARCH, AttackStrategy.GOBLIN_FARM -> {
                // Uniform random distribution inside a circle of radius <= 120px
                val r = radiusPx * sqrt(Random.nextDouble(0.0, 1.0))
                val angle = Random.nextDouble(0.0, Math.PI * 2.0)
                Point(
                    center.x + (cos(angle) * r).toInt(),
                    center.y + (sin(angle) * r).toInt(),
                )
            }
            AttackStrategy.DRAGONS -> {
                // Balanced line sweep with gentle circular jitter
                val t = if (total > 1) index.toFloat() / (total - 1) else 0.5f
                val bx = (start.x + (end.x - start.x) * t).toInt()
                val by = (start.y + (end.y - start.y) * t).toInt()
                val jitterR = Random.nextInt(10, minOf(radiusPx, 50))
                val angle = Random.nextDouble(0.0, Math.PI * 2.0)
                Point(bx + (cos(angle) * jitterR).toInt(), by + (sin(angle) * jitterR).toInt())
            }
            AttackStrategy.AIR -> {
                // Clustered wave around edge center within 120px radius
                val clusterOffset = ((index % 3) - 1) * 42
                val r = radiusPx * 0.65 * sqrt(Random.nextDouble(0.0, 1.0))
                val angle = Random.nextDouble(0.0, Math.PI * 2.0)
                Point(
                    center.x + clusterOffset + (cos(angle) * r).toInt(),
                    center.y + (sin(angle) * r).toInt(),
                )
            }
        }
        return Point(
            raw.x.coerceIn(24, (frameW - 24).coerceAtLeast(24)),
            raw.y.coerceIn(24, (frameH - 24).coerceAtLeast(24)),
        )
    }

    private fun scheduleNextBreak(now: Long, settings: BotSettings): Long {
        val minI = settings.breakIntervalMinMinutes.coerceAtLeast(10)
        val maxI = settings.breakIntervalMaxMinutes.coerceAtLeast(minI)
        val minutes = Random.nextInt(minI, maxI + 1)
        return now + minutes * 60_000L
    }

    private fun updateConfidence(value: Float) {
        _telemetry.update { it.copy(lastConfidence = value) }
    }

    private fun registerScreenReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        context.registerReceiver(screenReceiver, filter)
        receiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(screenReceiver) }
        receiverRegistered = false
    }
}
