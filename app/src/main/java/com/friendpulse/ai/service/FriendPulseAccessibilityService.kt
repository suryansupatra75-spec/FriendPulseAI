package com.friendpulse.ai.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque
import java.util.Locale

/**
 * Optional AccessibilityService enabling hands-free screen control (open apps, search,
 * type text, tap UI labels, scroll, global navigation, and read visible screen text).
 */
class FriendPulseAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Commands are executed on demand from user voice/chat requests.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) {
            instance = null
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    fun openApp(appQuery: String): Boolean = openAppWithContext(this, appQuery)

    fun scroll(direction: String): Boolean {
        val dir = direction.trim().lowercase(Locale.ROOT)
        val root = rootInActiveWindow
        if (root != null) {
            val scrollAction = if (dir == "up" || dir == "left") {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            }
            val scrollable = findFirstNode(root) { it.isScrollable && it.isVisibleToUser }
                ?: findFirstNode(root) { it.isScrollable }
            if (scrollable != null && scrollable.performAction(scrollAction)) {
                return true
            }
        }

        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat().coerceAtLeast(100f)
        val h = metrics.heightPixels.toFloat().coerceAtLeast(100f)
        val path = Path().apply {
            when (dir) {
                "up" -> {
                    moveTo(w * 0.5f, h * 0.28f)
                    lineTo(w * 0.5f, h * 0.72f)
                }
                "left" -> {
                    moveTo(w * 0.80f, h * 0.5f)
                    lineTo(w * 0.20f, h * 0.5f)
                }
                "right" -> {
                    moveTo(w * 0.20f, h * 0.5f)
                    lineTo(w * 0.80f, h * 0.5f)
                }
                else -> {
                    moveTo(w * 0.5f, h * 0.72f)
                    lineTo(w * 0.5f, h * 0.28f)
                }
            }
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 320L))
            .build()
        return try {
            dispatchGesture(gesture, null, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Scroll gesture failed for $dir", t)
            false
        }
    }

    fun clickByText(
        targetText: String,
        excludeNode: AccessibilityNodeInfo? = null
    ): Boolean {
        val query = targetText.trim()
        if (query.isEmpty()) return false
        val root = rootInActiveWindow ?: return false

        val matches = collectNodes(root) { node ->
            if (excludeNode != null && node == excludeNode) return@collectNodes false
            val labelText = node.text?.toString()?.trim().orEmpty()
            val descText = node.contentDescription?.toString()?.trim().orEmpty()
            labelText.contains(query, ignoreCase = true) ||
                descText.contains(query, ignoreCase = true)
        }
        if (matches.isEmpty()) return false

        val sortedMatches = matches.sortedWith(
            compareByDescending<AccessibilityNodeInfo> { it.isVisibleToUser }
                .thenByDescending {
                    val t = it.text?.toString()?.trim().orEmpty()
                    val d = it.contentDescription?.toString()?.trim().orEmpty()
                    t.equals(query, ignoreCase = true) || d.equals(query, ignoreCase = true)
                }
        )

        for (candidate in sortedMatches) {
            var clickable: AccessibilityNodeInfo? = candidate
            var depth = 0
            while (clickable != null && depth < 6) {
                if (clickable.isClickable && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                clickable = clickable.parent
                depth++
            }
        }

        val best = sortedMatches.first()
        val bounds = Rect()
        best.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        val tapPath = Path().apply {
            moveTo(bounds.exactCenterX(), bounds.exactCenterY())
        }
        val tapGesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(tapPath, 0L, 60L))
            .build()
        return try {
            dispatchGesture(tapGesture, null, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Tap gesture fallback failed for '$targetText'", t)
            false
        }
    }

    fun typeText(text: String, submitSearch: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val focusedEditable = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.isEditable }
        val editableNode = focusedEditable
            ?: findFirstNode(root) { it.isEditable && it.isVisibleToUser }
            ?: findFirstNode(root) { it.isEditable }
            ?: return false

        editableNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        editableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val setOk = editableNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!setOk) return false

