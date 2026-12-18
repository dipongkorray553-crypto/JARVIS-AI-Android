package com.jarvisai.assistant

import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.ui.components.connectionStatusLabel
import com.jarvisai.assistant.ui.components.coreAccentColor
import com.jarvisai.assistant.ui.components.coreStatusLabel
import com.jarvisai.assistant.ui.components.jarvisCoreModuleSpecs
import com.jarvisai.assistant.ui.components.jarvisLauncherTileSpecs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardDesignPolicyTest {

    @Test
    fun coreModulesAreSixRealDestinationsInDisplayOrder() {
        val specs = jarvisCoreModuleSpecs()
        assertEquals(4, specs.size)
        assertEquals(
            listOf("MEMORY", "CHAT", "SOUL", "SETTING"),
            specs.map { it.id }
        )
        assertEquals(
            listOf(
                JarvisRoutes.USER_MEMORY,
                JarvisRoutes.CHAT,
                JarvisRoutes.PERSONALIZATION,
                JarvisRoutes.PROVIDER_SETTINGS
            ),
            specs.map { it.route }
        )
        assertEquals(4, specs.map { it.accent }.distinct().size)
    }

    @Test
    fun launcherCoversEverySecondaryFeatureExactlyOnce() {
        val specs = jarvisLauncherTileSpecs()
        assertEquals(19, specs.size)
        assertEquals(specs.size, specs.map { it.route }.distinct().size)
        val expectedRoutes = listOf(
            JarvisRoutes.CHAT,
            JarvisRoutes.VOICE_ASSISTANT,
            JarvisRoutes.HOLOGRAPHIC_ORB,
            JarvisRoutes.PHONE_AUTOMATION,
            JarvisRoutes.PROVIDER_SETTINGS,
            JarvisRoutes.API_KEY_MANAGEMENT,
            JarvisRoutes.ELEVENLABS_SETTINGS,
            JarvisRoutes.VOICE_PROFILE_MANAGER,
            JarvisRoutes.LANGUAGE_SETTINGS,
            JarvisRoutes.PERSONALIZATION,
            JarvisRoutes.VISION_CAMERA,
            JarvisRoutes.WEB_RESEARCH,
            JarvisRoutes.NOTES_REMINDERS,
            JarvisRoutes.CONVERSATION_HISTORY,
            JarvisRoutes.USER_MEMORY,
            JarvisRoutes.PERMISSION_DASHBOARD,
            JarvisRoutes.SERVICE_DIAGNOSTICS,
            JarvisRoutes.SETTINGS_CENTER,
            JarvisRoutes.ABOUT
        )
        assertEquals(expectedRoutes.toSet(), specs.map { it.route }.toSet())
        assertTrue(specs.all { it.title.isNotBlank() && it.subtitle.isNotBlank() })
    }

    @Test
    fun coreStatusLabelsAreDistinctAndErrorNeverReadsAsIdle() {
        val labels = OrbVisualState.entries.map { coreStatusLabel(it) }
        assertEquals(OrbVisualState.entries.size, labels.distinct().size)
        assertEquals("IDLE", coreStatusLabel(OrbVisualState.IDLE))
        assertEquals("ERROR", coreStatusLabel(OrbVisualState.ERROR))
        assertNotEquals(coreStatusLabel(OrbVisualState.IDLE), coreStatusLabel(OrbVisualState.ERROR))
        assertEquals("WAKE WORD", coreStatusLabel(OrbVisualState.WAKE_WORD))
        assertEquals("LISTENING", coreStatusLabel(OrbVisualState.LISTENING))
        assertEquals("SPEAKING", coreStatusLabel(OrbVisualState.SPEAKING))
        assertEquals("VISION", coreStatusLabel(OrbVisualState.VISION))
        assertEquals("OFFLINE", coreStatusLabel(OrbVisualState.OFFLINE))
    }

    @Test
    fun errorAccentDiffersFromIdleAccent() {
        assertNotEquals(
            coreAccentColor(OrbVisualState.IDLE),
            coreAccentColor(OrbVisualState.ERROR)
        )
        assertEquals(
            coreAccentColor(OrbVisualState.OFFLINE),
            coreAccentColor(OrbVisualState.STOPPED)
        )
    }

    @Test
    fun connectionLabelReflectsActualConnectivity() {
        assertEquals("ONLINE", connectionStatusLabel(hasInternet = true))
        assertEquals("OFFLINE", connectionStatusLabel(hasInternet = false))
    }
}
