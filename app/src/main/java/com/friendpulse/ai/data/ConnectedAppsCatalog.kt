package com.friendpulse.ai.data

import com.friendpulse.ai.model.ConnectedApp
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Catalog of supported messaging apps and deterministic thread-id utilities.
 */
object ConnectedAppsCatalog {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val GENERIC_PACKAGE_SEGMENTS = setOf("android", "app", "apps", "mobile", "client")

    private val defaultApps: List<ConnectedApp> = listOf(
        ConnectedApp(
            packageName = "com.whatsapp",
            displayName = "WhatsApp",
            category = "Messaging",
            enabled = true,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "com.whatsapp.w4b",
            displayName = "WhatsApp Business",
            category = "Messaging",
            enabled = false,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "org.telegram.messenger",
            displayName = "Telegram",
            category = "Messaging",
            enabled = true,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "org.thunderdog.challegram",
            displayName = "Telegram X",
            category = "Messaging",
            enabled = false,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "com.instagram.android",
            displayName = "Instagram",
            category = "Social",
            enabled = true,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "com.facebook.orca",
            displayName = "Messenger",
            category = "Social",
            enabled = false,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "com.google.android.apps.messaging",
            displayName = "Google Messages",
            category = "SMS",
            enabled = true,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "com.samsung.android.messaging",
            displayName = "Samsung Messages",
            category = "SMS",
            enabled = false,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "com.discord",
            displayName = "Discord",
            category = "Community",
            enabled = false,
            isCustom = false
        ),
        ConnectedApp(
            packageName = "org.thoughtcrime.securesms",
            displayName = "Signal",
            category = "Messaging",
            enabled = false,
            isCustom = false
        )
    )

    private val defaultAppMap: Map<String, ConnectedApp> =
        defaultApps.associateBy { it.packageName.lowercase(Locale.ROOT) }

    fun defaults(): List<ConnectedApp> = defaultApps

    /**
     * Produces a stable, collision-resistant thread key for an (app package, contact name) pair.
     */
    fun makeThreadId(packageName: String, contactName: String): String {
        val normalizedPackage = packageName
            .trim()
            .lowercase(Locale.ROOT)
            .ifEmpty { "unknown.app" }
        val normalizedContact = contactName
            .trim()
            .lowercase(Locale.ROOT)
            .replace(WHITESPACE_REGEX, " ")
            .ifEmpty { "unknown" }
        val slug = normalizedContact
            .replace(NON_ALNUM_REGEX, "_")
            .trim('_')
            .take(24)
            .ifEmpty { "contact" }
        val hash = shortSha256("$normalizedPackage::$normalizedContact")
        return "${normalizedPackage}__${slug}__${hash}"
    }

    fun displayNameForPackage(packageName: String): String {
        val normalized = packageName.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return "Unknown App"
        defaultAppMap[normalized]?.let { return it.displayName }

        val segments = normalized.split('.').filter { it.isNotBlank() }
        val chosen = segments.lastOrNull { it !in GENERIC_PACKAGE_SEGMENTS }
            ?: segments.lastOrNull()
            ?: normalized
        return chosen.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }

    private fun shortSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(8)
        for (i in 0 until 4) {
            val byteVal = digest[i].toInt() and 0xFF
            sb.append(byteVal.toString(16).padStart(2, '0'))
        }
        return sb.toString()
    }
}
