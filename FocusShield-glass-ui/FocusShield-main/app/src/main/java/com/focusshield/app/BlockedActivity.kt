package com.focusshield.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat

class BlockedActivity : AppCompatActivity() {

    private val quotes = listOf(
        "The urge passes in about 10 minutes. You can outlast it.",
        "Every time you say no, the habit gets weaker.",
        "Your future self is watching. Make them proud.",
        "You are not missing out. You are choosing in.",
        "Breathe in slowly. Breathe out. Now go do something real."
    )

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val target = intent.getStringExtra("BLOCKED_TARGET") ?: "Distracting app"
        val prefs = getSharedPreferences("FocusShieldPrefs", Context.MODE_PRIVATE)
        val today = RuleManager.blockedToday(prefs)
        val density = resources.displayMetrics.density

        val root = FrameLayout(this)
        root.addView(AuroraView(this), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.glass(density, 34, strong = true)
            setPadding(dp(26), dp(36), dp(26), dp(30))
        }

        card.addView(TextView(this).apply {
            text = "🛡️"
            textSize = 54f
            gravity = Gravity.CENTER
        })
        card.addView(TextView(this).apply {
            text = "Not now."
            textSize = 30f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Palette.INK)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(10))
        })
        card.addView(TextView(this).apply {
            text = "Blocked: $target"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Palette.DANGER)
            background = GradientDrawable().apply {
                setColor(0x33FF6B7A)
                cornerRadius = dp(30).toFloat()
            }
            setPadding(dp(16), dp(7), dp(16), dp(7))
        })
        card.addView(TextView(this).apply {
            text = quotes.random()
            textSize = 16f
            setTextColor(Palette.MUTE)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.2f)
            setPadding(0, dp(22), 0, dp(14))
        })
        card.addView(TextView(this).apply {
            text = if (today <= 1) "First block today. Keep it going." else "$today distractions blocked today"
            textSize = 13f
            setTextColor(Palette.ACCENT_A)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(26))
        })
        card.addView(TextView(this).apply {
            text = "Back to home"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = Ui.accent(density, 26)
            setPadding(dp(24), dp(16), dp(24), dp(16))
            setOnClickListener { goHome() }
        })

        root.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
            setMargins(dp(24), 0, dp(24), 0)
        })
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        goHome()
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }
}
