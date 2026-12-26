package com.yunduo.stretchbox.adb

import android.os.Binder
import android.os.Bundle
import com.yunduo.stretchbox.service.AdbMain
import com.yunduo.stretchbox.service.ShellLaunch
import com.yunduo.stretchbox.shizuku.ServiceClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class BinderSenderTest {
    @Test fun publicResolverOnlyRetriesMissingShellRepliesForItsOwnUser() {
        val ok = Bundle().apply { putBoolean("ok", true) }
        val denied = Bundle().apply { putBoolean("ok", false) }
        val unexpected: () -> Bundle? = { error("unexpected delivery") }
        assertSame(ok, BinderSender.deliver(false, 0, { null }) { ok })
        assertSame(ok, BinderSender.deliver(false, 0, { throw NoSuchMethodException() }) { ok })
        assertSame(ok, BinderSender.deliver(false, 0, { ok }, unexpected))
        assertSame(denied, BinderSender.deliver(false, 0, { denied }, unexpected))
        assertNull(BinderSender.deliver(false, 10, { null }, unexpected))
        assertNull(BinderSender.deliver(true, 0, { null }, unexpected))
    }

    @Test fun launchUsesCurrentAndroidUserAndChecksTheShellIdentity() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val ctx = object : android.content.ContextWrapper(app) {
            override fun getApplicationInfo() = android.content.pm.ApplicationInfo().apply {
                uid = 1012345
                sourceDir = "/data/app/example/base.apk"
            }
        }
        val cmd = ShellLaunch.adbCommand(ctx)
        assertTrue(cmd.contains("id -u"))
        assertTrue(cmd.contains("2000"))
        assertTrue(cmd.contains("AdbMain ${ctx.packageName} 10 "))
        assertTrue(cmd.contains("SERVICE_EXITED"))
    }

    @Test fun previousAdbServiceCanReconnectAfterUpdate() {
        try {
            ServiceClient.selectMode(0)
            assertTrue(ServiceClient.onServiceBinder(Binder(), 5, false))
            assertTrue(ServiceClient.adbAlive())
        } finally { ServiceClient.selectMode(1) }
    }

    @Test fun skipOnlyWhileAttachedAndConfirmedWithALiveClient() {
        var alive = true
        val client = object : Binder() { override fun pingBinder() = alive }
        val reply = Bundle().apply { putBinder("client", client) }
        val connection = BinderSender.Connection()
        assertTrue(connection.needsDelivery(true))
        connection.received(reply)
        assertTrue(connection.needsDelivery(true)) // 未确认
        connection.received(Bundle().apply { putBoolean("ok", true) })
        assertTrue(connection.needsDelivery(true)) // 旧客户端
        reply.putBoolean("ok", true)
        connection.received(reply)
        repeat(19) { assertFalse(connection.needsDelivery(true)) }
        assertTrue(connection.needsDelivery(true)) // 定期核对
        connection.received(reply)
        assertFalse(connection.needsDelivery(true))
        alive = false
        assertTrue(connection.needsDelivery(true))
        alive = true
        assertTrue(connection.needsDelivery(true)) // 断开后的下一次仍须回传
        connection.received(reply)
        assertFalse(connection.needsDelivery(true))
        assertTrue(connection.needsDelivery(false))
        assertTrue(connection.needsDelivery(true))
    }

    @Test fun onlyAnAcceptedProviderCallReceivesTheLifetimeBinder() {
        val provider = BinderProvider()
        val extras = Bundle().apply {
            putBinder("binder", Binder())
            putInt("version", AdbMain.ADB_SERVER_VERSION)
        }
        fun deliver() = provider.call("sendBinder", null, extras)
        val caller = Binder.getCallingUid()
        try {
            ServiceClient.selectMode(0)
            ShadowBinder.setCallingUid(10123)
            assertNull(deliver())
            ShadowBinder.setCallingUid(0)
            assertNull(deliver()) // 类型与身份不匹配
            ShadowBinder.setCallingUid(2000)
            assertNotNull(deliver()?.getBinder("client"))
            ServiceClient.selectMode(2)
            assertNull(deliver()?.getBinder("client"))
            ServiceClient.rootAllowed = true
            extras.putBoolean("root", true)
            ShadowBinder.setCallingUid(0)
            assertNotNull(deliver()?.getBinder("client"))
        } finally {
            ShadowBinder.setCallingUid(caller)
            ServiceClient.selectMode(1)
            ServiceClient.revokeRoot()
        }
    }
}
