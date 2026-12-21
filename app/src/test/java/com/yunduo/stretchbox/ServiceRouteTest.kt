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
