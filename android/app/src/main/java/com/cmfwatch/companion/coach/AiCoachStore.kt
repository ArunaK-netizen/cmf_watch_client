package com.cmfwatch.companion.coach

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.cmfwatch.companion.domain.algorithms.CoachGoal
import com.cmfwatch.companion.domain.algorithms.PlannedWorkoutDay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class AiCoachConfig(
    val provider: AiProvider = AiProvider.OFFLINE,
    val baseUrl: String = "",
    val model: String = "",
    val coachGoal: CoachGoal = CoachGoal.GENERAL_FITNESS,
    val daysPerWeek: Int = 4,
    val hasApiKey: Boolean = false,
    val cachedPlan: StructuredAiPlan? = null,
    val cachedProviderModel: String? = null,
    val cachedTimestampMs: Long = 0L
) {
    fun effectiveBaseUrl(): String = baseUrl.trim().ifEmpty { provider.defaultBaseUrl }
    fun effectiveModel(): String = model.trim().ifEmpty { provider.defaultModel }
}

/**
 * Persists BYOK AI Coach settings locally, protects API keys at rest via Android Keystore
 * AES-GCM encryption, and caches the latest generated 7-day AI plan to save tokens.
 */
class AiCoachStore private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<AiCoachConfig> = _config.asStateFlow()

    @Synchronized
    fun updateSettings(
        provider: AiProvider = _config.value.provider,
        baseUrl: String? = null,
        model: String? = null,
        coachGoal: CoachGoal = _config.value.coachGoal,
        daysPerWeek: Int = _config.value.daysPerWeek
    ) {
        val current = _config.value
        val switchedProvider = provider != current.provider
        val savedBaseForProvider = prefs.getString(keyForBase(provider), null)
        val savedModelForProvider = prefs.getString(keyForModel(provider), null)

        val nextBase = when {
            baseUrl != null -> baseUrl.trim()
            switchedProvider -> savedBaseForProvider ?: provider.defaultBaseUrl
            else -> current.baseUrl
        }
        val nextModel = when {
            model != null -> model.trim()
            switchedProvider -> savedModelForProvider ?: provider.defaultModel
            else -> current.model
        }

        prefs.edit()
            .putString(KEY_PROVIDER, provider.id)
            .putString(keyForBase(provider), nextBase)
            .putString(keyForModel(provider), nextModel)
            .putString(KEY_COACH_GOAL, coachGoal.id)
            .putInt(KEY_DAYS_PER_WEEK, daysPerWeek.coerceIn(2, 6))
            .apply()

        _config.value = current.copy(
            provider = provider,
            baseUrl = nextBase,
            model = nextModel,
            coachGoal = coachGoal,
            daysPerWeek = daysPerWeek.coerceIn(2, 6),
            hasApiKey = hasStoredApiKey(provider)
        )
    }

    @Synchronized
    fun setApiKey(provider: AiProvider, rawKey: String) {
        val trimmed = rawKey.trim()
        val keyPref = keyForSecret(provider)
        if (trimmed.isEmpty()) {
            prefs.edit().remove(keyPref).apply()
        } else {
            val sealed = encryptSecret(trimmed) ?: return
            prefs.edit().putString(keyPref, sealed).apply()
        }
        if (provider == _config.value.provider) {
            _config.value = _config.value.copy(hasApiKey = trimmed.isNotEmpty())
        }
    }

    fun getApiKey(provider: AiProvider = _config.value.provider): String {
        val blob = prefs.getString(keyForSecret(provider), null) ?: return ""
        return decryptSecret(blob).orEmpty()
    }

    @Synchronized
    fun saveCachedPlan(plan: StructuredAiPlan, providerModelLabel: String) {
        val obj = JSONObject().apply {
            put("readiness_summary", plan.readinessSummary)
            put("recovery_advice", plan.recoveryAdvice)
            put("sleep_recommendation", plan.sleepRecommendation)
            put("nutrition_hydration_tip", plan.nutritionHydrationTip)
            put("weekly_focus", plan.weeklyFocus)
            plan.rawFallback?.let { put("raw_fallback", it) }
            val daysArr = JSONArray()
            plan.days.forEach { d ->
                daysArr.put(
                    JSONObject()
                        .put("day", d.dayLabel)
                        .put("workout", d.workoutTitle)
                        .put("duration_min", d.durationMinutes)
                        .put("intensity", d.intensity)
                        .put("target_zone", d.targetZone)
                        .put("notes", d.notes)
                        .put("is_rest", d.isRestDay)
                )
            }
            put("days", daysArr)
        }
        val nowMs = System.currentTimeMillis()
        prefs.edit()
            .putString(KEY_CACHED_PLAN_JSON, obj.toString())
            .putString(KEY_CACHED_LABEL, providerModelLabel)
            .putLong(KEY_CACHED_TS, nowMs)
            .apply()
        _config.value = _config.value.copy(
            cachedPlan = plan,
            cachedProviderModel = providerModelLabel,
            cachedTimestampMs = nowMs
        )
    }

    @Synchronized
    fun clearCachedPlan() {
        prefs.edit()
            .remove(KEY_CACHED_PLAN_JSON)
            .remove(KEY_CACHED_LABEL)
            .remove(KEY_CACHED_TS)
            .apply()
        _config.value = _config.value.copy(
            cachedPlan = null,
            cachedProviderModel = null,
            cachedTimestampMs = 0L
        )
    }

    private fun hasStoredApiKey(provider: AiProvider): Boolean =
        !prefs.getString(keyForSecret(provider), null).isNullOrEmpty()

    private fun load(): AiCoachConfig {
        val provider = AiProvider.fromId(prefs.getString(KEY_PROVIDER, AiProvider.OFFLINE.id))
        val baseUrl = prefs.getString(keyForBase(provider), null) ?: provider.defaultBaseUrl
        val model = prefs.getString(keyForModel(provider), null) ?: provider.defaultModel
        val coachGoal = CoachGoal.fromId(prefs.getString(KEY_COACH_GOAL, CoachGoal.GENERAL_FITNESS.id))
        val daysPerWeek = prefs.getInt(KEY_DAYS_PER_WEEK, 4).coerceIn(2, 6)
        val cachedPlan = loadCachedPlan()
        return AiCoachConfig(
            provider = provider,
            baseUrl = baseUrl,
            model = model,
            coachGoal = coachGoal,
            daysPerWeek = daysPerWeek,
            hasApiKey = hasStoredApiKey(provider),
            cachedPlan = cachedPlan,
            cachedProviderModel = prefs.getString(KEY_CACHED_LABEL, null),
            cachedTimestampMs = prefs.getLong(KEY_CACHED_TS, 0L)
        )
    }

    private fun loadCachedPlan(): StructuredAiPlan? {
        val raw = prefs.getString(KEY_CACHED_PLAN_JSON, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val daysArr = obj.optJSONArray("days") ?: JSONArray()
            val days = (0 until daysArr.length()).mapNotNull { i ->
                val d = daysArr.optJSONObject(i) ?: return@mapNotNull null
                PlannedWorkoutDay(
                    dayIndex = i,
                    dayLabel = d.optString("day", "Day ${i + 1}"),
                    workoutTitle = d.optString("workout", "Session"),
                    durationMinutes = d.optInt("duration_min", 30),
                    intensity = d.optString("intensity", "Moderate"),
                    targetZone = d.optString("target_zone", "Zone 2"),
                    notes = d.optString("notes", ""),
                    isRestDay = d.optBoolean("is_rest", false)
                )
            }
            StructuredAiPlan(
                readinessSummary = obj.optString("readiness_summary", ""),
                recoveryAdvice = obj.optString("recovery_advice", ""),
                sleepRecommendation = obj.optString("sleep_recommendation", ""),
                nutritionHydrationTip = obj.optString("nutrition_hydration_tip", ""),
                weeklyFocus = obj.optString("weekly_focus", ""),
                days = days,
                rawFallback = obj.optString("raw_fallback", "").ifBlank { null }
            )
        }.getOrNull()
    }

    private fun encryptSecret(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(1 + iv.size + ciphertext.size)
        packed[0] = iv.size.toByte()
        System.arraycopy(iv, 0, packed, 1, iv.size)
        System.arraycopy(ciphertext, 0, packed, 1 + iv.size, ciphertext.size)
        Base64.encodeToString(packed, Base64.NO_WRAP)
    }.getOrNull()

    private fun decryptSecret(blob: String): String? = runCatching {
        val packed = Base64.decode(blob, Base64.NO_WRAP)
        val ivLen = packed[0].toInt() and 0xFF
        if (ivLen < 8 || packed.size <= 1 + ivLen) return null
        val iv = packed.copyOfRange(1, 1 + ivLen)
        val ciphertext = packed.copyOfRange(1 + ivLen, packed.size)
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun keyForBase(p: AiProvider) = "base_${p.id}"
    private fun keyForModel(p: AiProvider) = "model_${p.id}"
    private fun keyForSecret(p: AiProvider) = "secret_${p.id}"

    companion object {
        private const val PREFS_NAME = "cmf_ai_coach_v1"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "cmf_byok_ai_key_v1"
        private const val AES_GCM = "AES/GCM/NoPadding"

        private const val KEY_PROVIDER = "provider"
        private const val KEY_COACH_GOAL = "coach_goal"
        private const val KEY_DAYS_PER_WEEK = "days_per_week"
        private const val KEY_CACHED_PLAN_JSON = "cached_plan_json"
        private const val KEY_CACHED_LABEL = "cached_plan_label"
        private const val KEY_CACHED_TS = "cached_plan_ts"

        @Volatile
        private var instance: AiCoachStore? = null

        fun getInstance(context: Context): AiCoachStore =
            instance ?: synchronized(this) {
                instance ?: AiCoachStore(context.applicationContext).also { instance = it }
            }
    }
}
