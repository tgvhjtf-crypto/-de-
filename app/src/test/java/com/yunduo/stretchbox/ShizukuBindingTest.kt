package com.yunduo.stretchbox

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.Binder
import android.os.Looper
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.shizuku.ServiceClient.Phase
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import rikka.shizuku.Shizuku
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [ShizukuBindingTest.Sdk::class],
    instrumentedPackages = ["rikka.shizuku"])
class ShizukuBindingTest {
    @Implements(Shizuku::class, isInAndroidSdk = false)
    class Sdk {
        companion object {
            val calls = mutableListOf<ServiceConnection>()
            @JvmStatic @Implementation fun pingBinder() = true
            @JvmStatic @Implementation fun checkSelfPermission() = 0
            @JvmStatic @Implementation fun getUid() = 2000
            @JvmStatic @Implementation fun getVersion() = 13
            @JvmStatic @Implementation fun getSELinuxContext() = "test"

            @JvmStatic @Implementation
            fun bindUserService(args: Shizuku.UserServiceArgs, connection: ServiceConnection) {
                calls.add(connection)
            }

            @JvmStatic @Implementation
            fun unbindUserService(args: Shizuku.UserServiceArgs, connection: ServiceConnection, remove: Boolean) {}
        }
    }

    private val name = ComponentName("example.test", "Service")
    private val main get() = shadowOf(Looper.getMainLooper())
    private fun bind() = ServiceClient.bind(RuntimeEnvironment.getApplication())

    @Before fun start() {
        ServiceClient.selectMode(0)
        ServiceClient.selectMode(1)
        Sdk.calls.clear()
        bind()
        assertEquals(Phase.BINDING, ServiceClient.phase)
    }

    @After fun finish() {
        ServiceClient.selectMode(0)
        main.idleFor(Duration.ofSeconds(20))
        Sdk.calls.clear()
    }

    @Test fun slowCallbackSurvivesRefreshAtFourSeconds() {
        main.idleFor(Duration.ofSeconds(4))
        bind()
        main.idleFor(Duration.ofSeconds(1))
        Sdk.calls.single().onServiceConnected(name, Binder())
        main.idleFor(Duration.ofSeconds(16))
        assertEquals(1, Sdk.calls.size)
        assertEquals(Phase.CONNECTED, ServiceClient.phase)
        assertTrue(ServiceClient.readyFor(1))
    }

    @Test fun nullBindingRetriesOnceAndIgnoresOldConnection() {
        val old = Sdk.calls.single()
        old.onNullBinding(name)
        main.idle()
        assertEquals(Phase.RETRYING, ServiceClient.phase)
        val current = Binder()
        Sdk.calls.last().onServiceConnected(name, current)
        old.onServiceDisconnected(name)
        old.onServiceConnected(name, Binder())
        main.idleFor(Duration.ofSeconds(20))
        assertEquals(2, Sdk.calls.size)
        assertSame(current, ServiceClient.service?.asBinder())
    }

    @Test fun twoTimeoutsDoNotStartAThirdService() {
        main.idleFor(Duration.ofSeconds(7))
        assertEquals(Phase.RETRYING, ServiceClient.phase)
        main.idleFor(Duration.ofSeconds(9))
        assertEquals(Phase.FAILED, ServiceClient.phase)
        Sdk.calls.last().onServiceConnected(name, Binder())
        main.idleFor(Duration.ofSeconds(20))
        assertEquals(2, Sdk.calls.size)
        assertNull(ServiceClient.service)
    }
}
