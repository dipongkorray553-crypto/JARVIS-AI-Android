package com.jarvisai.assistant

import com.jarvisai.assistant.navigation.JarvisRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Navigation contract: every route constant must be unique, non-blank and
 * stable. A duplicated route string silently breaks navigation, so this is a
 * real regression guard for UI work that adds routes.
 */
class JarvisRoutesTest {

    private val routes: Map<String, String> = JarvisRoutes::class.java.declaredFields
        .filter { it.type == String::class.java }
        .mapNotNull { field ->
            field.isAccessible = true
            (field.get(JarvisRoutes) as? String)?.let { field.name to it }
        }
        .toMap()

    @Test
    fun allRouteConstantsAreUniqueAndNonBlank() {
        assertTrue("expected many routes, got ${routes.size}", routes.size >= 20)
        routes.forEach { (name, value) ->
            assertTrue("blank route: $name", value.isNotBlank())
        }
        val duplicates = routes.values.groupingBy { it }.eachCount().filter { it.value > 1 }
        assertEquals("duplicate route values: $duplicates", emptyMap<String, Int>(), duplicates)
    }

    @Test
    fun settingsCenterRouteExists() {
        assertEquals("settings_center", routes["SETTINGS_CENTER"])
    }
}
