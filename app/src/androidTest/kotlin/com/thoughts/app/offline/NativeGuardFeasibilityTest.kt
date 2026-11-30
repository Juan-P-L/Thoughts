package com.thoughts.app.offline

import android.provider.Settings
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.URL
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeGuardFeasibilityTest {
  @Test fun disposableGuardProof() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val arguments = InstrumentationRegistry.getArguments()
    assumeTrue(arguments.getString("thoughtsNativeGuard") == "1")
    val mode = arguments.getString("guardMode") ?: "ipc"
    // Platform entropy IPC only; no engine/embedder/AI graph is initialized here.
    java.security.SecureRandom().nextBytes(ByteArray(32))
    java.util.UUID.randomUUID()
    NativeNetworkGuard.load()
    assertEquals(0, NativeNetworkGuard.prepare())
    Log.i("ThoughtsNativeGuard", "PREPARING mode=$mode") // Opens fixed logd transport before inventory.
    val installed = NativeNetworkGuard.install()
    Log.i("ThoughtsNativeGuard", "INSTALLED $installed mode=$mode")
    assertTrue(installed.contains("tsync=0 "))
    Log.i("ThoughtsNativeGuard", "ATTEMPT mode=$mode")
    if (mode == "ipc") {
      Settings.Global.getInt(instrumentation.targetContext.contentResolver, Settings.Global.AIRPLANE_MODE_ON)
      instrumentation.targetContext.packageManager.getPackageInfo(instrumentation.targetContext.packageName, 0)
      val file = java.io.File.createTempFile("offline-guard", ".txt", instrumentation.targetContext.cacheDir)
      file.writeText("synthetic"); assertEquals("synthetic", file.readText()); file.delete()
      val thread = Thread { Log.i("ThoughtsNativeGuard", "FUTURE_THREAD local=true") }
      thread.start(); thread.join()
      NativeNetworkGuard.attempt(0)
      Log.i("ThoughtsNativeGuard", "IPC_PASS")
    } else if (mode == "java") {
      java.net.Socket().use { it.connect(java.net.InetSocketAddress("192.0.2.1", 443), 1000) }
      fail("Network control unexpectedly returned")
    } else if (mode == "java-url") {
      URL("https://192.0.2.1/").openConnection().apply { connectTimeout = 1000 }.getInputStream().close()
      fail("HTTPS control unexpectedly returned")
    } else if (mode == "future-thread") {
      val thread = Thread { NativeNetworkGuard.attempt(1) }
      thread.start(); thread.join()
      fail("Future-thread control unexpectedly returned")
    } else {
      val code = mapOf("ipv4" to 1, "ipv6" to 2, "dns" to 3, "existing-write" to 4, "send" to 5, "connect" to 6, "thread" to 7).getValue(mode)
      NativeNetworkGuard.attempt(code)
      fail("Native control unexpectedly returned")
    }
  }
}
