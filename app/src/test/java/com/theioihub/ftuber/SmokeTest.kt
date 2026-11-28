package com.theioihub.ftuber

import androidx.activity.ComponentActivity
import dagger.hilt.android.HiltAndroidApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reflection check of the Hilt shell; app classes are only on the app test classpath. */
class SmokeTest {
    @Test
    fun modulesAreConfigured() {
        assertTrue(
            "FTuberApp must carry @HiltAndroidApp",
            FTuberApp::class.java.isAnnotationPresent(HiltAndroidApp::class.java),
        )
        val directSuperclass = MainActivity::class.java.superclass
        val declaredSuperclass =
            if (directSuperclass.name.startsWith("com.theioihub.ftuber.Hilt_")) {
                directSuperclass.superclass
            } else {
                directSuperclass
            }
        assertTrue(
            "MainActivity must be a ComponentActivity",
            ComponentActivity::class.java.isAssignableFrom(MainActivity::class.java),
        )
        assertEquals(
            "MainActivity must be declared on top of ComponentActivity",
            ComponentActivity::class.java,
            declaredSuperclass,
        )
    }
}
