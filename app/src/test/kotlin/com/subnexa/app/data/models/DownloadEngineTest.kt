package com.subnexa.app.data.models

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class DownloadEngineTest {
    private lateinit var server: MockWebServer
    private lateinit var directory: File
    private lateinit var engine: DownloadEngine

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        directory = File(System.getProperty("java.io.tmpdir"), "subnexa-download-test-${System.nanoTime()}")
        directory.mkdirs()
        engine = DownloadEngine(
            OkHttpClient.Builder().build(),
            Dispatchers.Default,
            CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        directory.deleteRecursively()
    }

    private fun sha(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun start(url: String, destination: File, size: Long?, hash: String?): Pair<CompletableDeferred<DownloadResult>, CompletableDeferred<String>> {
        val done = CompletableDeferred<DownloadResult>()
        val error = CompletableDeferred<String>()
        engine.start(url, destination, size, hash, { done.complete(it) }, { error.complete(it) })
        return done to error
    }

    @Test
    fun `downloads verifies checksum and renames atomically`() = runBlocking {
        val body = "0123456789".repeat(100)
        server.enqueue(MockResponse().setBody(body))
        val target = File(directory, "model.bin")
        val (done, error) = start(server.url("/model").toString(), target, body.length.toLong(), sha(body))
        val result = withTimeout(10_000) { done.await() }
        assertEquals(body.length.toLong(), result.size)
        assertEquals(sha(body), result.sha256)
        assertTrue(target.exists())
        assertFalse(error.isCompleted)
        assertEquals(DownloadState.Installed, engine.state.first())
    }

    @Test
    fun `resumes from part file with 206`() = runBlocking {
        val body = "abcdefghij".repeat(50)
        val half = body.length / 2
        val part = File(directory, "model.bin.part")
        part.writeText(body.substring(0, half))
        server.enqueue(
            MockResponse()
                .setResponseCode(206)
                .setHeader("Content-Range", "bytes $half-${body.length - 1}/${body.length}")
                .setBody(body.substring(half))
        )
        val target = File(directory, "model.bin")
        val (done, _) = start(server.url("/model").toString(), target, body.length.toLong(), sha(body))
        withTimeout(10_000) { done.await() }
        assertEquals(body, target.readText())
        assertEquals("bytes=$half-", server.takeRequest().getHeader("Range"))
    }

    @Test
    fun `server ignoring range restarts the file`() = runBlocking {
        val body = "restarted content"
        File(directory, "model.bin.part").writeText("stale")
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val target = File(directory, "model.bin")
        val (done, _) = start(server.url("/model").toString(), target, body.length.toLong(), sha(body))
        withTimeout(10_000) { done.await() }
        assertEquals(body, target.readText())
    }

    @Test
    fun `checksum mismatch deletes part and reports failure`() = runBlocking {
        server.enqueue(MockResponse().setBody("wrong content"))
        val target = File(directory, "model.bin")
        val (done, error) = start(server.url("/model").toString(), target, null, sha("expected"))
        val message = withTimeout(10_000) { error.await() }
        assertTrue(message.contains("Checksum", true))
        assertFalse(done.isCompleted)
        assertFalse(File(directory, "model.bin.part").exists())
    }

    @Test
    fun `cancel keeps part and stops writing`() = runBlocking {
        server.enqueue(MockResponse().setBody("x".repeat(20_000)).setBodyDelay(1, java.util.concurrent.TimeUnit.SECONDS))
        val target = File(directory, "model.bin")
        val (done, error) = start(server.url("/model").toString(), target, 20_000L, null)
        delay(150)
        engine.cancel()
        delay(300)
        assertEquals(DownloadState.Cancelled, engine.state.first())
        assertFalse(done.isCompleted)
        assertFalse(error.isCompleted)
    }

    @Test
    fun `size mismatch is reported`() = runBlocking {
        server.enqueue(MockResponse().setBody("short"))
        val target = File(directory, "model.bin")
        val (done, error) = start(server.url("/model").toString(), target, 999L, null)
        val message = withTimeout(10_000) { error.await() }
        assertTrue(message.contains("size", true))
        assertFalse(done.isCompleted)
    }
}
