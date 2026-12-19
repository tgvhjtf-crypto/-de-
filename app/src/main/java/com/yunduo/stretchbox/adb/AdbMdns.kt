package com.yunduo.stretchbox.adb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** 用系统的 NSD(mDNS) 找本机无线调试的端口（配对端口 / 连接端口） */
object AdbMdns {
 const val TYPE_PAIRING = "_adb-tls-pairing._tcp"
 const val TYPE_CONNECT = "_adb-tls-connect._tcp"

 /** 返回本机上该服务的端口；超时返回 null。会忽略局域网里别的设备 */
 fun discoverLocal(ctx: Context, type: String, timeoutMs: Long): AdbEndpoint? {
  val nsd = ctx.applicationContext.getSystemService(NsdManager::class.java) ?: return null
  val found = LinkedBlockingQueue<NsdServiceInfo>()
  val failed = AtomicBoolean(false)
  val listener = object : NsdManager.DiscoveryListener {
   override fun onDiscoveryStarted(serviceType: String) {}
   override fun onServiceFound(info: NsdServiceInfo) { found.offer(info) }
   override fun onServiceLost(info: NsdServiceInfo) {}
   override fun onDiscoveryStopped(serviceType: String) {}
   override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { failed.set(true) }
   override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
  }
  try {
   nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
  } catch (_: Throwable) {
   return null
  }
  val end = SystemClock.elapsedRealtime() + timeoutMs
  try {
   while (!failed.get() && SystemClock.elapsedRealtime() < end) {
    val info = found.poll(300, TimeUnit.MILLISECONDS) ?: continue
    val port = resolveLocalPort(nsd, info)
    if (port != null) return port
   }
  } finally {
   try { nsd.stopServiceDiscovery(listener) } catch (_: Throwable) {}
  }
  return null
 }

 @Suppress("DEPRECATION")
 private fun resolveLocalPort(nsd: NsdManager, info: NsdServiceInfo): AdbEndpoint? {
  val latch = CountDownLatch(1)
  var port: AdbEndpoint? = null
  val rl = object : NsdManager.ResolveListener {
   override fun onResolveFailed(i: NsdServiceInfo, errorCode: Int) { latch.countDown() }
   override fun onServiceResolved(i: NsdServiceInfo) {
    val addr = i.host
    if (addr != null && isLocal(addr) && i.port in 1..65535) {
     addr.hostAddress?.let { port = AdbEndpoint(it, i.port) }
    }
    latch.countDown()
   }
  }
  try {
   nsd.resolveService(info, rl)
  } catch (_: Throwable) {
   return null
  }
  latch.await(3, TimeUnit.SECONDS)
  return port
 }

 private fun norm(a: InetAddress): String = (a.hostAddress ?: "").substringBefore('%')

 private fun isLocal(a: InetAddress): Boolean {
  if (a.isLoopbackAddress) return true
  val me = norm(a)
  return try {
   NetworkInterface.getNetworkInterfaces().toList().any { ni ->
    ni.inetAddresses.toList().any { norm(it) == me }
   }
  } catch (_: Throwable) {
   false
  }
 }
}
