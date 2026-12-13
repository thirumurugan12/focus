package com.focusshield.app

import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private var currentTab = 0 // 0 Home, 1 Rules, 2 Focus, 3 Insights, 4 Shield
    private var isUnlockedThisSession = false
    private var selectedMins = 25
    private var bottomInset = 0

    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var navBar: LinearLayout
    private lateinit var navTabs: List<TextView>

    private val ui = Handler(Looper.getMainLooper())
    private var tick: Runnable? = null

    private class Template(
        val emoji: String,
        val title: String,
        val sub: String,
        val colors: IntArray,
        val premium: Boolean,
        val rules: List<AppRule>
    )

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val root = FrameLayout(this)
        root.addView(AuroraView(this), FrameLayout.LayoutParams(MATCH, MATCH))

        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(44), dp(20), dp(120))
        }
        scroll.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.glass(resources.displayMetrics.density, 30, strong = true)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        navTabs = listOf(
            createNavTab("🏠", "Home", 0),
            createNavTab("🛡️", "Rules", 1),
            createNavTab("⏱️", "Focus", 2),
            createNavTab("📊", "Insights", 3),
            createNavTab("🔒", "Shield", 4)
        )
        navTabs.forEach { navBar.addView(it) }
        root.addView(navBar, FrameLayout.LayoutParams(MATCH, WRAP).apply {
            gravity = Gravity.BOTTOM
            setMargins(dp(16), 0, dp(16), dp(14))
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            bottomInset = bars.bottom
            content.setPadding(dp(20), bars.top + dp(16), dp(20), bars.bottom + dp(120))
            (navBar.layoutParams as FrameLayout.LayoutParams).bottomMargin = bars.bottom + dp(12)
            navBar.requestLayout()
            insets
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        checkPinGateAndRender()
    }

    override fun onPause() {
        stopTick()
        super.onPause()
    }

    private fun stopTick() {
        tick?.let { ui.removeCallbacks(it) }
        tick = null
    }

    private fun prefs(): SharedPreferences = getSharedPreferences("FocusShieldPrefs", Context.MODE_PRIVATE)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    // ---------------------------------------------------------------- PIN gate

    private fun checkPinGateAndRender() {
        val p = prefs()
        val mode = p.getString("security_mode", "NORMAL") ?: "NORMAL"
        val savedPin = p.getString("security_pin", "") ?: ""
        if ((mode == "LOCK" || mode == "STRICT") && savedPin.isNotEmpty() && !isUnlockedThisSession) {
            showPinVerifyDialog(savedPin)
        } else {
            renderCurrentTab()
        }
    }

    private fun showPinVerifyDialog(expectedPin: String) {
        val input = EditText(this).apply {
            hint = "Enter 4-digit PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            gravity = Gravity.CENTER
            textSize = 20f
        }
        AlertDialog.Builder(this)
            .setTitle("FocusShield is locked")
            .setMessage("Enter your PIN to open rules and security settings.")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Unlock") { _, _ ->
                if (input.text.toString() == expectedPin) {
                    isUnlockedThisSession = true
                    renderCurrentTab()
                } else {
                    Toast.makeText(this, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                    showPinVerifyDialog(expectedPin)
                }
            }
            .setNegativeButton("Exit") { _, _ -> finish() }
            .show()
    }

    // ---------------------------------------------------------------- shell: nav + render

    private fun createNavTab(emoji: String, label: String, index: Int): TextView {
        return TextView(this).apply {
            text = "$emoji\n$label"
            textSize = 11f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(Palette.MUTE)
            setPadding(dp(2), dp(8), dp(2), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
            setOnClickListener {
                currentTab = index
                scroll.scrollTo(0, 0)
                renderCurrentTab()
            }
        }
    }

    private fun updateNavHighlight() {
        navTabs.forEachIndexed { idx, btn ->
            if (idx == currentTab) {
                btn.setTextColor(Palette.INK)
                btn.background = Ui.glass(resources.displayMetrics.density, 22, strong = true)
            } else {
                btn.setTextColor(Palette.MUTE)
                btn.background = null
            }
        }
    }

    private fun renderCurrentTab() {
        stopTick()
        updateNavHighlight()
        content.removeAllViews()
        when (currentTab) {
            0 -> buildHomeTab()
            1 -> buildRulesTab()
            2 -> buildFocusTab()
            3 -> buildInsightsTab()
            4 -> buildShieldTab()
        }
        content.alpha = 0f
        content.animate().alpha(1f).setDuration(220).start()
    }

    // ---------------------------------------------------------------- small view helpers

    private fun glass(radiusDp: Int, strong: Boolean = false, tint: Int = 0): GradientDrawable =
        Ui.glass(resources.displayMetrics.density, radiusDp, strong, tint)

    private fun tx(t: String, sp: Float, color: Int = Palette.INK, bold: Boolean = false): TextView {
        return TextView(this).apply {
            text = t
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(dp(l), dp(t), dp(r), dp(b)) }

    private fun card(strong: Boolean = false, bottom: Int = 14, tint: Int = 0): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(26, strong, tint)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, bottom)
        }
    }

    private fun pill(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = Ui.accent(resources.displayMetrics.density, 22)
            setPadding(dp(16), dp(9), dp(16), dp(9))
            setOnClickListener { onClick() }
        }
    }

    private fun badge(label: String): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0D1030"))
            background = GradientDrawable().apply {
                setColor(Palette.ACCENT_A)
                cornerRadius = dp(20).toFloat()
            }
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
    }

    private fun sectionTitle(t: String) {
        content.addView(tx(t, 17f, Palette.INK, true).apply { setPadding(dp(2), dp(10), 0, dp(12)) })
    }

    private fun addHeader(title: String, subtitle: String?, right: View?) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(16))
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        col.addView(tx(title, 28f, Palette.INK, true))
        if (subtitle != null) {
            col.addView(tx(subtitle, 13f, Palette.MUTE).apply { setPadding(0, dp(3), 0, 0) })
        }
        row.addView(col)
        if (right != null) row.addView(right)
        content.addView(row)
    }

    private fun premiumPill(): View =
        if (Premium.isPremium(this)) badge("PRO") else pill("Go Premium") { showPaywall() }

    private fun styledSwitch(checked: Boolean, onChange: (Boolean) -> Unit): Switch {
        return Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Palette.ACCENT_A, 0x40FFFFFF)
            )
            setOnCheckedChangeListener { _, c -> onChange(c) }
        }
    }

    private fun appIcon(pkg: String, isWebsite: Boolean, sizeDp: Int): View {
        if (!isWebsite) {
            try {
                val d = packageManager.getApplicationIcon(pkg)
                return ImageView(this).apply {
                    setImageDrawable(d)
                    layoutParams = lp(dp(sizeDp), dp(sizeDp), 0f, 0, 0, 12, 0)
                }
            } catch (_: Exception) {
            }
        }
        return TextView(this).apply {
            text = if (isWebsite) "🌐" else "📱"
            textSize = 18f
            gravity = Gravity.CENTER
            background = glass(13, true)
            layoutParams = lp(dp(sizeDp), dp(sizeDp), 0f, 0, 0, 12, 0)
        }
    }

    private fun appLabel(pkg: String): String {
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun fmtMins(mins: Int): String = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"

    private fun permissionBanner(title: String, sub: String, rows: List<Pair<String, () -> Unit>>) {
        val c = card(false, 14, 0x33FF6B7A)
        c.addView(tx(title, 16f, Palette.INK, true))
        c.addView(tx(sub, 13f, Palette.MUTE).apply { setPadding(0, dp(3), 0, dp(8)) })
        for ((label, action) in rows) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(tx(label, 13.5f).apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) })
            row.addView(TextView(this).apply {
                text = "Fix"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    setColor(Palette.DANGER)
                    cornerRadius = dp(14).toFloat()
                }
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setOnClickListener { action() }
            })
            c.addView(row)
        }
        content.addView(c)
    }

    private fun accessibilityRow(): Pair<String, () -> Unit> =
        "Allow blocking (Accessibility)" to { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

    private fun usageRow(): Pair<String, () -> Unit> =
        "Allow usage access (screen time)" to { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }

    // ---------------------------------------------------------------- bottom sheet

    private fun showSheet(build: (LinearLayout, () -> Unit) -> Unit) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val r = dp(32).toFloat()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Palette.SHEET)
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                setStroke(1, Palette.GLASS_EDGE)
            }
            setPadding(dp(22), dp(12), dp(22), dp(26) + bottomInset)
        }
        box.addView(View(this).apply {
            background = GradientDrawable().apply {
                setColor(0x40FFFFFF)
                cornerRadius = dp(3).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(5)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(16)
            }
        })
        build(box) { dialog.dismiss() }
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(MATCH, WRAP)
            setGravity(Gravity.BOTTOM)
        }
        dialog.show()
    }

    private fun isDebuggable(): Boolean = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun showPaywall() {
        showSheet { box, dismiss ->
            box.addView(tx("Stay free of the scroll", 24f, Palette.INK, true))
            box.addView(tx("Lock in the habits that actually stick.", 14f, Palette.MUTE).apply {
                setPadding(0, dp(6), 0, dp(16))
            })

            var yearly = true
            val plans = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun planBg(sel: Boolean): GradientDrawable = GradientDrawable().apply {
                setColor(if (sel) 0x33FFFFFF else 0x14FFFFFF)
                cornerRadius = dp(20).toFloat()
                setStroke(dp(if (sel) 2 else 1), if (sel) Palette.ACCENT_A else Palette.GLASS_EDGE)
            }
            fun planView(title: String, price: String, sub: String, gapRight: Int): LinearLayout {
                return LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(10), dp(16), dp(10), dp(16))
                    layoutParams = lp(0, WRAP, 1f, 0, 0, gapRight, 0)
                    addView(tx(title, 12f, Palette.MUTE).apply { gravity = Gravity.CENTER })
                    addView(tx(price, 26f, Palette.INK, true).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, dp(2))
                    })
                    addView(tx(sub, 12f, Palette.MUTE).apply { gravity = Gravity.CENTER })
                }
            }
            val monthly = planView("Monthly", Premium.PRICE_MONTH, "per month", 10)
            val yearlyView = planView("Yearly, best value", Premium.PRICE_YEAR, "about ₹17 a month", 0)
            fun refresh() {
                monthly.background = planBg(!yearly)
                yearlyView.background = planBg(yearly)
            }
            monthly.setOnClickListener { yearly = false; refresh() }
            yearlyView.setOnClickListener { yearly = true; refresh() }
            refresh()
            plans.addView(monthly)
            plans.addView(yearlyView)
            box.addView(plans)

            val perks = listOf(
                "Unlimited rules for apps and sites",
                "Lock Mode and Strict Mode (PIN, anti-uninstall)",
                "Full lockdown template",
                "Weekly screen time insights"
            )
            box.addView(View(this).apply { layoutParams = lp(MATCH, dp(14)) })
            for (p in perks) {
                box.addView(tx("✓  $p", 14.5f).apply { setPadding(dp(2), dp(5), 0, dp(5)) })
            }
            box.addView(TextView(this).apply {
                text = "Start 7-day free trial"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = Ui.accent(resources.displayMetrics.density, 24)
                setPadding(dp(20), dp(17), dp(20), dp(17))
                layoutParams = lp(MATCH, WRAP, 0f, 0, 20, 0, 0)
                setOnClickListener {
                    if (isDebuggable()) {
                        Premium.setPremium(this@MainActivity, true)
                        Toast.makeText(this@MainActivity, "Premium unlocked (debug build only)", Toast.LENGTH_LONG).show()
                        dismiss()
                        renderCurrentTab()
                    } else {
                        // TODO: start Google Play Billing flow here.
                        Toast.makeText(this@MainActivity, "Payments are coming soon", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
    }

    // ---------------------------------------------------------------- HOME

    private fun buildHomeTab() {
        val p = prefs()
        val hasAcc = isAccessibilityEnabled()
        val hasUsage = hasUsageStatsPermission()
        val secMode = p.getString("security_mode", "NORMAL") ?: "NORMAL"
        val modeLabel = secMode.lowercase().replaceFirstChar { it.uppercase() }

        addHeader(
            "FocusShield",
            if (hasAcc) "Shield active, $modeLabel mode" else "Setup needed",
            premiumPill()
        )

        val missing = mutableListOf<Pair<String, () -> Unit>>()
        if (!hasAcc) missing.add(accessibilityRow())
        if (!hasUsage) missing.add(usageRow())
        if (missing.isNotEmpty()) {
            permissionBanner("Blocking is off", "Grant permission to start blocking.", missing)
        }

        val totalMins = if (hasUsage) RuleManager.getTodayTotalMinutes(this) else 0
        val goal = 240
        val hero = card(strong = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(24), dp(18), dp(22))
        }
        val ringBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(210), dp(210)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
        }
        val ring = RingView(this).apply { progress = if (hasUsage) totalMins.toFloat() / goal else 0f }
        ringBox.addView(ring, FrameLayout.LayoutParams(MATCH, MATCH))
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        center.addView(tx("Screen time today", 13f, Palette.MUTE).apply { gravity = Gravity.CENTER })
        center.addView(tx(if (hasUsage) fmtMins(totalMins) else "--", 40f, Palette.INK, true).apply { gravity = Gravity.CENTER })
        ringBox.addView(center, FrameLayout.LayoutParams(MATCH, MATCH))
        hero.addView(ringBox)
        val goalText = when {
            !hasUsage -> "Allow usage access to see your time"
            totalMins <= goal -> "${fmtMins(goal - totalMins)} left of your 4h goal"
            else -> "${fmtMins(totalMins - goal)} over your 4h goal"
        }
        val goalColor = if (!hasUsage || totalMins <= goal) Palette.ACCENT_A else Palette.AMBER
        hero.addView(tx(goalText, 12.5f, goalColor, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0x22FFFFFF)
                cornerRadius = dp(20).toFloat()
            }
            setPadding(dp(14), dp(6), dp(14), dp(6))
        })
        content.addView(hero)

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 14)
        }
        fun stat(label: String, value: String, leftGap: Int, rightGap: Int): LinearLayout =
            card(bottom = 0).apply {
                layoutParams = lp(0, WRAP, 1f, leftGap, 0, rightGap, 0)
                addView(tx(label, 12.5f, Palette.MUTE))
                addView(tx(value, 30f, Palette.INK, true).apply { setPadding(0, dp(6), 0, 0) })
            }
        statsRow.addView(stat("Blocked today", "${RuleManager.blockedToday(p)}", 0, 6))
        statsRow.addView(stat("Blocked in total", "${p.getInt("blocked_count", 0)}", 6, 0))
        content.addView(statsRow)

        if (hasUsage) {
            val top = RuleManager.getTopUsedApps(this).take(4)
            if (top.isNotEmpty()) {
                val c = card()
                c.addView(tx("Where your attention goes", 17f, Palette.INK, true).apply { setPadding(0, 0, 0, dp(14)) })
                addUsageRows(c, top)
                content.addView(c)
            }
        }
    }

    private fun addUsageRows(c: LinearLayout, top: List<Pair<String, Int>>) {
        val maxMins = (top.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
        for ((pkg, mins) in top) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 14)
            }
            row.addView(appIcon(pkg, false, 40))
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            }
            col.addView(tx(appLabel(pkg), 14.5f, Palette.INK, true))
            val track = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    setColor(0x24FFFFFF)
                    cornerRadius = dp(5).toFloat()
                }
                layoutParams = lp(MATCH, dp(7), 0f, 0, 7, 0, 0)
            }
            val fill = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Palette.ACCENT_A, Palette.ACCENT_B)
                ).apply { cornerRadius = dp(5).toFloat() }
            }
            track.addView(fill, FrameLayout.LayoutParams(MATCH, MATCH))
            track.post {
                val w = (track.width * (mins.toFloat() / maxMins)).toInt().coerceAtLeast(dp(8))
                fill.layoutParams = FrameLayout.LayoutParams(w, MATCH)
            }
            col.addView(track)
            row.addView(col)
            row.addView(tx(fmtMins(mins), 13.5f, Palette.MUTE, true).apply { setPadding(dp(12), 0, 0, 0) })
            c.addView(row)
        }
    }

    // ---------------------------------------------------------------- RULES

    private fun buildRulesTab() {
        addHeader("Rules", "What gets blocked, and when", pill("+ New") { showAddRuleSheet() })

        if (!isAccessibilityEnabled()) {
            permissionBanner("Blocking is off", "Grant permission to start blocking.", listOf(accessibilityRow()))
        }

        val rules = RuleManager.getRules(this)
        val adult = rules.filter { RuleManager.isAdultRule(it) }
        val others = rules.filter { !RuleManager.isAdultRule(it) }

        if (others.isEmpty() && adult.isEmpty()) {
            val empty = card()
            empty.addView(tx("No rules yet", 16f, Palette.INK, true))
            empty.addView(tx("Pick a quick start below or tap + New.", 13f, Palette.MUTE).apply { setPadding(0, dp(4), 0, 0) })
            content.addView(empty)
        }

        if (adult.isNotEmpty()) content.addView(adultShieldCard(adult))
        for (r in others) content.addView(ruleCard(r))

        sectionTitle("Quick starts")
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (t in templates()) strip.addView(templateCard(t))
        content.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        })
    }

    private fun ruleCard(rule: AppRule): View {
        val c = card(bottom = 12)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(appIcon(rule.id, rule.isWebsite, 42))
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        col.addView(tx(rule.label, 16f, Palette.INK, true))
        col.addView(tx(RuleManager.formatRuleSummary(this, rule), 12.5f, Palette.MUTE).apply {
            setPadding(0, dp(4), dp(8), 0)
        })
        row.addView(col)
        row.addView(styledSwitch(rule.enabled) { checked ->
            RuleManager.addOrUpdateRule(this, rule.copy(enabled = checked))
        })
        c.addView(row)
        c.setOnClickListener { showConfigureRuleDialog(rule.id, rule.label, rule.isWebsite, rule) }
        return c
    }

    private fun adultShieldCard(adult: List<AppRule>): View {
        val c = card(bottom = 12)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = "🛡️"
            textSize = 20f
            gravity = Gravity.CENTER
            background = glass(13, true)
            layoutParams = lp(dp(42), dp(42), 0f, 0, 0, 12, 0)
        })
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        col.addView(tx("Adult content shield", 16f, Palette.INK, true))
        col.addView(tx("Always blocked, ${adult.size} sites", 12.5f, Palette.MUTE).apply { setPadding(0, dp(4), dp(8), 0) })
        row.addView(col)
        row.addView(styledSwitch(adult.all { it.enabled }) { checked ->
            adult.forEach { RuleManager.addOrUpdateRule(this, it.copy(enabled = checked)) }
        })
        c.addView(row)
        return c
    }

    private fun templates(): List<Template> {
        val apps = listOf(
            "com.instagram.android" to "Instagram",
            "com.google.android.youtube" to "YouTube",
            "com.facebook.katana" to "Facebook"
        )
        val sites = listOf("instagram.com", "youtube.com", "facebook.com")

        fun appRules(mode: String, sh: Int = 0, sm: Int = 0, eh: Int = 0, em: Int = 0, limit: Int = 30) =
            apps.map { AppRule(it.first, it.second, false, mode, sh, sm, eh, em, limit, true) }

        fun siteRules(mode: String, sh: Int = 0, sm: Int = 0, eh: Int = 0, em: Int = 0) =
            sites.map { AppRule(it, it, true, mode, sh, sm, eh, em, 30, true) }

        return listOf(
            Template("📵", "Social detox", "30 min a day", intArrayOf(0xFF6A57F5.toInt(), 0xFF2A1F7A.toInt()), false,
                appRules("DAILY_LIMIT", limit = 30)),
            Template("🌙", "Bedtime", "11 pm to 6 am", intArrayOf(0xFF3A2A8C.toInt(), 0xFF0E1240.toInt()), false,
                appRules("SCHEDULE_BLOCK", 23, 0, 6, 0) + siteRules("SCHEDULE_BLOCK", 23, 0, 6, 0)),
            Template("🎯", "Deep work", "9 am to 1 pm", intArrayOf(0xFF0F766E.toInt(), 0xFF0D1030.toInt()), false,
                appRules("SCHEDULE_BLOCK", 9, 0, 13, 0) + siteRules("SCHEDULE_BLOCK", 9, 0, 13, 0)),
            Template("🛡️", "Adult shield", "Always on, free", intArrayOf(0xFF9D2B6B.toInt(), 0xFF1A1040.toInt()), false,
                RuleManager.ADULT_DOMAINS.map { AppRule(it, it, true, "ALWAYS") }),
            Template("🔒", "Full lockdown", "No exceptions", intArrayOf(0xFFB45309.toInt(), 0xFF2A1040.toInt()), true,
                appRules("ALWAYS") + siteRules("ALWAYS"))
        )
    }

    private fun templateCard(t: Template): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, t.colors).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(1, Palette.GLASS_EDGE)
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = lp(dp(156), dp(176), 0f, 0, 0, 12, 0)
            setOnClickListener { applyTemplate(t) }
        }
        c.addView(tx(t.emoji, 30f))
        c.addView(tx(t.title, 16f, Palette.INK, true).apply { setPadding(0, dp(6), 0, 0) })
        c.addView(tx(t.sub, 12f, Palette.MUTE))
        if (t.premium && !Premium.isPremium(this)) {
            c.addView(badge("PRO").apply { layoutParams = lp(WRAP, WRAP, 0f, 0, 8, 0, 0) })
        }
        return c
    }

    private fun applyTemplate(t: Template) {
        val premium = Premium.isPremium(this)
        if (t.premium && !premium) {
            showPaywall()
            return
        }
        val existing = RuleManager.getRules(this)
        val existingIds = existing.map { it.id.lowercase() }.toSet()
        val newUserRules = t.rules.filter { !RuleManager.isAdultRule(it) && it.id.lowercase() !in existingIds }
        if (!premium && RuleManager.userRuleCount(existing) + newUserRules.size > Premium.FREE_RULE_LIMIT) {
            showPaywall()
            return
        }
        t.rules.reversed().forEach { RuleManager.addOrUpdateRule(this, it) }
        Toast.makeText(this, "${t.title} added", Toast.LENGTH_SHORT).show()
        renderCurrentTab()
    }

    private fun canAddRule(): Boolean {
        if (Premium.isPremium(this)) return true
        if (RuleManager.userRuleCount(RuleManager.getRules(this)) >= Premium.FREE_RULE_LIMIT) {
            showPaywall()
            return false
        }
        return true
    }

    // ---------------------------------------------------------------- add / configure rule

    private fun showAddRuleSheet() {
        if (!canAddRule()) return
        showSheet { box, dismiss ->
            box.addView(tx("New rule", 22f, Palette.INK, true).apply { setPadding(0, 0, 0, dp(14)) })
            fun option(emoji: String, title: String, sub: String, action: () -> Unit) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = glass(22)
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 12)
                    setOnClickListener { dismiss(); action() }
                }
                row.addView(tx(emoji, 24f).apply { setPadding(0, 0, dp(14), 0) })
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
                }
                col.addView(tx(title, 16f, Palette.INK, true))
                col.addView(tx(sub, 12.5f, Palette.MUTE))
                row.addView(col)
                row.addView(tx("›", 22f, Palette.MUTE))
                box.addView(row)
            }
            option("📱", "Block an app", "Instagram, YouTube, games") { showInstalledAppsPicker() }
            option("🌐", "Block a website", "instagram.com, reddit.com") { showAddWebsiteDialog() }
        }
    }

    private fun showInstalledAppsPicker() {
        val pm = packageManager
        val apps = pm.getInstalledApplications(0)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || it.packageName == "com.google.android.youtube" }
            .filter { it.packageName != packageName }
            .map { it.loadLabel(pm).toString() to it.packageName }
            .sortedBy { it.first.lowercase() }

        val labels = apps.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose an app")
            .setItems(labels) { _, idx ->
                val (appName, pkgName) = apps[idx]
                showConfigureRuleDialog(pkgName, appName, false, null)
            }
            .show()
    }

    private fun showAddWebsiteDialog() {
        val input = EditText(this).apply {
            hint = "e.g. youtube.com or reddit.com"
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        AlertDialog.Builder(this)
            .setTitle("Block a website")
            .setView(input)
            .setPositiveButton("Next") { _, _ ->
                val domain = input.text.toString().trim().lowercase(Locale.US)
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .removePrefix("www.")
                if (domain.contains(".")) {
                    showConfigureRuleDialog(domain, domain, true, null)
                } else {
                    Toast.makeText(this, "Enter a valid domain (e.g. x.com)", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showConfigureRuleDialog(id: String, label: String, isWebsite: Boolean, existing: AppRule?) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(14), dp(22), dp(8))
        }

        val modes = if (isWebsite) {
            arrayOf("Always block (24/7)", "Allow only during specific hours", "Block during specific hours")
        } else {
            arrayOf(
                "Always block (24/7)",
                "Allow only during specific hours",
                "Block during specific hours",
                "Daily time limit"
            )
        }

        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, modes)
        }
        existing?.let {
            val pos = when (it.mode) {
                "ALWAYS" -> 0
                "SCHEDULE_ALLOW" -> 1
                "SCHEDULE_BLOCK" -> 2
                else -> 3
            }
            if (pos < modes.size) spinner.setSelection(pos)
        }
        container.addView(TextView(this).apply {
            text = "Control type"
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        })
        container.addView(spinner)

        var startH = existing?.startHour ?: 8
        var startM = existing?.startMinute ?: 0
        var endH = existing?.endHour ?: 9
        var endM = existing?.endMinute ?: 0

        val timeBtn = android.widget.Button(this).apply {
            text = String.format(Locale.US, "Hours: %02d:%02d to %02d:%02d", startH, startM, endH, endM)
            setOnClickListener {
                TimePickerDialog(this@MainActivity, { _, h1, m1 ->
                    startH = h1; startM = m1
                    TimePickerDialog(this@MainActivity, { _, h2, m2 ->
                        endH = h2; endM = m2
                        text = String.format(Locale.US, "Hours: %02d:%02d to %02d:%02d", startH, startM, endH, endM)
                    }, endH, endM, false).show()
                }, startH, startM, false).show()
            }
        }
        container.addView(timeBtn)

        val limitInput = EditText(this).apply {
            hint = "Daily limit in minutes (e.g. 30)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((existing?.dailyLimitMinutes ?: 30).toString())
        }
        if (!isWebsite) container.addView(limitInput)

        val builder = AlertDialog.Builder(this)
            .setTitle(label)
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val modeCode = when (spinner.selectedItemPosition) {
                    0 -> "ALWAYS"
                    1 -> "SCHEDULE_ALLOW"
                    2 -> "SCHEDULE_BLOCK"
                    else -> "DAILY_LIMIT"
                }
                val mins = limitInput.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 30
                RuleManager.addOrUpdateRule(
                    this,
                    AppRule(id, label, isWebsite, modeCode, startH, startM, endH, endM, mins, true)
                )
                renderCurrentTab()
            }
            .setNegativeButton("Cancel", null)

        if (existing != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                RuleManager.removeRule(this, id)
                renderCurrentTab()
            }
        }
        builder.show()
    }

    // ---------------------------------------------------------------- FOCUS

    private fun buildFocusTab() {
        addHeader("Focus", "Block everything on your list, right now", null)

        if (!isAccessibilityEnabled()) {
            permissionBanner("Blocking is off", "Turn it on so focus sessions can block apps.", listOf(accessibilityRow()))
        }

        val p = prefs()
        val active = RuleManager.focusRemainingMs(this) > 0L

        val hero = card(strong = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(24), dp(18), dp(22))
        }
        val ringBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(230), dp(230)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        }
        val ring = RingView(this)
        ringBox.addView(ring, FrameLayout.LayoutParams(MATCH, MATCH))
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val big = tx("", 46f, Palette.INK, true).apply { gravity = Gravity.CENTER }
        val sub = tx("", 13f, Palette.MUTE).apply { gravity = Gravity.CENTER }
        center.addView(big)
        center.addView(sub)
        ringBox.addView(center, FrameLayout.LayoutParams(MATCH, MATCH))
        hero.addView(ringBox)

        fun fmt(totalSec: Long): String =
            String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)

        fun update() {
            val rem = RuleManager.focusRemainingMs(this)
            if (rem > 0L) {
                val total = p.getLong(RuleManager.KEY_FOCUS_TOTAL, 1L).coerceAtLeast(1L)
                ring.progress = rem.toFloat() / total
                big.text = fmt(rem / 1000L)
                sub.text = "Stay with it"
            } else {
                ring.progress = 1f
                big.text = fmt(selectedMins * 60L)
                sub.text = "Ready to focus"
            }
        }
        update()

        if (!active) {
            val chips = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 16)
            }
            for (m in listOf(15, 25, 45, 60)) {
                val sel = m == selectedMins
                chips.addView(TextView(this).apply {
                    text = if (m == 60) "1 hr" else "$m min"
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Palette.INK)
                    gravity = Gravity.CENTER
                    background = if (sel) Ui.accent(resources.displayMetrics.density, 22) else glass(22)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = lp(WRAP, WRAP, 0f, 4, 0, 4, 0)
                    setOnClickListener {
                        selectedMins = m
                        renderCurrentTab()
                    }
                })
            }
            hero.addView(chips)
        }

        hero.addView(TextView(this).apply {
            text = if (active) "End session" else "Start focus session"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = if (active) glass(24, true) else Ui.accent(resources.displayMetrics.density, 24)
            setPadding(dp(20), dp(17), dp(20), dp(17))
            layoutParams = lp(MATCH, WRAP)
            setOnClickListener {
                if (active) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("End session early?")
                        .setMessage("You were doing well. You can start another any time.")
                        .setPositiveButton("End session") { _, _ ->
                            p.edit().putLong(RuleManager.KEY_FOCUS_UNTIL, 0L).apply()
                            renderCurrentTab()
                        }
                        .setNegativeButton("Keep going", null)
                        .show()
                } else if (!isAccessibilityEnabled()) {
                    Toast.makeText(this@MainActivity, "Turn on blocking first", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                } else {
                    val ms = selectedMins * 60_000L
                    p.edit()
                        .putLong(RuleManager.KEY_FOCUS_UNTIL, System.currentTimeMillis() + ms)
                        .putLong(RuleManager.KEY_FOCUS_TOTAL, ms)
                        .apply()
                    renderCurrentTab()
                }
            }
        })
        content.addView(hero)

        val info = card()
        info.addView(tx("During a session", 17f, Palette.INK, true).apply { setPadding(0, 0, 0, dp(8)) })
        for (line in listOf(
            "Every rule that is switched on stays blocked",
            "Schedules and limits are ignored until the timer ends",
            "Ending early takes a confirmation, so think twice"
        )) {
            info.addView(tx("✓  $line", 14f, Palette.MUTE).apply { setPadding(0, dp(4), 0, dp(4)) })
        }
        content.addView(info)

        if (active) {
            val r = object : Runnable {
                override fun run() {
                    if (RuleManager.focusRemainingMs(this@MainActivity) <= 0L) {
                        Toast.makeText(this@MainActivity, "Session complete. Nice work.", Toast.LENGTH_LONG).show()
                        renderCurrentTab()
                        return
                    }
                    update()
                    ui.postDelayed(this, 1000L)
                }
            }
            tick = r
            ui.postDelayed(r, 1000L)
        }
    }

    // ---------------------------------------------------------------- INSIGHTS

    private fun buildInsightsTab() {
        addHeader("Insights", "How your attention is spent", premiumPill())

        if (!hasUsageStatsPermission()) {
            permissionBanner("Usage access needed", "Allow it to see your screen time.", listOf(usageRow()))
            return
        }

        val weekly = RuleManager.getWeeklyTotals(this)
        val frame = FrameLayout(this).apply { layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, 14) }
        val chart = card(bottom = 0)
        val avg = if (weekly.isEmpty()) 0 else weekly.sumOf { it.second } / weekly.size
        chart.addView(tx("This week", 17f, Palette.INK, true))
        chart.addView(tx("Average ${fmtMins(avg)} a day", 12.5f, Palette.MUTE).apply { setPadding(0, dp(3), 0, dp(14)) })
        val maxV = (weekly.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
        val bars = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = lp(MATCH, dp(150))
        }
        for ((day, m) in weekly) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
            }
            val h = (dp(110) * m / maxV).coerceAtLeast(dp(6))
            col.addView(View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Palette.ACCENT_A, Palette.ACCENT_B)
                ).apply { cornerRadius = dp(8).toFloat() }
                layoutParams = LinearLayout.LayoutParams(dp(20), h).apply { bottomMargin = dp(6) }
            })
            col.addView(tx(day, 11f, Palette.MUTE).apply { gravity = Gravity.CENTER })
            bars.addView(col)
        }
        chart.addView(bars)
        frame.addView(chart, FrameLayout.LayoutParams(MATCH, WRAP))

        if (!Premium.isPremium(this)) {
            val veil = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(0xD90D1030.toInt())
                    cornerRadius = dp(26).toFloat()
                }
                setOnClickListener { showPaywall() }
            }
            veil.addView(tx("🔒  Premium insight", 16f, Palette.INK, true))
            veil.addView(tx("See your week at a glance", 13f, Palette.MUTE).apply { setPadding(0, dp(4), 0, dp(12)) })
            veil.addView(pill("Unlock") { showPaywall() })
            frame.addView(veil, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        content.addView(frame)

        val top = RuleManager.getTopUsedApps(this)
        if (top.isNotEmpty()) {
            val c = card()
            c.addView(tx("Today by app", 17f, Palette.INK, true).apply { setPadding(0, 0, 0, dp(14)) })
            addUsageRows(c, top)
            content.addView(c)
        }
    }

    // ---------------------------------------------------------------- SHIELD (security + premium)

    private fun buildShieldTab() {
        val p = prefs()
        val currentMode = p.getString("security_mode", "NORMAL") ?: "NORMAL"
        val premium = Premium.isPremium(this)

        addHeader("Shield", "Make it hard to give in", null)

        if (!premium) {
            val c = card(strong = true)
            c.addView(tx("FocusShield Premium", 18f, Palette.INK, true))
            c.addView(tx("${Premium.PRICE_YEAR} a year. Unlimited rules, Lock and Strict mode, weekly insights.", 13.5f, Palette.MUTE).apply {
                setPadding(0, dp(6), 0, dp(14))
            })
            c.addView(pill("See plans") { showPaywall() })
            content.addView(c)
        }

        content.addView(modeCard(
            "🟢 Normal mode", "Change rules or pause the shield any time.", currentMode == "NORMAL", false
        ) {
            p.edit().putString("security_mode", "NORMAL").apply()
            renderCurrentTab()
        })
        content.addView(modeCard(
            "🔐 Lock mode", "Needs your 4-digit PIN to open FocusShield or change rules.",
            currentMode == "LOCK", !premium
        ) {
            if (premium) promptSetPinAndActivate("LOCK") else showPaywall()
        })
        content.addView(modeCard(
            "🛡️ Strict mode", "PIN protected, and blocks Settings and the installer so the shield can't be switched off or uninstalled.",
            currentMode == "STRICT", !premium
        ) {
            if (premium) promptSetPinAndActivate("STRICT") else showPaywall()
        })
    }

    private fun modeCard(title: String, desc: String, isActive: Boolean, locked: Boolean, onSelect: () -> Unit): LinearLayout {
        val c = card(strong = isActive, tint = if (isActive) 0x2638BDF8 else 0)
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(tx(title, 17f, Palette.INK, true).apply { layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f) })
        if (isActive) top.addView(badge("ACTIVE"))
        else if (locked) top.addView(badge("PRO"))
        c.addView(top)
        c.addView(tx(desc, 13f, Palette.MUTE).apply { setPadding(0, dp(8), 0, 0) })
        c.setOnClickListener { onSelect() }
        return c
    }

    private fun promptSetPinAndActivate(targetMode: String) {
        val p = prefs()
        val input = EditText(this).apply {
            hint = "Create a 4-digit PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            gravity = Gravity.CENTER
            textSize = 20f
        }
        AlertDialog.Builder(this)
            .setTitle("Set security PIN")
            .setMessage("Remember this PIN. You will need it to unlock FocusShield.")
            .setView(input)
            .setPositiveButton("Activate") { _, _ ->
                val pin = input.text.toString().trim()
                if (pin.length == 4) {
                    p.edit()
                        .putString("security_pin", pin)
                        .putString("security_mode", targetMode)
                        .apply()
                    isUnlockedThisSession = true
                    renderCurrentTab()
                } else {
                    Toast.makeText(this, "Enter exactly 4 digits", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------------------------------------------------------- permissions

    private fun isAccessibilityEnabled(): Boolean {
        val expectedService = "$packageName/${AppBlockerService::class.java.canonicalName}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expectedService, ignoreCase = true)) return true
        }
        return false
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}
