package com.yunduo.stretchbox.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class GameBatteryTest {
    private class Source : ContextWrapper(RuntimeEnvironment.getApplication()) {
        var attempts = 0
        var fail = false
        var attached: BroadcastReceiver? = null
        var state = Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_TEMPERATURE, 372)
            .putExtra(BatteryManager.EXTRA_VOLTAGE, 4120)

        override fun getApplicationContext(): Context = this

        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent {
            assertTrue(filter.hasAction(Intent.ACTION_BATTERY_CHANGED))
            attempts++
            if (receiver != null && fail) throw SecurityException()
            attached = receiver
            return state
        }

        override fun unregisterReceiver(receiver: BroadcastReceiver) {
            assertSame(attached, receiver)
            attached = null
        }
    }

    @Test fun threeConsumersShareSnapshotsAndFollowVisibility() {
        val context = Source()
        val battery = GameBattery()
        battery.start(context)
        battery.start(context)
        val first = battery.current()
        assertEquals(37.2f, first.temperature, .01f)
        assertEquals(4.12, first.volts, .001)
        repeat(3 * 60) { assertSame(first, battery.current()) }
        assertEquals(1, context.attempts)
        context.state.putExtra(BatteryManager.EXTRA_TEMPERATURE, 411)
        context.attached!!.onReceive(context, context.state)
        assertEquals(41.1f, battery.current().temperature, .01f)
        assertEquals(37.2f, first.temperature, .01f)
        battery.stop(context)
        battery.stop(context)
        assertNull(context.attached)
        battery.onReceive(context, context.state)
        assertEquals(0f, battery.current().temperature, .01f)
        battery.start(context)
        assertEquals(41.1f, battery.current().temperature, .01f)
        assertEquals(2, context.attempts)
        battery.stop(context)
    }

    @Test fun restrictedReceiverFallsBackToStickyReadOnlyWhileActive() {
        val context = Source().apply { fail = true }
        val battery = GameBattery()
        battery.start(context)
        assertEquals(37.2f, battery.current().temperature, .01f)
        assertEquals(2, context.attempts)
        battery.stop(context)
        assertEquals(0f, battery.current().temperature, .01f)
        assertEquals(2, context.attempts)
    }
}
