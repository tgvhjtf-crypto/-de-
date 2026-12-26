package com.yunduo.stretchbox

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.Binder
import android.os.Looper
import com.yunduo.stretchbox.shizuku.ServiceClient
import com.yunduo.stretchbox.shizuku.ShellReminder
import com.yunduo.stretchbox.service.AdbMain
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
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, shadows = [ShizukuBindingTest.Sdk::class],
    instrumentedPackages = ["rikka.shizuku"])
class ShizukuBindingTest {
    @Implements(Shizuku::class, isInAndroidSdk = false)
    class Sdk {
        companion object {
            val calls = mutableListOf<ServiceConnection>()
            @JvmStatic @Implementation fun pingBinder() = true
            var granted = true
            @JvmStatic @Implementation fun checkSelfPermission() = if (granted) 0 else -1
            var serverUid = 2000
            @JvmStatic @Implementation fun getUid() = serverUid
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
    private val notices get() = shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java))
    private fun notice() = notices.getNotification(ShellReminder.ID)
    private fun bind() = ServiceClient.bind(RuntimeEnvironment.getApplication())

    @Before fun start() {
        Sdk.granted = true
        Sdk.serverUid = 2000
        notices.setNotificationsEnabled(true)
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

    @Test fun onlyFinalFailureOffersShellAndSuccessfulRebindClearsIt() {
        main.idleFor(Duration.ofSeconds(15))
        assertNull(notice())
        main.idleFor(Duration.ofSeconds(1))
        val alert = requireNotNull(notice())
        assertTrue(alert.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("Shell"))
        val open = shadowOf(alert.contentIntent)
        assertTrue(open.isActivity)
        assertTrue(open.isImmutable)
        assertEquals(ShellReminder.ACTION, open.savedIntent.action)
        assertEquals(MainActivity::class.java.name, open.savedIntent.component?.className)
        assertFalse(ServiceClient.usingShell)
        assertFalse(ShellReminder.takeInAppPrompt())
        bind()
        Sdk.calls.last().onServiceConnected(name, Binder())
        main.idle()
        assertTrue(ServiceClient.readyFor(1))
        assertNull(notice())
        Sdk.calls.last().onServiceDisconnected(name)
        main.idle()
        assertNotNull(notice())
        ServiceClient.selectMode(0)
        assertNull(notice())
    }

    @Test fun dismissalSurvivesRetriesAndDirectAttemptDoesNotTriggerAnotherAlert() {
        main.idleFor(Duration.ofSeconds(16))
        assertNotNull(notice())
        RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java).cancel(ShellReminder.ID)
        bind()
        main.idleFor(Duration.ofSeconds(16))
        assertNull(notice())
        requestShell()
        main.idleFor(Duration.ofSeconds(13))
        assertNull(notice())
    }

    @Test fun disabledNotificationsOfferOneInAppPromptInstead() {
        notices.setNotificationsEnabled(false)
        main.idleFor(Duration.ofSeconds(16))
        assertNull(notice())
        assertTrue(ShellReminder.takeInAppPrompt())
        assertFalse(ShellReminder.takeInAppPrompt())
    }

    @Test fun noReminderAfterPermissionLossAndNoStaleAlertOnShizukuDeath() {
        main.idleFor(Duration.ofSeconds(8))
        Sdk.granted = false
        main.idleFor(Duration.ofSeconds(8))
        assertNull(notice())
        assertFalse(ShellReminder.takeInAppPrompt())
        Sdk.granted = true
        Sdk.serverUid = 0
        bind()
        main.idleFor(Duration.ofSeconds(16))
        assertTrue(requireNotNull(notice()).extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("ADB"))
        ServiceClient.shizukuDied()
        assertNull(notice())
    }

    private class ShellProcess : Process() {
        private val closed = CountDownLatch(1)
        override fun waitFor(): Int { closed.await(); return 0 }
        override fun destroy() = closed.countDown()
        override fun exitValue() = if (closed.count == 0L) 0 else throw IllegalThreadStateException()
        override fun getInputStream() = java.io.ByteArrayInputStream(byteArrayOf())
        override fun getErrorStream() = java.io.ByteArrayInputStream(byteArrayOf())
        override fun getOutputStream() = java.io.ByteArrayOutputStream()
    }

    private fun requestShell(): String {
        val tickets = ArrayBlockingQueue<String>(1)
        assertTrue(ServiceClient.startShell(RuntimeEnvironment.getApplication()) { _, ticket ->
            tickets.add(ticket)
            ShellProcess()
        })
        return requireNotNull(tickets.poll(3, TimeUnit.SECONDS))
    }

    @Test fun directShellRequiresCurrentRequestAndCannotBeTakenOverByAdbOrLateSdk() {
        val stale = Sdk.calls.single()
        val ticket = requestShell()
        val version = AdbMain.ADB_SERVER_VERSION
        assertFalse(ServiceClient.onServiceBinder(Binder(), version, false))
        assertFalse(ServiceClient.onServiceBinder(Binder(), version, true, ticket))
        assertFalse(ServiceClient.onServiceBinder(Binder(), version, false, "previous"))
        val shell = Binder()
        assertTrue(ServiceClient.onServiceBinder(shell, version, false, ticket))
        stale.onServiceConnected(name, Binder())
        main.idleFor(Duration.ofSeconds(20))
        assertTrue(ServiceClient.usingShell)
        assertTrue(ServiceClient.readyFor(1))
        assertFalse(ServiceClient.adbAlive())
        assertSame(shell, ServiceClient.service?.asBinder())
        ServiceClient.selectMode(0)
        assertFalse(ServiceClient.onServiceBinder(shell, version, false, ticket))
    }

    @Test fun timedOutShellAndWrongIdentityCannotConnect() {
        Sdk.serverUid = 0
        assertFalse(ServiceClient.startShell(RuntimeEnvironment.getApplication()))
        Sdk.serverUid = 2000
        val expired = requestShell()
        main.idleFor(Duration.ofSeconds(13))
        assertEquals(Phase.FAILED, ServiceClient.phase)
        assertFalse(ServiceClient.onServiceBinder(Binder(), AdbMain.ADB_SERVER_VERSION, false, expired))
        assertNull(ServiceClient.service)
    }

    @Test fun directConnectionRequiresAuthorizationAndEndsWithShizuku() {
        Sdk.granted = false
        assertFalse(ServiceClient.startShell(RuntimeEnvironment.getApplication()))
        Sdk.granted = true
        val ticket = requestShell()
        val binder = Binder()
        val version = AdbMain.ADB_SERVER_VERSION
        Sdk.granted = false
        assertFalse(ServiceClient.onServiceBinder(binder, version, false, ticket))
        Sdk.granted = true
        assertTrue(ServiceClient.onServiceBinder(binder, version, false, ticket))
        ServiceClient.shizukuDied()
        assertFalse(ServiceClient.usingShell)
        assertNull(ServiceClient.service)
        assertFalse(ServiceClient.onServiceBinder(binder, version, false, ticket))
    }
}
