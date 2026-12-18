package com.jarvisai.assistant

import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.ui.components.jarvisLauncherTileSpecs
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Navigation contract: every declared route is registered in the NavHost and
 * every launcher tile points at a declared route. A dead tile or unregistered
 * route fails here instead of silently doing nothing on the phone.
 */
class NavigationCoverageTest {

    private val routes: Map<String, String> = JarvisRoutes::class.java.declaredFields
        .filter { it.type == String::class.java }
        .mapNotNull { field ->
            field.isAccessible = true
            (field.get(JarvisRoutes) as? String)?.let { field.name to it }
        }
        .toMap()

    private val activitySource: String by lazy {
        File("src/main/java/com/jarvisai/assistant/presentation/MainActivity.kt").readText()
    }

    @Test
    fun everyRouteConstantIsRegisteredInTheNavHost() {
        assertTrue("expected many routes, got ${routes.size}", routes.size >= 20)
        routes.keys.forEach { name ->
            assertTrue(
                "Route '$name' has no composable(JarvisRoutes.$name) registration",
                activitySource.contains("composable(JarvisRoutes.$name)")
            )
        }
    }

    @Test
    fun everyLauncherTileTargetsADeclaredRoute() {
        val values = routes.values.toSet()
        jarvisLauncherTileSpecs().forEach { spec ->
            assertTrue(
                "Launcher tile '${spec.title}' points at unknown route '${spec.route}'",
                values.contains(spec.route)
            )
        }
    }

    @Test
    fun noDuplicateRouteValues() {
        val duplicates = routes.values.groupingBy { it }.eachCount().filter { it.value > 1 }
        assertTrue("Duplicate route values: $duplicates", duplicates.isEmpty())
    }
}
