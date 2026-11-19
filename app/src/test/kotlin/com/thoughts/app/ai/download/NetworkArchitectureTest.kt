package com.thoughts.app.ai.download

import java.io.File
import org.junit.Assert.*
import org.junit.Test

/** Regression guard over app-owned sources; native positive controls remain indispensable. */
class NetworkArchitectureTest {
  private val allowed = "ai/download/HttpUrlConnectionModelPackHttpClient.kt"
  private val network = Regex("""java\.net\.(URL|HttpURLConnection|URLConnection|Socket|DatagramSocket|InetAddress|\*)|javax\.net|java\.nio\.channels\.(SocketChannel|DatagramChannel)|okhttp|io\.ktor\.client|retrofit|android\.app\.DownloadManager|android\.webkit\.WebView""", RegexOption.IGNORE_CASE)
  private fun violations(path: String, text: String) = path != allowed && network.containsMatchIn(text)

  @Test fun onlyTheAuditedDownloadAdapterMayOwnNetworkingApis() {
    val candidates = listOf(File("src/main/kotlin/com/thoughts/app"), File("app/src/main/kotlin/com/thoughts/app"))
    val root = candidates.firstOrNull { it.isDirectory } ?: error("Cannot locate production source root")
    val rejected = root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }
      .filter { violations(it.relativeTo(root).invariantSeparatorsPath, it.readText()) }.map { it.relativeTo(root).invariantSeparatorsPath }.toList()
    assertTrue("Networking outside audited model-download adapter: $rejected", rejected.isEmpty())
  }
  @Test fun policyRejectsQualifiedImportsAndAlternativeNetworkStacks() {
    listOf("import java.net.Socket", "java.net.URL(\"https://example.invalid\")", "java.nio.channels.SocketChannel.open()", "import okhttp3.OkHttpClient", "android.app.DownloadManager").forEach {
      assertTrue(it, violations("ai/inference/NewFallback.kt", it))
    }
    assertFalse(violations(allowed, "import java.net.HttpURLConnection"))
    assertFalse(violations("ai/prompting/Formatter.kt", "import java.net.URI"))
  }
}
