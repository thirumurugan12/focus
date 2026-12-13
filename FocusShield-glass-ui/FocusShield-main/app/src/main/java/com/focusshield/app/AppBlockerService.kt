package com.focusshield.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AppBlockerService : AccessibilityService() {

    private val browserPackages = setOf(
        "com.android.chrome",
        "com.brave.browser",
        "com.brave.browser_beta",
        "com.brave.browser_nightly",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.microsoft.emmx",
        "org.mozilla.firefox",
        "com.kiwibrowser.browser",
        "com.sec.android.app.sbrowser",
        "com.mi.globalbrowser",
        "com.android.browser"
    )

    private val safeWhitelist = setOf(
        "com.focusshield.app",
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "com.whatsapp",
        "com.google.android.apps.maps",
        "com.android.dialer",
        "com.miui.home",
        "com.android.systemui"
    )

    private val handler = Handler(Looper.getMainLooper())
    private var lastActivityLaunchTime = 0L
    private var lastCountIncrementTime = 0L

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            try {
                scanActiveScreen(null)
            } catch (_: Exception) {
            }
            handler.postDelayed(this, 160L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        handler.removeCallbacks(watchdogRunnable)
        handler.post(watchdogRunnable)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        scanActiveScreen(event)
    }

    private fun scanActiveScreen(event: AccessibilityEvent?) {
        val rootNode = rootInActiveWindow
        val activePkg = rootNode?.packageName?.toString()
            ?: event?.packageName?.toString()
            ?: return

        if (activePkg in safeWhitelist) return

        val prefs = getSharedPreferences("FocusShieldPrefs", Context.MODE_PRIVATE)
        val securityMode = prefs.getString("security_mode", "NORMAL") ?: "NORMAL"

        // Strict Mode: Block System Settings & Package Installer to prevent disabling/uninstall
        if (securityMode == "STRICT" && (activePkg == "com.android.settings" || activePkg.contains("packageinstaller"))) {
            enforceHardBlock(prefs, "Settings Locked (Strict Mode)")
            return
        }

        val rules = RuleManager.getRules(this)

        // 1. Check Custom & Built-in App Rules
        val matchedAppRule = rules.firstOrNull { !it.isWebsite && it.id == activePkg }
        if (matchedAppRule != null && RuleManager.shouldBlockRule(this, matchedAppRule)) {
            enforceHardBlock(prefs, matchedAppRule.label)
            return
        }

        // 2. Check Browser Websites
        val isBrowser = activePkg in browserPackages ||
                activePkg.contains("browser") ||
                activePkg.contains("chrome") ||
                activePkg.contains("brave")

        if (isBrowser && rootNode != null) {
            val activeWebRules = rules.filter { it.isWebsite && RuleManager.shouldBlockRule(this, it) }
            if (activeWebRules.isNotEmpty()) {
                val matchedDomain = findBlockedDomain(rootNode, activeWebRules.map { it.id.lowercase() }, 0)
                if (matchedDomain != null) {
                    enforceHardBlock(prefs, matchedDomain)
                }
            }
        }
    }

    private fun findBlockedDomain(node: AccessibilityNodeInfo?, domains: List<String>, depth: Int): String? {
        if (node == null || depth > 18) return null

        val viewId = node.viewIdResourceName?.lowercase() ?: ""
        val className = node.className?.toString() ?: ""
        val rawText = node.text?.toString()?.lowercase()?.trim() ?: ""
        val contentDesc = node.contentDescription?.toString()?.lowercase()?.trim() ?: ""

        val isUrlField = viewId.contains("url") ||
                viewId.contains("address") ||
                viewId.contains("location") ||
                viewId.contains("omnibox") ||
                viewId.contains("toolbar") ||
                className.contains("EditText") ||
                (rawText.length in 4..160 && rawText.contains("."))

        if (isUrlField) {
            val hit = domains.firstOrNull { rawText.contains(it) || contentDesc.contains(it) }
            if (hit != null) return hit
        }

        for (i in 0 until node.childCount) {
            val childFound = findBlockedDomain(node.getChild(i), domains, depth + 1)
            if (childFound != null) return childFound
        }
        return null
    }

    private fun enforceHardBlock(prefs: android.content.SharedPreferences, target: String) {
        val now = System.currentTimeMillis()
        performGlobalAction(GLOBAL_ACTION_HOME)

        if (now - lastCountIncrementTime > 1000L) {
            lastCountIncrementTime = now
            RuleManager.recordBlock(prefs)
        }

        if (now - lastActivityLaunchTime > 300L) {
            lastActivityLaunchTime = now
            val blockIntent = Intent(this, BlockedActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                putExtra("BLOCKED_TARGET", target)
            }
            startActivity(blockIntent)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdogRunnable)
        super.onDestroy()
    }

    override fun onInterrupt() {}
}
