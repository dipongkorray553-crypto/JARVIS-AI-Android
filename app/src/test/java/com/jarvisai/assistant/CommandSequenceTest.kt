package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.domain.IntentParser
import com.jarvisai.assistant.domain.cognitive.ClarificationEngine
import com.jarvisai.assistant.domain.cognitive.PendingCommandKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandSequenceTest {

    @Test
    fun englishSequenceKeepsOrder() {
        val sequence = IntentParser.parseSequence("open youtube then increase brightness")
        assertEquals(listOf(AssistantIntent.OpenYouTube, AssistantIntent.IncreaseBrightness), sequence)
    }

    @Test
    fun bengaliSequenceKeepsOrder() {
        val sequence = IntentParser.parseSequence("ইউটিউব খোলো, তারপর ব্রাইটনেস বাড়াও")
        assertEquals(listOf(AssistantIntent.OpenYouTube, AssistantIntent.IncreaseBrightness), sequence)
    }

    @Test
    fun hindiSequenceKeepsOrder() {
        val sequence = IntentParser.parseSequence("आवाज़ बढ़ाओ और फिर फ्लैशलाइट चालू")
        assertEquals(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.Flashlight(true)), sequence)
    }

    @Test
    fun multiCommandSequenceWithMixedConnectors() {
        val sequence = IntentParser.parseSequence("increase volume and open youtube then next track")
        assertEquals(
            listOf(
                AssistantIntent.IncreaseVolume,
                AssistantIntent.OpenYouTube,
                AssistantIntent.MediaNext
            ),
            sequence
        )
    }

    @Test
    fun unsupportedSegmentMakesTheSequenceNonExecutable() {
        // Current documented behavior: if any segment is unsupported, the whole
        // sequence becomes None so nothing partially runs by accident.
        assertEquals(listOf(AssistantIntent.None), IntentParser.parseSequence("open youtube then dance for me"))
    }

    @Test
    fun tooManyStepsIsRejected() {
        val six = "open youtube, open instagram, next track, increase volume, battery status, flashlight on"
        assertEquals(listOf(AssistantIntent.None), IntentParser.parseSequence(six))
    }

    @Test
    fun sensitiveActionOnlyAllowedAsLastStep() {
        val call = AssistantIntent.CallContactConfirm("Rahim")
        assertTrue(DeviceActionPolicy.allowsChain(listOf(AssistantIntent.OpenYouTube, call)))
        assertFalse(DeviceActionPolicy.allowsChain(listOf(call, AssistantIntent.OpenYouTube)))
        // A single sensitive action is still allowed and stays confirmation-gated.
        assertTrue(DeviceActionPolicy.allowsChain(listOf(call)))
        assertTrue(DeviceActionPolicy.requiresConfirmation(call))
    }

    @Test
    fun messageBodyIsNeverSplitBySequenceParsing() {
        val parsed = IntentParser.parseSequence("send sms to Rahim: hello, how are you")
        assertEquals(1, parsed.size)
        val sms = parsed.first() as AssistantIntent.SendSmsConfirm
        assertEquals("Rahim", sms.recipient)
        assertEquals("hello, how are you", sms.body)
    }

    @Test
    fun intentionalRepeatedActionsArePreserved() {
        // "volume up" twice means two increments, not one.
        assertEquals(
            listOf(AssistantIntent.IncreaseVolume, AssistantIntent.IncreaseVolume),
            IntentParser.parseSequence("volume up then volume up")
        )
        assertEquals(
            listOf(AssistantIntent.IncreaseBrightness, AssistantIntent.IncreaseBrightness),
            IntentParser.parseSequence("increase brightness and increase brightness")
        )
    }

    @Test
    fun appNameWithConnectorStaysOneCommand() {
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("Notes and Tasks")),
            IntentParser.parseSequence("open app Notes and Tasks")
        )
    }

    @Test
    fun appLaunchFollowedByRealCommandStaysASequence() {
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("YouTube"), AssistantIntent.IncreaseVolume),
            IntentParser.parseSequence("open app YouTube and increase volume")
        )
    }

    @Test
    fun appNameFollowedByAnotherCommand() {
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("Notes and Tasks"), AssistantIntent.OpenYouTube),
            IntentParser.parseSequence("open app Notes and Tasks then open youtube")
        )
    }

    @Test
    fun appNameWithRepeatedTokenKeepsBothTokens() {
        // Offsets are exact, so the second "Notes" is not confused with the first.
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("Notes and Notes")),
            IntentParser.parseSequence("open app Notes and Notes")
        )
    }

    @Test
    fun appNameWithBengaliAndHindiConnectors() {
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("Notes এবং Tasks")),
            IntentParser.parseSequence("open app Notes এবং Tasks")
        )
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("Notes और Tasks")),
            IntentParser.parseSequence("open app Notes और Tasks")
        )
    }

    @Test
    fun repeatedTokenAppNameFollowedByAnotherCommand() {
        assertEquals(
            listOf(AssistantIntent.LaunchAppByName("Notes and Notes"), AssistantIntent.OpenYouTube),
            IntentParser.parseSequence("open app Notes and Notes then open youtube")
        )
    }

    @Test
    fun scannerFollowedByCommandParsesBothSteps() {
        // The early-exit *reporting* is ViewModel behavior; the parse must still
        // produce both steps so the sequence knows what was not run.
        assertEquals(
            listOf(AssistantIntent.OpenQrScanner, AssistantIntent.OpenYouTube),
            IntentParser.parseSequence("scan qr then open youtube")
        )
    }

    @Test
    fun singleCommandIsNotTreatedAsSequence() {
        assertEquals(listOf(AssistantIntent.OpenYouTube), IntentParser.parseSequence("open youtube"))
        assertEquals(listOf(AssistantIntent.OpenYouTube), IntentParser.parseSequence("please open YouTube"))
    }

    @Test
    fun clarificationRegressionStillAppliesInsideSequenceWork() {
        // T5.2/T5.3 behavior is unchanged: incomplete sensitive commands ask first.
        assertEquals(
            PendingCommandKind.SMS,
            ClarificationEngine.detectIncompleteCommand("send a message")
        )
        assertEquals(
            null,
            ClarificationEngine.detectIncompleteCommand("open youtube then increase brightness")
        )
    }
}
