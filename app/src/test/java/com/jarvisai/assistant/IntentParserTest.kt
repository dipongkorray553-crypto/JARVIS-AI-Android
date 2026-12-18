package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.IntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class IntentParserTest {

    @Test
    fun parsesMultilingualVolumeAndTorchCommands() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("increase volume"))
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("ভলিউম বাড়াও"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("आवाज़ कम करो"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("turn on flashlight"))
        assertEquals(AssistantIntent.Flashlight(false), IntentParser.parse("টর্চ অফ"))
    }

    @Test
    fun parsesYouTubeVoiceSearchAndNotes() {
        val yt = IntentParser.parse("search youtube for orbital mechanics")
        assertTrue(yt is AssistantIntent.SearchYouTube)
        assertEquals("orbital mechanics", (yt as AssistantIntent.SearchYouTube).query)

        val note = IntentParser.parse("take a note: Review architecture docs")
        assertTrue(note is AssistantIntent.SaveNote)
        assertEquals("Review architecture docs", (note as AssistantIntent.SaveNote).content)
    }

    @Test
    fun gatesSensitiveCallAndSmsWithConfirmation() {
        val call = IntentParser.parse("call +15551234567")
        assertTrue(call is AssistantIntent.CallContactConfirm)
        assertEquals("+15551234567", (call as AssistantIntent.CallContactConfirm).target)

        val sms = IntentParser.parse("send sms to Alice: Running 10 minutes late")
        assertTrue(sms is AssistantIntent.SendSmsConfirm)
        assertEquals("Alice", (sms as AssistantIntent.SendSmsConfirm).recipient)
        assertEquals("Running 10 minutes late", sms.body)
    }

    @Test
    fun rejectsArbitraryUnallowlistedCommands() {
        assertEquals(AssistantIntent.None, IntentParser.parse("rm -rf /"))
        assertEquals(AssistantIntent.None, IntentParser.parse("transfer money to account"))
    }

    @Test
    fun parsesNewBengaliBackgroundAndReelsCommands() {
        assertEquals(AssistantIntent.EnableBackgroundMode, IntentParser.parse("ব্যাকগ্রাউন্ডে চলো"))
        assertEquals(AssistantIntent.DisableBackgroundMode, IntentParser.parse("ব্যাকগ্রাউন্ড বন্ধ"))
        assertEquals(AssistantIntent.OpenInstagramReels, IntentParser.parse("রেলসে যাও"))
        assertEquals(AssistantIntent.OpenInstagramReels, IntentParser.parse("instagram reels"))
    }

    @Test
    fun parsesWhatsAppVideoCallAndExtractsTarget() {
        val byNumber = IntentParser.parse("whatsapp video call 01712345678")
        assertTrue(byNumber is AssistantIntent.WhatsAppVideoCallConfirm)
        assertEquals("01712345678", (byNumber as AssistantIntent.WhatsAppVideoCallConfirm).target)

        val banglaNumber = IntentParser.parse("এই ভিডিও কল করো ভাই ০১৭১২৩৪৫৬৭৮ নাম্বারে")
        assertTrue(banglaNumber is AssistantIntent.WhatsAppVideoCallConfirm)
        assertEquals("01712345678", (banglaNumber as AssistantIntent.WhatsAppVideoCallConfirm).target)

        val byName = IntentParser.parse("ওয়াটসঅ্যাপ ভিডিও কল রাহুল")
        assertTrue(byName is AssistantIntent.WhatsAppVideoCallConfirm)
        assertEquals("রাহুল", (byName as AssistantIntent.WhatsAppVideoCallConfirm).target)
    }

    @Test
    fun parsesDatedBengaliAlarmWithFixedClock() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 27, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val parsed = IntentParser.parse("২৫ তারিখ সন্ধ্যা ৬:৩০ এলার্ম সেট করো", now)
        assertTrue(parsed is AssistantIntent.SetAlarm)
        val alarm = parsed as AssistantIntent.SetAlarm
        val calendar = Calendar.getInstance().apply { timeInMillis = alarm.triggerAtMillis }
        assertEquals(25, calendar.get(Calendar.DAY_OF_MONTH))
        assertEquals(18, calendar.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, calendar.get(Calendar.MINUTE))
        assertTrue(alarm.hasExplicitDate)

        val tomorrow = IntentParser.parse("আগামীকাল সকাল ৭টা এলার্ম সেট করো", now)
        assertTrue(tomorrow is AssistantIntent.SetAlarm)
        val tomorrowCalendar = Calendar.getInstance().apply {
            timeInMillis = (tomorrow as AssistantIntent.SetAlarm).triggerAtMillis
        }
        assertEquals(28, tomorrowCalendar.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, tomorrowCalendar.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun stripsWakePhraseBeforeBackgroundExecution() {
        assertEquals("open YouTube", IntentParser.stripWakePhrase("Hey Jarvis, open YouTube", "Hey Jarvis"))
        assertEquals("রেলসে যাও", IntentParser.stripWakePhrase("Hey Jarvis রেলসে যাও", "Hey Jarvis"))
    }

    @Test
    fun parsesNotificationReadingInThreeLanguages() {
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("read my notifications"))
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("check notifications"))
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("নোটিফিকেশন পড়ো"))
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("नोटिफिकेशन पढ़ो"))
    }

    @Test
    fun politeRequestsAndSynonymsMapToTheSameIntent() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("please turn up the volume"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("could you turn the volume down"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("can you switch on the flashlight"))
        assertEquals(AssistantIntent.BatteryStatus, IntentParser.parse("hey jarvis how much battery"))
    }

    @Test
    fun bengaliAndHindiVariationsAreUnderstood() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("দয়া করে আওয়াজ বাড়াও"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("ভলিউম কমাও"))
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("कृपया आवाज़ तेज करो"))
        assertEquals(AssistantIntent.OpenWifiSettings, IntentParser.parse("ওয়াইফাই খোলো"))
        assertEquals(AssistantIntent.MediaPlayPause, IntentParser.parse("গান চালাও"))
    }

    @Test
    fun callConfirmationSurvivesDialSynonym() {
        assertTrue(IntentParser.parse("please dial Rahim") is AssistantIntent.CallContactConfirm)
        assertEquals("Rahim", (IntentParser.parse("dial Rahim") as AssistantIntent.CallContactConfirm).target)
    }

    @Test
    fun ordinaryConversationDoesNotTriggerDeviceActions() {
        assertEquals(AssistantIntent.None, IntentParser.parse("tell me a story about a flashlight"))
        assertEquals(AssistantIntent.None, IntentParser.parse("explain how volume works in physics"))
        assertEquals(AssistantIntent.None, IntentParser.parse("why is the battery so important for robots"))
    }

    @Test
    fun existingSensitiveFlowsStillParseWithConfirmation() {
        // T4 must not regress call/SMS/WhatsApp/ alarm parsing.
        assertTrue(IntentParser.parse("call Rahim") is AssistantIntent.CallContactConfirm)
        assertTrue(IntentParser.parse("send sms to Rahim: hello") is AssistantIntent.SendSmsConfirm)
        assertTrue(IntentParser.parse("open YouTube") == AssistantIntent.OpenYouTube)
    }
}
