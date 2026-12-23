package com.yunduo.stretchbox.adb

import android.content.Context
import android.os.Build
import android.util.Base64
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
* 内置 ADB 客户端的密钥管理：第一次使用时生成 RSA 密钥和自签名证书并保存在应用私有存储，
* 之后复用，所以配对一次就够了。
*/
class StretchAdbManager private constructor(ctx: Context) : AbsAdbConnectionManager() {

 private val keyPriv: PrivateKey
 private val keyCert: Certificate

 init {
  setApi(Build.VERSION.SDK_INT)
  setTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
  val pair = loadOrCreate(ctx)
  keyPriv = pair.first
  keyCert = pair.second
 }

 override fun getPrivateKey(): PrivateKey = keyPriv

 override fun getCertificate(): Certificate = keyCert

 override fun getDeviceName(): String = "StretchBox"

 companion object {
  @Volatile private var inst: StretchAdbManager? = null

  fun get(ctx: Context): StretchAdbManager =
   inst ?: synchronized(this) {
    inst ?: StretchAdbManager(ctx.applicationContext).also { inst = it }
   }
 }
}

private fun loadOrCreate(ctx: Context): Pair<PrivateKey, Certificate> {
 val sp = ctx.applicationContext.getSharedPreferences("adbkey", Context.MODE_PRIVATE)
 try {
  val pb = sp.getString("priv", null)
  val cb = sp.getString("cert", null)
  if (pb != null && cb != null) {
   val priv = KeyFactory.getInstance("RSA")
    .generatePrivate(PKCS8EncodedKeySpec(Base64.decode(pb, Base64.NO_WRAP)))
   val cert = CertificateFactory.getInstance("X.509")
    .generateCertificate(ByteArrayInputStream(Base64.decode(cb, Base64.NO_WRAP)))
   return priv to cert
  }
 } catch (_: Throwable) {
  // 读取失败就重新生成（需要重新配对）
 }
 val kpg = KeyPairGenerator.getInstance("RSA")
 kpg.initialize(2048)
 val kp = kpg.generateKeyPair()
 val subject = X500Name("CN=StretchBox")
 val now = System.currentTimeMillis()
 val builder = JcaX509v3CertificateBuilder(
  subject, BigInteger.valueOf(now),
  Date(now - 86_400_000L), Date(now + 3650L * 86_400_000L),
  subject, kp.public
 )
 val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
 val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
 sp.edit()
  .putString("priv", Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
  .putString("cert", Base64.encodeToString(cert.encoded, Base64.NO_WRAP))
  .apply()
 return kp.private to cert
}