        if (submitSearch) {
            var submitted = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                submitted = editableNode.performAction(
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id
                )
            }
            if (!submitted) {
                submitted = clickByText("Search", editableNode) ||
                    clickByText("Send", editableNode) ||
                    clickByText("Go", editableNode)
            }
        }
        return true
    }

    fun performNav(action: String): Boolean {
        val globalAction = when (action.trim().lowercase(Locale.ROOT)) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> return false
        }
        return performGlobalAction(globalAction)
    }

    fun readScreenSummary(maxItems: Int = 20): String {
        val root = rootInActiveWindow ?: return ""
        val seen = LinkedHashSet<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty() && seen.size < maxItems) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) {
                val txt = node.text?.toString()?.trim().orEmpty()
                if (txt.isNotEmpty()) {
                    seen.add(txt)
                } else {
                    val desc = node.contentDescription?.toString()?.trim().orEmpty()
                    if (desc.isNotEmpty()) {
                        seen.add(desc)
                    }
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return seen.joinToString("\n")
    }

    private fun findFirstNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (predicate(node)) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    private fun collectNodes(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): List<AccessibilityNodeInfo> {
        val results = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (predicate(node)) results.add(node)
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return results
    }

    companion object {
        private const val TAG = "FriendPulseA11yService"

        @Volatile
        var instance: FriendPulseAccessibilityService? = null

        private val APP_PACKAGE_ALIASES = mapOf(
            "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "wa" to "com.whatsapp",
            "whatsapp business" to "com.whatsapp.w4b",
            "instagram" to "com.instagram.android",
            "insta" to "com.instagram.android",
            "ig" to "com.instagram.android",
            "spotify" to "com.spotify.music",
            "chrome" to "com.android.chrome",
            "telegram" to "org.telegram.messenger",
            "messages" to "com.google.android.apps.messaging",
            "sms" to "com.google.android.apps.messaging",
            "settings" to "com.android.settings",
            "gmail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "play store" to "com.android.vending",
            "camera" to "com.android.camera"
        )

        fun isEnabled(): Boolean = instance != null

        fun openAccessibilitySettings(context: Context) {
            val appContext = context.applicationContext ?: context
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                NotificationAccessHelper.openAppDetailsSettings(appContext)
            }
        }

        fun openAppWithContext(context: Context, appQuery: String): Boolean {
            val appContext = context.applicationContext ?: context
            val cleaned = appQuery.trim().lowercase(Locale.ROOT)
            if (cleaned.isEmpty()) return false

            val pm = appContext.packageManager
            val aliasPackage = APP_PACKAGE_ALIASES[cleaned]
            if (aliasPackage != null) {
                val launch = pm.getLaunchIntentForPackage(aliasPackage)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launch != null) {
                    return try {
                        appContext.startActivity(launch)
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
                if (cleaned == "settings") {
                    return try {
                        appContext.startActivity(
                            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        true
                    } catch (_: Throwable) {
                        false
                    }
                }
            }

            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = pm.queryIntentActivities(mainIntent, 0)
            val bestPkg = activities
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    val label = info.loadLabel(pm).toString().trim().lowercase(Locale.ROOT)
                    val score = when {
                        label == cleaned -> 100
                        label.startsWith(cleaned) -> 70
                        label.contains(cleaned) -> 45
                        pkg.lowercase(Locale.ROOT).contains(cleaned) -> 20
                        else -> return@mapNotNull null
                    }
                    pkg to score
                }
                .maxByOrNull { it.second }
                ?.first
                ?: return false

            val launchIntent = pm.getLaunchIntentForPackage(bestPkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: return false

            return try {
                appContext.startActivity(launchIntent)
                true
            } catch (_: Throwable) {
                false
            }
        }
    }
}
