package com.jarvisai.assistant.network

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

data class WebResearchResult(
    val query: String,
    val summary: String,
    val sourceTitle: String,
    val sourceUrl: String
)

class WebResearchClient(
    private val okHttpClient: OkHttpClient,
    private val actionLedger: com.jarvisai.assistant.domain.activity.ActionLedger? = null
) {
    private fun record(action: String, outcome: com.jarvisai.assistant.domain.activity.LedgerOutcome) {
        val event = com.jarvisai.assistant.domain.activity.ActionLedgerPolicy.eventForWebResearch(action, outcome) ?: return
        runCatching { actionLedger?.record(event) }
    }

    suspend fun search(query: String): Result<WebResearchResult> = withContext(Dispatchers.IO) {
        record("web_research_started", com.jarvisai.assistant.domain.activity.LedgerOutcome.SUCCEEDED)
        runCatching {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")

            // 1. Try DuckDuckGo Instant Answer API
            val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val ddgReq = Request.Builder().url(ddgUrl).header("User-Agent", "JarvisAI-Android/2.0").get().build()
            okHttpClient.newCall(ddgReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val obj = JsonParser.parseString(body).asJsonObject
                    val abstractText = obj.get("AbstractText")?.asString.orEmpty()
                    val abstractUrl = obj.get("AbstractURL")?.asString.orEmpty()
                    val heading = obj.get("Heading")?.asString.orEmpty()
                    if (abstractText.isNotBlank()) {
                        return@runCatching WebResearchResult(
                            query = query,
                            summary = abstractText,
                            sourceTitle = heading.ifBlank { "DuckDuckGo Instant Answer" },
                            sourceUrl = abstractUrl.ifBlank { "https://duckduckgo.com/?q=$encoded" }
                        )
                    }
                    val related = obj.getAsJsonArray("RelatedTopics")
                    if (related != null && related.size() > 0) {
                        val first = related[0].asJsonObject
                        val snippet = first.get("Text")?.asString.orEmpty()
                        val firstUrl = first.get("FirstURL")?.asString.orEmpty()
                        if (snippet.isNotBlank()) {
                            return@runCatching WebResearchResult(
                                query = query,
                                summary = snippet,
                                sourceTitle = "DuckDuckGo Search",
                                sourceUrl = firstUrl.ifBlank { "https://duckduckgo.com/?q=$encoded" }
                            )
                        }
                    }
                }
            }

            // 2. Fallback to Wikipedia REST Summary API
            val wikiSlug = URLEncoder.encode(query.trim().replace(" ", "_"), "UTF-8")
            val wikiReq = Request.Builder()
                .url("https://en.wikipedia.org/api/rest_v1/page/summary/$wikiSlug")
                .header("User-Agent", "JarvisAI-Android/2.0")
                .get()
                .build()
            okHttpClient.newCall(wikiReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    val extract = obj.get("extract")?.asString.orEmpty()
                    val title = obj.get("title")?.asString.orEmpty()
                    val pageUrl = obj.getAsJsonObject("content_urls")
                        ?.getAsJsonObject("desktop")
                        ?.get("page")?.asString.orEmpty()
                    if (extract.isNotBlank()) {
                        return@runCatching WebResearchResult(
                            query = query,
                            summary = extract,
                            sourceTitle = title.ifBlank { "Wikipedia" },
                            sourceUrl = pageUrl.ifBlank { "https://en.wikipedia.org/wiki/$wikiSlug" }
                        )
                    }
                }
            }

            WebResearchResult(
                query = query,
                summary = "No concise instant summary was returned. You can open the live search results in browser.",
                sourceTitle = "DuckDuckGo Web Search",
                sourceUrl = "https://duckduckgo.com/?q=$encoded"
            )
        }.also { result ->
            record(
                if (result.isSuccess) "web_research_completed" else "web_research_failed",
                if (result.isSuccess) com.jarvisai.assistant.domain.activity.LedgerOutcome.SUCCEEDED else com.jarvisai.assistant.domain.activity.LedgerOutcome.FAILED
            )
        }
    }
}
