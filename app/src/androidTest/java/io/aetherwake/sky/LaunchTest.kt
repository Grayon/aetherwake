package io.aetherwake.sky

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.aetherwake.sky.content.FlightWorld
import io.aetherwake.sky.platform.LaunchActivity
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    @Test fun launchStage() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, LaunchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val before = FlightWorld.preparedStages
        val activity = instrumentation.startActivitySync(intent)
        try {
            instrumentation.waitForIdleSync()
            val deadline = SystemClock.elapsedRealtime() + 45_000L
            while (FlightWorld.preparedStages == before && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(160)
            }
            assertTrue("No stage finished loading its models and skeletons",
                FlightWorld.preparedStages > before)
            instrumentation.runOnMainSync { assertFalse(activity.isDestroyed) }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
