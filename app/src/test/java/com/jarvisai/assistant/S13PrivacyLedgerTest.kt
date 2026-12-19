package com.jarvisai.assistant

import com.jarvisai.assistant.domain.activity.ActionLedgerJson
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerCategory
import com.jarvisai.assistant.domain.activity.LedgerFilter
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class S13PrivacyLedgerTest {

    @Test
    fun providerAndPrivacyEventsAreAllowlistedAndExported() {
        val provider = ActionLedgerPolicy.eventForProvider("provider_selected", LedgerOutcome.SUCCEEDED, "openai")
        val web = ActionLedgerPolicy.eventForWebResearch("web_research_started", LedgerOutcome.SUCCEEDED)
        val voice = ActionLedgerPolicy.eventForVoice("mic_session_started", LedgerOutcome.SUCCEEDED, "microphone")
        val privacy = ActionLedgerPolicy.eventForPrivacy("data_exported", LedgerOutcome.SUCCEEDED, "privacy_export")
        assertNotNull(provider); assertNotNull(web); assertNotNull(voice); assertNotNull(privacy)

        val events = listOf(provider!!, web!!, voice!!, privacy!!)
        val json = ActionLedgerJson.export(events, 123L)
        assertTrue(json.contains("\"provider_selected\""))
        assertTrue(json.contains("\"web_research_started\""))
        assertTrue(json.contains("\"mic_session_started\""))
        assertTrue(json.contains("\"data_exported\""))
        // No raw prompts/messages/keys fields exist in this model.
        assertTrue(!json.contains("apiKey") && !json.contains("prompt"))
    }

    @Test
    fun prohibitedOrUnknownLedgerPayloadIsRejected() {
        assertNull(ActionLedgerPolicy.eventForProvider("provider_selected", LedgerOutcome.SUCCEEDED, "sk-live-secret"))
        assertNull(ActionLedgerPolicy.eventForPrivacy("delete_remote_provider_data", LedgerOutcome.SUCCEEDED, "conversation_history"))
        val badLine = """{"id":"x","timestampMillis":1,"category":"provider","action":"provider_selected","label":"Provider selected","outcome":"succeeded","detail":"raw user prompt contents"}"""
        assertNull(ActionLedgerJson.decodeEvent(badLine))
    }

    @Test
    fun summaryAndFiltersIncludeNewCategories() {
        val events = listOfNotNull(
            ActionLedgerPolicy.eventForProvider("provider_request_failed", LedgerOutcome.FAILED, "timeout"),
            ActionLedgerPolicy.eventForWebResearch("web_research_completed", LedgerOutcome.SUCCEEDED),
            ActionLedgerPolicy.eventForVoice("tts_failed", LedgerOutcome.FAILED, "tts"),
            ActionLedgerPolicy.eventForPrivacy("ledger_cleared", LedgerOutcome.SUCCEEDED, "activity_ledger")
        )
        val summary = ActionLedgerPolicy.summarize(events)
        assertEquals(1, summary.provider)
        assertEquals(1, summary.webResearch)
        assertEquals(1, summary.voice)
        assertEquals(1, summary.privacy)
        assertEquals(2, ActionLedgerPolicy.filterEvents(events, LedgerFilter.PROVIDER).size)
        assertEquals(1, ActionLedgerPolicy.filterEvents(events, LedgerFilter.VOICE).size)
        assertEquals(1, ActionLedgerPolicy.filterEvents(events, LedgerFilter.PRIVACY).size)
    }
}
