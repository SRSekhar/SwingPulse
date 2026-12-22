package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.RiskProfile
import com.example.security.SecureVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "swingpulse_prefs")

data class AppPreferences(
    val pinHash: String = "",
    val pinSalt: String = "",
    val pinLength: Int = 4,
    val biometricEnabled: Boolean = true,
    val autoLockSeconds: Int = 60, // 0 = immediate, -1 = never
    val telegramBotToken: String = "", // decrypted in memory only
    val telegramChatIdFilter: String = "",
    val lastTelegramBotUsername: String = "",
    val telegramAutoPoll: Boolean = false,
    val telegramPollIntervalSec: Int = 20,
    val autonomousBackgroundSync: Boolean = false,
    val analyzeAttachments: Boolean = true,
    val wifiOnlySync: Boolean = true,
    val autoGenerateSignals: Boolean = false,
    val autoGenerateFnoSignals: Boolean = false,
    val signalRetentionCap: Int = 200, // 0 = unlimited
    val lastAutonomousSyncLabel: String = "Idle",
    val trackingStartedAtMillis: Long = 0L, // stamped on first logged live signal; never moved forward
    val lastGradedSyncLabel: String = "Not graded yet",
    val alertOnPass: Boolean = true,
    val alertOnCaution: Boolean = true,
    val alertOnReject: Boolean = false,
    val riskProfile: RiskProfile = RiskProfile(),
    val savedScreens: List<com.example.data.remote.SavedScreenerQuery> = emptyList(),
    val priceAlerts: List<PriceAlertRule> = emptyList()
) {
    val hasPinConfigured: Boolean get() = pinHash.isNotBlank() && pinSalt.isNotBlank()
    val hasTelegramToken: Boolean get() = telegramBotToken.isNotBlank()
}

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_LENGTH = intPreferencesKey("pin_length")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val AUTO_LOCK_SECONDS = intPreferencesKey("auto_lock_seconds")
        val TELEGRAM_TOKEN_ENC = stringPreferencesKey("telegram_token_enc")
        val TELEGRAM_CHAT_ID_ENC = stringPreferencesKey("telegram_chat_id_enc")
        val TELEGRAM_BOT_USERNAME = stringPreferencesKey("telegram_bot_username_v1")
        val TELEGRAM_AUTO_POLL = booleanPreferencesKey("telegram_auto_poll")
        val TELEGRAM_POLL_SEC = intPreferencesKey("telegram_poll_sec")
        val AUTONOMOUS_BG_SYNC = booleanPreferencesKey("autonomous_bg_sync_v1")
        val ANALYZE_ATTACHMENTS = booleanPreferencesKey("analyze_attachments_v1")
        val WIFI_ONLY_SYNC = booleanPreferencesKey("wifi_only_sync_v1")
        val AUTO_GEN_SIGNALS = booleanPreferencesKey("auto_gen_signals_v1")
        val AUTO_GEN_FNO_SIGNALS = booleanPreferencesKey("auto_gen_fno_signals_v1")
        val SIGNAL_RETENTION_CAP = intPreferencesKey("signal_retention_cap_v1")
        val LAST_AUTO_SYNC_LABEL = stringPreferencesKey("last_auto_sync_label_v1")
        val TRACKING_STARTED_AT = longPreferencesKey("live_tracking_started_at_v1")
        val LAST_GRADED_LABEL = stringPreferencesKey("live_tracking_last_graded_v1")
        val ALERT_PASS = booleanPreferencesKey("alert_pass")
        val ALERT_CAUTION = booleanPreferencesKey("alert_caution")
        val ALERT_REJECT = booleanPreferencesKey("alert_reject")
        val RISK_CAPITAL = doublePreferencesKey("risk_capital")
        val RISK_PCT = doublePreferencesKey("risk_pct")
        val RISK_MAX_OPEN = doublePreferencesKey("risk_max_open")
        val RISK_MIN_RR = doublePreferencesKey("risk_min_rr")
        val RISK_MAX_POS = doublePreferencesKey("risk_max_pos")
        val CURRENCY_SYM = stringPreferencesKey("currency_symbol")
        val SAVED_SCREENS = stringPreferencesKey("saved_screens_v1")
        val PRICE_ALERTS = stringPreferencesKey("price_alerts_v1")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { p ->
        val encToken = p[Keys.TELEGRAM_TOKEN_ENC].orEmpty()
        val encChat = p[Keys.TELEGRAM_CHAT_ID_ENC].orEmpty()
        AppPreferences(
            pinHash = p[Keys.PIN_HASH].orEmpty(),
            pinSalt = p[Keys.PIN_SALT].orEmpty(),
            pinLength = p[Keys.PIN_LENGTH] ?: 4,
            biometricEnabled = p[Keys.BIOMETRIC_ENABLED] ?: true,
            autoLockSeconds = p[Keys.AUTO_LOCK_SECONDS] ?: 60,
            telegramBotToken = if (encToken.isNotEmpty()) SecureVault.decryptSecret(encToken) else "",
            telegramChatIdFilter = if (encChat.isNotEmpty()) SecureVault.decryptSecret(encChat) else "",
            lastTelegramBotUsername = p[Keys.TELEGRAM_BOT_USERNAME].orEmpty(),
            telegramAutoPoll = p[Keys.TELEGRAM_AUTO_POLL] ?: false,
            telegramPollIntervalSec = p[Keys.TELEGRAM_POLL_SEC] ?: 20,
            autonomousBackgroundSync = p[Keys.AUTONOMOUS_BG_SYNC] ?: false,
            analyzeAttachments = p[Keys.ANALYZE_ATTACHMENTS] ?: true,
            wifiOnlySync = p[Keys.WIFI_ONLY_SYNC] ?: true,
            autoGenerateSignals = p[Keys.AUTO_GEN_SIGNALS] ?: false,
            autoGenerateFnoSignals = p[Keys.AUTO_GEN_FNO_SIGNALS] ?: false,
            signalRetentionCap = p[Keys.SIGNAL_RETENTION_CAP] ?: 200,
            lastAutonomousSyncLabel = p[Keys.LAST_AUTO_SYNC_LABEL] ?: "Idle",
            trackingStartedAtMillis = p[Keys.TRACKING_STARTED_AT] ?: 0L,
            lastGradedSyncLabel = p[Keys.LAST_GRADED_LABEL] ?: "Not graded yet",
            alertOnPass = p[Keys.ALERT_PASS] ?: true,
            alertOnCaution = p[Keys.ALERT_CAUTION] ?: true,
            alertOnReject = p[Keys.ALERT_REJECT] ?: false,
            riskProfile = RiskProfile(
                accountCapital = p[Keys.RISK_CAPITAL] ?: 500_000.0,
                maxRiskPctPerTrade = p[Keys.RISK_PCT] ?: 1.0,
                maxOpenRiskPct = p[Keys.RISK_MAX_OPEN] ?: 6.0,
                minRewardRiskRatio = p[Keys.RISK_MIN_RR] ?: 2.0,
                maxSinglePositionPct = p[Keys.RISK_MAX_POS] ?: 20.0,
                currencySymbol = p[Keys.CURRENCY_SYM] ?: "₹"
            ),
            savedScreens = decodeSavedScreens(p[Keys.SAVED_SCREENS].orEmpty()),
            priceAlerts = PriceAlertEngine.decode(p[Keys.PRICE_ALERTS].orEmpty())
        )
    }

    suspend fun savePin(pin: String) {
        val salt = SecureVault.generateSalt()
        val hash = SecureVault.hashPin(pin, salt)
        context.dataStore.edit { p ->
            p[Keys.PIN_SALT] = salt
            p[Keys.PIN_HASH] = hash
            p[Keys.PIN_LENGTH] = pin.length
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setAutoLockSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.AUTO_LOCK_SECONDS] = seconds }
    }

    suspend fun saveTelegramConfig(
        botToken: String,
        chatIdFilter: String,
        autoPoll: Boolean,
        pollIntervalSec: Int
    ) {
        val encToken = if (botToken.isNotBlank()) SecureVault.encryptSecret(botToken.trim()) else ""
        val encChat = if (chatIdFilter.isNotBlank()) SecureVault.encryptSecret(chatIdFilter.trim()) else ""
        context.dataStore.edit { p ->
            p[Keys.TELEGRAM_TOKEN_ENC] = encToken
            p[Keys.TELEGRAM_CHAT_ID_ENC] = encChat
            p[Keys.TELEGRAM_AUTO_POLL] = autoPoll
            p[Keys.TELEGRAM_POLL_SEC] = pollIntervalSec.coerceIn(10, 300)
            if (botToken.isBlank()) {
                p[Keys.TELEGRAM_BOT_USERNAME] = ""
            }
        }
    }

    suspend fun setLastTelegramBotUsername(username: String) {
        context.dataStore.edit { it[Keys.TELEGRAM_BOT_USERNAME] = username.take(80) }
    }

    suspend fun setTelegramAutoPoll(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TELEGRAM_AUTO_POLL] = enabled }
    }

    suspend fun setAutonomousBackgroundSync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTONOMOUS_BG_SYNC] = enabled }
    }

    suspend fun setAnalyzeAttachments(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ANALYZE_ATTACHMENTS] = enabled }
    }

    suspend fun setWifiOnlySync(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY_SYNC] = enabled }
    }

    suspend fun setAutoGenerateSignals(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_GEN_SIGNALS] = enabled }
    }

    suspend fun setAutoGenerateFnoSignals(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_GEN_FNO_SIGNALS] = enabled }
    }

    suspend fun setSignalRetentionCap(cap: Int) {
        context.dataStore.edit { it[Keys.SIGNAL_RETENTION_CAP] = cap.coerceIn(0, 5000) }
    }

    suspend fun setLastAutonomousSyncLabel(label: String) {
        context.dataStore.edit { it[Keys.LAST_AUTO_SYNC_LABEL] = label.take(120) }
    }

    /** Records the start of live signal tracking. Never overwrites with a later timestamp. */
    suspend fun ensureTrackingStarted(timestampMillis: Long) {
        if (timestampMillis <= 0L) return
        context.dataStore.edit { p ->
            val current = p[Keys.TRACKING_STARTED_AT] ?: 0L
            if (current <= 0L || timestampMillis < current) {
                p[Keys.TRACKING_STARTED_AT] = timestampMillis
            }
        }
    }

    suspend fun setLastGradedSyncLabel(label: String) {
        context.dataStore.edit { it[Keys.LAST_GRADED_LABEL] = label.take(120) }
    }

    suspend fun saveAlertRules(onPass: Boolean, onCaution: Boolean, onReject: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.ALERT_PASS] = onPass
            p[Keys.ALERT_CAUTION] = onCaution
            p[Keys.ALERT_REJECT] = onReject
        }
    }

    suspend fun saveRiskProfile(profile: RiskProfile) {
        context.dataStore.edit { p ->
            p[Keys.RISK_CAPITAL] = profile.accountCapital.coerceAtLeast(1000.0)
            p[Keys.RISK_PCT] = profile.maxRiskPctPerTrade.coerceIn(0.1, 10.0)
            p[Keys.RISK_MAX_OPEN] = profile.maxOpenRiskPct.coerceIn(0.5, 30.0)
            p[Keys.RISK_MIN_RR] = profile.minRewardRiskRatio.coerceIn(0.5, 10.0)
            p[Keys.RISK_MAX_POS] = profile.maxSinglePositionPct.coerceIn(5.0, 100.0)
            p[Keys.CURRENCY_SYM] = profile.currencySymbol
        }
    }

    suspend fun saveCustomScreen(name: String, formula: String) {
        val cleanName = name.trim().replace("\n", " ").replace("|||", " ").take(36)
        val cleanFormula = formula.trim().replace("\n", " ")
        if (cleanName.isBlank() || cleanFormula.isBlank()) return
        context.dataStore.edit { p ->
            val current = decodeSavedScreens(p[Keys.SAVED_SCREENS].orEmpty()).toMutableList()
            current.removeAll { it.name.equals(cleanName, ignoreCase = true) }
            current.add(0, com.example.data.remote.SavedScreenerQuery(cleanName, cleanFormula))
            p[Keys.SAVED_SCREENS] = encodeSavedScreens(current.take(20))
        }
    }

    suspend fun deleteCustomScreen(name: String) {
        context.dataStore.edit { p ->
            val updated = decodeSavedScreens(p[Keys.SAVED_SCREENS].orEmpty())
                .filterNot { it.name.equals(name, ignoreCase = true) }
            p[Keys.SAVED_SCREENS] = encodeSavedScreens(updated)
        }
    }

    suspend fun addPriceAlert(rule: PriceAlertRule) {
        context.dataStore.edit { p ->
            val current = PriceAlertEngine.decode(p[Keys.PRICE_ALERTS].orEmpty()).toMutableList()
            current.removeAll { it.symbol.equals(rule.symbol, ignoreCase = true) && it.label.equals(rule.label, ignoreCase = true) }
            current.add(0, rule)
            p[Keys.PRICE_ALERTS] = PriceAlertEngine.encode(current.take(40))
        }
    }

    suspend fun deletePriceAlert(id: String) {
        context.dataStore.edit { p ->
            val updated = PriceAlertEngine.decode(p[Keys.PRICE_ALERTS].orEmpty()).filterNot { it.id == id }
            p[Keys.PRICE_ALERTS] = PriceAlertEngine.encode(updated)
        }
    }

    suspend fun replacePriceAlerts(rules: List<PriceAlertRule>) {
        context.dataStore.edit { p ->
            p[Keys.PRICE_ALERTS] = PriceAlertEngine.encode(rules)
        }
    }

    companion object {
        private const val REC_SEP = "###"
        private const val FIELD_SEP = "|||"

        internal fun encodeSavedScreens(list: List<com.example.data.remote.SavedScreenerQuery>): String =
            list.joinToString(REC_SEP) { "${it.name}$FIELD_SEP${it.formula}" }

        internal fun decodeSavedScreens(raw: String): List<com.example.data.remote.SavedScreenerQuery> {
            if (raw.isBlank()) return emptyList()
            return raw.split(REC_SEP).mapNotNull { entry ->
                val parts = entry.split(FIELD_SEP, limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    com.example.data.remote.SavedScreenerQuery(parts[0], parts[1])
                } else null
            }
        }
    }
}
