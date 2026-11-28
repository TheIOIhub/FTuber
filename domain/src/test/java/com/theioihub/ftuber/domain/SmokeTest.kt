package com.theioihub.ftuber.domain

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Proves the JVM test task is wired and the Gradle skeleton is configured. */
class SmokeTest {
    @Test
    fun modulesAreConfigured() {
        val root = File(System.getProperty("ftuber.root"))
        val settings = File(root, "settings.gradle.kts").readText()
        val catalog = File(root, "gradle/libs.versions.toml").readText()
        val wrapper = File(root, "gradle/wrapper/gradle-wrapper.properties").readText()

        listOf(":domain", ":data", ":player", ":app").forEach { module ->
            assertTrue("settings.gradle.kts must include $module", settings.contains("\"$module\""))
        }
        listOf(
            "agp",
            "kotlin",
            "ksp",
            "compose-compiler",
            "hilt",
            "hilt-navigation-compose",
            "media3-exoplayer",
            "room-runtime",
            "room-ktx",
            "okhttp",
            "org-json",
            "coil-compose",
        ).forEach { alias ->
            assertTrue("version catalog must pin $alias", catalog.contains("$alias ="))
        }
        assertTrue("wrapper must use Gradle 8.7", wrapper.contains("gradle-8.7-bin.zip"))
    }
}
