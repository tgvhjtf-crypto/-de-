package com.yunduo.stretchbox

import android.os.Binder
import com.yunduo.stretchbox.service.AdbMain
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.util.AppLog
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ServiceRouteTest {
    @Test fun staleBinderDoesNotTakeOverOrRepeatLaunch() = with(ServiceClient) {
        val adb = Binder()
        val root = Binder()
        val version = AdbMain.ADB_SERVER_VERSION
        var ready = 0
        try {
            selectMode(0)
            assertTrue(onServiceBinder(adb, version, false))
            assertTrue(adbAlive())
            selectMode(2)
            assertNull(service)
            assertFalse(onServiceBinder(root, version, true))
            rootAllowed = true
            whenReady { ready++ }
            assertFalse(onServiceBinder(adb, version, false))
            assertEquals(0, ready)
            assertTrue(onServiceBinder(root, version, true))
            assertTrue(onServiceBinder(root, version, true))
            assertEquals(1, ready)
            assertTrue(rootMode)
            assertFalse(adbMode)
            assertTrue(AppLog.sessionText().contains("Root 服务已连接"))
            selectMode(1)
            assertFalse(onServiceBinder(root, version, true))
            assertNull(service)
        } finally {
            selectMode(1)
            revokeRoot()
        }
    }

    @Test fun lateDisconnectCannotClearANewConnectionOrReuseOldLaunch() = with(ServiceClient) {
        val cancelled: (IStretchService) -> Unit = { fail("callback belonged to a closed container") }
        try {
            selectMode(1)
            whenReady(cancelled)
            cancelWait(cancelled)
            val cls = Class.forName("com.yunduo.stretchbox.shizuku.ServiceClient\$ShizukuConnection")
            fun callback() = cls.getDeclaredConstructor(android.content.Context::class.java)
                .apply { isAccessible = true }
                .newInstance(org.robolectric.RuntimeEnvironment.getApplication()) as android.content.ServiceConnection
            val connection = ServiceClient::class.java.getDeclaredField("conn").apply { isAccessible = true }
            val old = callback()
            val fresh = callback()
            val name = android.content.ComponentName("example.test", "Service")
            val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            connection.set(null, old)
            old.onServiceConnected(name, Binder())
            connection.set(null, fresh)
            val live = Binder()
            fresh.onServiceConnected(name, live)
            old.onServiceDisconnected(name)
            looper.idle()
            assertTrue(readyFor(1))
            assertSame(live, service?.asBinder())
            assertFalse(readyFor(0))
            assertFalse(readyFor(2))
            shizukuDied()
            assertFalse(readyFor(1))
            assertNull(service)
        } finally {
            shizukuDied()
            selectMode(0)
            selectMode(1)
        }
    }

    @Test fun switchingFromAdbDoesNotLaunchAStaleRequest() = with(ServiceClient) {
        try {
            selectMode(0)
            whenReady { fail("old ADB request") }
            selectMode(2)
            rootAllowed = true
            assertFalse(onServiceBinder(Binder(), AdbMain.ADB_SERVER_VERSION, false))
            assertTrue(onServiceBinder(Binder(), AdbMain.ADB_SERVER_VERSION, true))
            assertTrue(readyFor(2))
            assertFalse(adbAlive())
            revokeRoot()
            assertFalse(readyFor(2))
        } finally { selectMode(1); revokeRoot() }
    }

    @Test fun logIncludesRecentStagesAndUpdatesAfterClear() {
        AppLog.init(org.robolectric.RuntimeEnvironment.getApplication())
        AppLog.clear()
        val initial = AppLog.revision.value
        AppLog.i("Launch", "game request")
        AppLog.i("Render", "first frame")
        assertTrue(AppLog.revision.value > initial)
        assertTrue(AppLog.readTail(1000).contains("first frame"))
        AppLog.clear()
        assertEquals("", AppLog.readTail(1000))
    }
}
