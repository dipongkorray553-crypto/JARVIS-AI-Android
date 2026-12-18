package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.CallLaunchMode
import com.jarvisai.assistant.domain.DeviceActionDisposition
import com.jarvisai.assistant.domain.DeviceActionPolicy
import com.jarvisai.assistant.domain.IntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceActionPolicyTest {

    @Test fun sensitiveActionsAlwaysRequireConfirmation() {
        val sensitive = listOf(
            AssistantIntent.CallContactConfirm("+15551234567"),
            AssistantIntent.SendSmsConfirm("Alice", "Running late"),
            AssistantIntent.WhatsAppVideoCallConfirm("+15551234567"),
            AssistantIntent.WhatsAppMessageConfirm("Alice", "Running late")
        )
        sensitive.forEach { intent ->
            assertEquals(DeviceActionDisposition.REQUIRES_CONFIRMATION, DeviceActionPolicy.disposition(intent))
            assertTrue(DeviceActionPolicy.requiresConfirmation(intent))
            assertNotNull(DeviceActionPolicy.nonExecutableReason(intent))
        }
    }

    @Test fun allowlistedLocalActionsExecuteDirectly() {
        val direct = listOf(
            AssistantIntent.IncreaseVolume,
            AssistantIntent.Flashlight(true),
            AssistantIntent.BatteryStatus,
            AssistantIntent.SetAlarm(1_000L, "wake", hasExplicitDate = true),
            AssistantIntent.SearchYouTube("android")
        )
        direct.forEach { intent ->
            assertEquals(DeviceActionDisposition.EXECUTE_DIRECTLY, DeviceActionPolicy.disposition(intent))
            assertFalse(DeviceActionPolicy.requiresConfirmation(intent))
            assertNull(DeviceActionPolicy.nonExecutableReason(intent))
        }
    }

    @Test fun unsupportedAndUiOnlyActionsAreReportedHonestly() {
        val unsupported = DeviceActionPolicy.disposition(AssistantIntent.None)
        assertEquals(DeviceActionDisposition.UNSUPPORTED, unsupported)
        val unsupportedReason = DeviceActionPolicy.nonExecutableReason(AssistantIntent.None)
        assertNotNull(unsupportedReason)
        assertTrue(unsupportedReason!!.contains("not supported", ignoreCase = true))
        assertFalse(unsupportedReason.contains("handled by UI", ignoreCase = true))

        listOf(AssistantIntent.SaveNote("x"), AssistantIntent.OpenOcrScanner, AssistantIntent.OpenQrScanner).forEach { intent ->
            assertEquals(DeviceActionDisposition.RUNS_IN_UI, DeviceActionPolicy.disposition(intent))
            assertTrue(DeviceActionPolicy.nonExecutableReason(intent)!!.contains("JARVIS app", ignoreCase = true))
        }
    }

    @Test fun commandChainBlocksSensitiveActionBeforeLastStep() {
        val allowedLast = listOf(
            AssistantIntent.IncreaseVolume,
            AssistantIntent.CallContactConfirm("+15551234567")
        )
        assertTrue(DeviceActionPolicy.allowsChain(allowedLast))
        assertTrue(DeviceActionPolicy.allowsChain(listOf(AssistantIntent.Flashlight(true))))

        val blocked = listOf(
            AssistantIntent.SendSmsConfirm("Alice", "hi"),
            AssistantIntent.Flashlight(true)
        )
        assertFalse(DeviceActionPolicy.allowsChain(blocked))
        assertFalse(DeviceActionPolicy.allowsChain(emptyList()))
    }

    @Test fun parsedSensitiveCommandsAlwaysLandInConfirmationGate() {
        listOf(
            "call +15551234567",
            "send sms to Alice: Running late",
            "send a whatsapp message to Rahul: On my way",
            "whatsapp video call 01712345678"
        ).forEach { command ->
            val intent = IntentParser.parse(command)
            assertTrue(
                "Expected confirmation for: $command",
                DeviceActionPolicy.requiresConfirmation(intent)
            )
        }
        // A chain that calls first and then changes a setting is rejected as a whole.
        val steps = IntentParser.parseSequence("call +15551234567 and then increase volume")
        assertFalse(DeviceActionPolicy.allowsChain(steps))
    }

    @Test fun notificationReadingIsDirectAndNeedsNoBypass() {
        assertEquals(
            DeviceActionDisposition.EXECUTE_DIRECTLY,
            DeviceActionPolicy.disposition(AssistantIntent.ReadNotifications)
        )
        assertFalse(DeviceActionPolicy.requiresConfirmation(AssistantIntent.ReadNotifications))
        assertNull(DeviceActionPolicy.nonExecutableReason(AssistantIntent.ReadNotifications))
    }

    @Test fun callUsesDialerWhenPermissionMissingAndDirectCallWhenGranted() {
        assertEquals(CallLaunchMode.DIALER, DeviceActionPolicy.callLaunchMode(permissionGranted = false, target = "+15551234567"))
        assertEquals(CallLaunchMode.DIRECT_CALL, DeviceActionPolicy.callLaunchMode(permissionGranted = true, target = "+15551234567"))
        assertEquals(CallLaunchMode.DIALER, DeviceActionPolicy.callLaunchMode(permissionGranted = true, target = "Alice"))
        assertEquals("+15551234567", DeviceActionPolicy.sanitizedPhoneTarget(" +1 (555) 123-4567 "))
    }
}
