package com.cmfwatch.companion.storage

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    FRENCH("fr");

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            val clean = tag?.trim().orEmpty().lowercase(Locale.ROOT)
            return when {
                clean.startsWith("fr") -> FRENCH
                clean.startsWith("en") -> ENGLISH
                else -> SYSTEM
            }
        }
    }
}

object AppLocaleManager {

    private const val PREFS_NAME = "cmf_app_locale"
    private const val KEY_LANG_TAG = "language_tag"

    fun currentLanguage(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val sysLocales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (sysLocales != null && !sysLocales.isEmpty) {
                return AppLanguage.fromTag(sysLocales[0]?.toLanguageTag())
            }
        }
        val tag = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANG_TAG, "")
        return AppLanguage.fromTag(tag)
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        val appCtx = context.applicationContext
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG_TAG, language.tag)
            .apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = appCtx.getSystemService(LocaleManager::class.java)
            lm?.applicationLocales = if (language == AppLanguage.SYSTEM) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.tag)
            }
        } else {
            val targetLocale = if (language == AppLanguage.SYSTEM) {
                appCtx.resources.configuration.locales.get(0) ?: Locale.getDefault()
            } else {
                Locale.forLanguageTag(language.tag)
            }
            Locale.setDefault(targetLocale)
        }
    }

    fun wrap(base: Context): Context {
        val lang = currentLanguage(base)
        if (lang == AppLanguage.SYSTEM) {
            val sysLocale = base.resources.configuration.locales.get(0)
            if (sysLocale != null) Locale.setDefault(sysLocale)
            return base
        }

        val locale = Locale.forLanguageTag(lang.tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
        }
        return base.createConfigurationContext(config)
    }
}
