package com.focusshield.app

import android.content.Context

/**
 * Premium state. Billing is NOT connected yet: isPremium() only reads a local flag.
 * Replace setPremium() calls with a verified Google Play Billing purchase before release.
 */
object Premium {
    const val FREE_RULE_LIMIT = 5
    const val PRICE_MONTH = "₹49"
    const val PRICE_YEAR = "₹199"

    private const val PREF_NAME = "FocusShieldPrefs"
    private const val KEY = "is_premium"

    fun isPremium(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun setPremium(context: Context, value: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}
