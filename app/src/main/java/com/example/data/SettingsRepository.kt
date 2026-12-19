package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AttackStrategy
import com.example.model.BotSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.clanPilotDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clanpilot_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MIN_GOLD = intPreferencesKey("min_gold")
        val MIN_ELIXIR = intPreferencesKey("min_elixir")
        val MIN_DARK = intPreferencesKey("min_dark")
        val STRATEGY = stringPreferencesKey("strategy")
        val DEPLOY_TAPS = intPreferencesKey("deploy_taps")
        val TAP_DELAY_MIN_MS = intPreferencesKey("tap_delay_min_ms")
        val TAP_DELAY_MAX_MS = intPreferencesKey("tap_delay_max_ms")
        val ENABLE_COLLECT = booleanPreferencesKey("enable_collect_resources")
        val ENABLE_OBSTACLES = booleanPreferencesKey("enable_clear_obstacles")
        val ENABLE_TRAIN = booleanPreferencesKey("enable_train_troops")
        val ENABLE_REQUEST = booleanPreferencesKey("enable_request_troops")
        val MAX_SEARCH_ATTEMPTS = intPreferencesKey("max_search_attempts")
        val BREAK_INTERVAL_MIN = intPreferencesKey("break_interval_min_min")
        val BREAK_INTERVAL_MAX = intPreferencesKey("break_interval_max_min")
        val BREAK_DURATION_MIN = intPreferencesKey("break_duration_min_min")
        val BREAK_DURATION_MAX = intPreferencesKey("break_duration_max_min")
        val TARGET_PACKAGE = stringPreferencesKey("target_package_name")
    }

    val settingsFlow: Flow<BotSettings> = context.clanPilotDataStore.data.map { prefs ->
        val minDelay = (prefs[Keys.TAP_DELAY_MIN_MS] ?: 250).coerceIn(150, 2000)
        val maxDelay = (prefs[Keys.TAP_DELAY_MAX_MS] ?: 900).coerceIn(minDelay, 3000)
        BotSettings(
            minGold = (prefs[Keys.MIN_GOLD] ?: 250_000).coerceIn(0, 2_000_000),
            minElixir = (prefs[Keys.MIN_ELIXIR] ?: 250_000).coerceIn(0, 2_000_000),
            minDark = (prefs[Keys.MIN_DARK] ?: 2_000).coerceIn(0, 25_000),
            strategy = AttackStrategy.fromId(prefs[Keys.STRATEGY] ?: AttackStrategy.BARCH.id),
            deployTaps = (prefs[Keys.DEPLOY_TAPS] ?: 18).coerceIn(4, 60),
            tapDelayMinMs = minDelay,
            tapDelayMaxMs = maxDelay,
            enableCollectResources = prefs[Keys.ENABLE_COLLECT] ?: true,
            enableClearObstacles = prefs[Keys.ENABLE_OBSTACLES] ?: false,
            enableTrainTroops = prefs[Keys.ENABLE_TRAIN] ?: true,
            enableRequestTroops = prefs[Keys.ENABLE_REQUEST] ?: false,
            maxSearchAttempts = (prefs[Keys.MAX_SEARCH_ATTEMPTS] ?: 15).coerceIn(1, 50),
            breakIntervalMinMinutes = (prefs[Keys.BREAK_INTERVAL_MIN] ?: 20).coerceIn(10, 60),
            breakIntervalMaxMinutes = (prefs[Keys.BREAK_INTERVAL_MAX] ?: 40).coerceIn(20, 90),
            breakDurationMinMinutes = (prefs[Keys.BREAK_DURATION_MIN] ?: 2).coerceIn(1, 15),
            breakDurationMaxMinutes = (prefs[Keys.BREAK_DURATION_MAX] ?: 5).coerceIn(2, 20),
            targetPackageName = prefs[Keys.TARGET_PACKAGE] ?: "com.supercell.clashofclans",
        )
    }

    suspend fun save(settings: BotSettings) {
        val safeMinDelay = settings.tapDelayMinMs.coerceIn(150, 2000)
        val safeMaxDelay = settings.tapDelayMaxMs.coerceIn(safeMinDelay, 3000)
        val safeBreakIntervalMin = settings.breakIntervalMinMinutes.coerceIn(10, 60)
        val safeBreakIntervalMax = settings.breakIntervalMaxMinutes.coerceIn(safeBreakIntervalMin, 90)
        val safeBreakDurationMin = settings.breakDurationMinMinutes.coerceIn(1, 15)
        val safeBreakDurationMax = settings.breakDurationMaxMinutes.coerceIn(safeBreakDurationMin, 20)

        context.clanPilotDataStore.edit { prefs ->
            prefs[Keys.MIN_GOLD] = settings.minGold.coerceIn(0, 2_000_000)
            prefs[Keys.MIN_ELIXIR] = settings.minElixir.coerceIn(0, 2_000_000)
            prefs[Keys.MIN_DARK] = settings.minDark.coerceIn(0, 25_000)
            prefs[Keys.STRATEGY] = settings.strategy.id
            prefs[Keys.DEPLOY_TAPS] = settings.deployTaps.coerceIn(4, 60)
            prefs[Keys.TAP_DELAY_MIN_MS] = safeMinDelay
            prefs[Keys.TAP_DELAY_MAX_MS] = safeMaxDelay
            prefs[Keys.ENABLE_COLLECT] = settings.enableCollectResources
            prefs[Keys.ENABLE_OBSTACLES] = settings.enableClearObstacles
            prefs[Keys.ENABLE_TRAIN] = settings.enableTrainTroops
            prefs[Keys.ENABLE_REQUEST] = settings.enableRequestTroops
            prefs[Keys.MAX_SEARCH_ATTEMPTS] = settings.maxSearchAttempts.coerceIn(1, 50)
            prefs[Keys.BREAK_INTERVAL_MIN] = safeBreakIntervalMin
            prefs[Keys.BREAK_INTERVAL_MAX] = safeBreakIntervalMax
            prefs[Keys.BREAK_DURATION_MIN] = safeBreakDurationMin
            prefs[Keys.BREAK_DURATION_MAX] = safeBreakDurationMax
            prefs[Keys.TARGET_PACKAGE] = settings.targetPackageName
        }
    }

    suspend fun resetDefaults() {
        save(BotSettings())
    }
}
