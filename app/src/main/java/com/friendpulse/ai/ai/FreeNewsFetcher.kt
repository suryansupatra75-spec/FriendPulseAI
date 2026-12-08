package com.friendpulse.ai.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.xml.parsers.DocumentBuilderFactory

data class NewsHeadline(
    val title: String,
    val source: String,
    val publishedAt: String
)

/**
 * Fetches and parses free RSS headlines (Google News RSS with BBC World fallback)
 * using zero-dependency HttpURLConnection + JAXP DOM parsing (pure-JVM compatible).
 */
object FreeNewsFetcher {

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val GOOGLE_NEWS_TOP_RSS = "https://news.google.com/rss?hl=en-IN&gl=IN&ceid=IN:en"
    private const val BBC_WORLD_RSS = "https://feeds.bbci.co.uk/news/world/rss.xml"
    private val WHITESPACE_REGEX = Regex("\\s+")

    suspend fun fetchTopHeadlines(
        topic: String? = null,
        maxItems: Int = 5
    ): Result<List<NewsHeadline>> = withContext(Dispatchers.IO) {
        val cleanedTopic = topic?.trim().orEmpty()
        val primaryUrl = if (cleanedTopic.isNotEmpty()) {
            val encodedTopic = URLEncoder.encode(cleanedTopic, StandardCharsets.UTF_8.name())
            "https://news.google.com/rss/search?q=$encodedTopic&hl=en-IN&gl=IN&ceid=IN:en"
        } else {
            GOOGLE_NEWS_TOP_RSS
        }

        val primaryResult = fetchFromUrl(primaryUrl, maxItems)
        val primaryItems = primaryResult.getOrNull().orEmpty()
        if (primaryItems.isNotEmpty()) {
            return@withContext Result.success(primaryItems)
        }

        val fallbackResult = fetchFromUrl(BBC_WORLD_RSS, maxItems)
        val fallbackItems = fallbackResult.getOrNull().orEmpty()
        if (fallbackItems.isNotEmpty()) {
            return@withContext Result.success(fallbackItems)
        }

        primaryResult.exceptionOrNull()?.let { return@withContext Result.failure(it) }
        fallbackResult.exceptionOrNull()?.let { return@withContext Result.failure(it) }
        Result.failure(IllegalStateException("No news headlines were returned from RSS feeds."))
    }

    fun parseRssXml(xml: String, maxItems: Int = 5): List<NewsHeadline> {
        val trimmedXml = xml.trim()
        if (trimmedXml.isEmpty()) return emptyList()
        val limit = maxItems.coerceAtLeast(1)

        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { isExpandEntityReferences = false }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val builder = factory.newDocumentBuilder()
            val document = builder.parse(InputSource(StringReader(trimmedXml)))
            val channelTitle = firstDirectChildText(document.documentElement, "channel", "title")
                ?: firstElementText(document.documentElement, "title")
                ?: "News"

            val itemNodes = document.getElementsByTagName("item")
            val headlines = ArrayList<NewsHeadline>(minOf(itemNodes.length, limit))

            for (i in 0 until itemNodes.length) {
                if (headlines.size >= limit) break
                val itemEl = itemNodes.item(i) as? Element ?: continue

                val rawTitle = normalizeText(firstDirectElementText(itemEl, "title"))
                if (rawTitle.isEmpty()) continue

                val explicitSource = normalizeText(firstDirectElementText(itemEl, "source"))
                val (cleanTitle, resolvedSource) = splitTitleAndSource(
                    rawTitle = rawTitle,
                    explicitSource = explicitSource,
                    channelFallback = normalizeText(channelTitle)
                )
                if (cleanTitle.isEmpty()) continue

                val pubDate = normalizeText(firstDirectElementText(itemEl, "pubDate"))
                headlines.add(
                    NewsHeadline(
                        title = cleanTitle,
                        source = resolvedSource,
                        publishedAt = pubDate
                    )
                )
            }
            headlines
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchFromUrl(urlString: String, maxItems: Int): Result<List<NewsHeadline>> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "FriendPulseAI/1.0")
                setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            if (statusCode in 200..299) {
                Result.success(parseRssXml(body, maxItems))
            } else {
                Result.failure(IllegalStateException("RSS feed returned HTTP $statusCode"))
            }
        } catch (ex: Exception) {
            Result.failure(ex)
        } finally {
            connection?.disconnect()
        }
    }

    private fun splitTitleAndSource(
        rawTitle: String,
        explicitSource: String,
        channelFallback: String
    ): Pair<String, String> {
        if (explicitSource.isNotEmpty()) {
            val suffix = " - $explicitSource"
            val cleanedTitle = if (rawTitle.endsWith(suffix) && rawTitle.length > suffix.length) {
                rawTitle.removeSuffix(suffix).trim()
            } else {
                rawTitle
            }
            return cleanedTitle to explicitSource
        }

        return rawTitle to channelFallback.ifEmpty { "News" }
    }

    private fun firstDirectElementText(parent: Element, tagName: String): String {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (child.tagName.equals(tagName, ignoreCase = true)) {
                return child.textContent.orEmpty()
            }
        }
        return ""
    }

    private fun firstDirectChildText(root: Element?, childTag: String, grandChildTag: String): String? {
        root ?: return null
        val children = root.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (child.tagName.equals(childTag, ignoreCase = true)) {
                val found = firstDirectElementText(child, grandChildTag)
                if (found.isNotBlank()) return found
            }
        }
        return null
    }

    private fun firstElementText(root: Element?, tagName: String): String? {
        root ?: return null
        val list = root.getElementsByTagName(tagName)
        if (list.length == 0) return null
        return list.item(0)?.textContent
    }

    private fun normalizeText(raw: String): String =
        raw.replace(WHITESPACE_REGEX, " ").trim()
}
