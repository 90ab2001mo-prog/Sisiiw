package com.example.model

import android.graphics.Point
import android.graphics.Rect

enum class BotState(val labelAr: String, val timeoutMs: Long, val maxRetries: Int) {
    IDLE("خامل", Long.MAX_VALUE, 0),
    HOME_CHECK("فحص القرية", 25_000L, 4),
    COLLECT_RESOURCES("جمع الموارد", 20_000L, 2),
    CLEAR_OBSTACLES("إزالة العوائق", 15_000L, 2),
    TRAIN_TROOPS("تدريب الجيش", 25_000L, 3),
    REQUEST_TROOPS("طلب القوات", 15_000L, 2),
    FIND_MATCH("البحث عن مباراة", 30_000L, 4),
    SCAN_LOOT("فحص النهب", 180_000L, 15),
    IN_BATTLE("أثناء الهجوم", 45_000L, 2),
    END_BATTLE("إنهاء المعركة", 180_000L, 3),
    RETURN_HOME("العودة للقرية", 30_000L, 4),
}

enum class AttackStrategy(
    val id: String,
    val labelAr: String,
    val descriptionAr: String,
    val defaultDeployTaps: Int,
    val spreadRadiusPx: Int,
    val tapIntervalScale: Float,
) {
    BARCH(
        id = "barch",
        labelAr = "Barch (برابرة ورماة)",
        descriptionAr = "نشر سريع على محيط القرية حول أعلى كثافة موارد",
        defaultDeployTaps = 18,
        spreadRadiusPx = 120,
        tapIntervalScale = 0.85f,
    ),
    GOBLIN_FARM(
        id = "goblin_farm",
        labelAr = "Goblin Farm (غوبلن)",
        descriptionAr = "تركيز النقر قرب مخازن وجامعات الموارد المكتشفة",
        defaultDeployTaps = 22,
        spreadRadiusPx = 95,
        tapIntervalScale = 0.7f,
    ),
    DRAGONS(
        id = "dragons",
        labelAr = "Dragons (تنانين)",
        descriptionAr = "إنزال متوازن بخط مستقيم على الحافة الأقرب للنهب",
        defaultDeployTaps = 10,
        spreadRadiusPx = 120,
        tapIntervalScale = 1.25f,
    ),
    AIR(
        id = "air",
        labelAr = "Air (جوي)",
        descriptionAr = "مجموعات متتالية على طرف واحد مع فواصل منتظمة",
        defaultDeployTaps = 14,
        spreadRadiusPx = 115,
        tapIntervalScale = 1.0f,
    );

    companion object {
        fun fromId(id: String): AttackStrategy =
            entries.firstOrNull { it.id == id } ?: BARCH
    }
}

data class BotSettings(
    val minGold: Int = 250_000,
    val minElixir: Int = 250_000,
    val minDark: Int = 2_000,
    val strategy: AttackStrategy = AttackStrategy.BARCH,
    val deployTaps: Int = 18,
    val tapDelayMinMs: Int = 250,
    val tapDelayMaxMs: Int = 900,
    val enableCollectResources: Boolean = true,
    val enableClearObstacles: Boolean = false,
    val enableTrainTroops: Boolean = true,
    val enableRequestTroops: Boolean = false,
    val maxSearchAttempts: Int = 15,
    val breakIntervalMinMinutes: Int = 20,
    val breakIntervalMaxMinutes: Int = 40,
    val breakDurationMinMinutes: Int = 2,
    val breakDurationMaxMinutes: Int = 5,
    val targetPackageName: String = "com.supercell.clashofclans",
)

data class TemplateSpec(
    val name: String,
    val label: String,
    val threshold: Float,
    val width: Int = 0,
    val height: Int = 0,
    val roi: Rect? = null,
    val calibrated: Boolean = false,
    val isOptional: Boolean = false,
)

data class TemplateManifest(
    val referenceWidth: Int = 0,
    val referenceHeight: Int = 0,
    val version: Int = 1,
    val templates: List<TemplateSpec> = emptyList(),
)

data class TemplateMatch(
    val name: String,
    val center: Point,
    val bounds: Rect,
    val confidence: Float,
)

data class LootSnapshot(
    val gold: Int = 0,
    val elixir: Int = 0,
    val dark: Int = 0,
    val confidence: Float = 0f,
    val method: String = "none",
    val timestampMs: Long = System.currentTimeMillis(),
)

enum class LogLevel { INFO, ACTION, WARN, ERROR, SUCCESS }

data class LogEntry(
    val id: Long,
    val timestampMs: Long,
    val state: BotState,
    val level: LogLevel,
    val confidence: Float?,
    val message: String,
)

data class BotTelemetry(
    val isRunning: Boolean = false,
    val isPausedForBreak: Boolean = false,
    val currentState: BotState = BotState.IDLE,
    val stateRetryCount: Int = 0,
    val searchAttempts: Int = 0,
    val battlesCompleted: Int = 0,
    val sessionStartedMs: Long = 0L,
    val breakEndsMs: Long = 0L,
    val nextBreakMs: Long = 0L,
    val lastLoot: LootSnapshot = LootSnapshot(),
    val lastConfidence: Float = 0f,
    val isGameInForeground: Boolean = false,
    val stopReason: String? = null,
)

data class ResolutionStatus(
    val currentWidth: Int,
    val currentHeight: Int,
    val referenceWidth: Int,
    val referenceHeight: Int,
) {
    val hasReference: Boolean get() = referenceWidth > 0 && referenceHeight > 0
    val isMismatch: Boolean
        get() = hasReference && (currentWidth != referenceWidth || currentHeight != referenceHeight)
}

object RequiredTemplates {
    const val ATTACK_BUTTON = "attack_button"
    const val FIND_MATCH_BUTTON = "find_match_button"
    const val NEXT_BUTTON = "next_button"
    const val RETURN_HOME_BUTTON = "return_home_button"
    const val END_BATTLE_BUTTON = "end_battle_button"
    const val CONFIRM_BUTTON = "confirm_button"
    const val GOLD_ICON = "gold_icon"
    const val ELIXIR_ICON = "elixir_icon"
    const val DARK_ICON = "dark_icon"
    const val COLLECT_BUBBLE = "collect_bubble"
    const val TRAIN_BUTTON = "train_button"
    const val REQUEST_TROOPS_BUTTON = "request_troops_button"

    val defaults: List<TemplateSpec> = listOf(
        TemplateSpec(ATTACK_BUTTON, "زر الهجوم", 0.78f),
        TemplateSpec(FIND_MATCH_BUTTON, "زر البحث عن مباراة", 0.78f),
        TemplateSpec(NEXT_BUTTON, "زر التالي (Next)", 0.78f),
        TemplateSpec(RETURN_HOME_BUTTON, "زر العودة للقرية", 0.78f),
        TemplateSpec(END_BATTLE_BUTTON, "زر إنهاء المعركة", 0.78f),
        TemplateSpec(CONFIRM_BUTTON, "زر تأكيد", 0.78f),
        TemplateSpec(GOLD_ICON, "أيقونة الذهب", 0.75f),
        TemplateSpec(ELIXIR_ICON, "أيقونة الإكسير", 0.75f),
        TemplateSpec(DARK_ICON, "أيقونة الدارك", 0.75f),
        TemplateSpec(COLLECT_BUBBLE, "علامة جمع الموارد", 0.72f),
        TemplateSpec(TRAIN_BUTTON, "زر التدريب", 0.76f),
        TemplateSpec(REQUEST_TROOPS_BUTTON, "زر طلب القوات", 0.76f),
    )

    val digitNames: List<String> = (0..9).map { "digit_$it" }
}
