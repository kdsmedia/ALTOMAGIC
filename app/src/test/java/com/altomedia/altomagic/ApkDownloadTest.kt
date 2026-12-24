package com.altomedia.altomagic

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.ota.ApkUpdater
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exercises the real download path - HTTP, redirects, disk, hashing - against a local
 * server, so the GET button is proven to work without depending on GitHub.
 */
@RunWith(RobolectricTestRunner::class)
class ApkDownloadTest {

    private var server: ServerSocket? = null
    private val workers = mutableListOf<Thread>()

    @After
    fun stopServer() {
        runCatching { server?.close() }
        workers.forEach { it.interrupt() }
    }

    /** A tiny but structurally valid APK: the downloader checks for the two entries. */
    private fun fakeApk(): ByteArray {
        // Incompressible payload: the downloader rejects anything under a kilobyte, so a
        // run of zeros would zip down to a few hundred bytes and look like an error page.
        val random = java.util.Random(42)
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(ByteArray(8192) { random.nextInt(256).toByte() })
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("classes.dex"))
            zip.write(ByteArray(4096) { random.nextInt(256).toByte() })
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    /**
     * Serves [body] on 127.0.0.1 over a raw socket: the Android unit-test classpath has
     * no HTTP server, and the point of this test is the real client, not the server.
     * `/start.apk` answers 302, `/missing.apk` 404 and `/page.apk` an HTML error page.
     */
    private fun serve(body: ByteArray, redirectFrom: String? = null): String {
        val socket = ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1"))
        server = socket
        val thread = Thread {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                workers += Thread { respond(client, body, redirectFrom) }.also { it.isDaemon = true; it.start() }
            }
        }.also { it.isDaemon = true; it.start() }
        workers += thread
        return "http://127.0.0.1:${socket.localPort}"
    }

    private fun respond(client: Socket, body: ByteArray, redirectFrom: String?) {
        client.use { socket ->
            val reader = socket.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return
            val path = requestLine.split(' ').getOrElse(1) { "/" }
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val out = socket.getOutputStream()
            when {
                redirectFrom != null && path == redirectFrom -> out.write(
                    ("HTTP/1.1 302 Found\r\nLocation: /real.apk\r\nContent-Length: 0\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(),
                )
                path == "/missing.apk" -> out.write(
                    "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                )
                path == "/page.apk" -> {
                    val html = "<html>not found</html>".toByteArray()
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${html.size}\r\n" +
                            "Connection: close\r\n\r\n").toByteArray(),
                    )
                    out.write(html)
                }
                else -> {
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray(),
                    )
                    out.write(body)
                }
            }
            out.flush()
        }
    }

    private fun sha(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    @Test
    fun downloadsVerifiesAndKeepsThePackage() {
        val apk = fakeApk()
        val base = serve(apk)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val latch = CountDownLatch(1)
        var file: File? = null
        var error: String? = "no answer"
        ApkUpdater.downloadAny(
            ctx,
            listOf("$base/altomagic.apk"),
            "update.apk",
            expectedSha256 = sha(apk),
            onProgress = {},
            onDone = { result, err ->
                file = result?.file
                error = err
                latch.countDown()
            },
        )
        assertTrue("download must answer", latch.await(30, TimeUnit.SECONDS))
        assertNull("download must succeed: $error", error)
        assertEquals(apk.size.toLong(), file!!.length())
        assertTrue(ApkUpdater.verifySha256(file!!, sha(apk)))
    }

    @Test
    fun followsARedirectLikeTheGithubReleaseUrl() {
        val apk = fakeApk()
        val base = serve(apk, redirectFrom = "/start.apk")
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val latch = CountDownLatch(1)
        var ok = false
        ApkUpdater.downloadAny(
            ctx,
            listOf("$base/start.apk"),
            "redirect.apk",
            expectedSha256 = sha(apk),
            onProgress = {},
            onDone = { result, _ -> ok = result != null; latch.countDown() },
        )
        assertTrue(latch.await(30, TimeUnit.SECONDS))
        assertTrue("a 302 to the real file must still install", ok)
    }

    @Test
    fun rejectsAWrongHashAndLeavesNoFileBehind() {
        val apk = fakeApk()
        val base = serve(apk)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val latch = CountDownLatch(1)
        var error: String? = null
        var result: File? = null
        ApkUpdater.downloadAny(
            ctx,
            listOf("$base/altomagic.apk"),
            "tampered.apk",
            expectedSha256 = "0".repeat(64),
            onProgress = {},
            onDone = { file, err -> result = file?.file; error = err; latch.countDown() },
        )
        assertTrue(latch.await(30, TimeUnit.SECONDS))
        assertNull(result)
        assertTrue("must report the hash mismatch, got: $error", error!!.contains("SHA-256"))
        assertFalse(File(ApkUpdater.updatesDir(ctx), "tampered.apk").exists())
    }

    @Test
    fun fallsBackToTheNextMirrorWhenOneIsDead() {
        val apk = fakeApk()
        val base = serve(apk)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val latch = CountDownLatch(1)
        var ok = false
        ApkUpdater.downloadAny(
            ctx,
            listOf("$base/missing.apk", "$base/altomagic.apk"),
            "mirror.apk",
            expectedSha256 = sha(apk),
            onProgress = {},
            onDone = { result, _ -> ok = result != null; latch.countDown() },
        )
        assertTrue(latch.await(30, TimeUnit.SECONDS))
        assertTrue("a 404 mirror must not stop the update", ok)
    }

    @Test
    fun refusesAnHtmlErrorPageServedInsteadOfAPackage() {
        val base = serve(ByteArray(0))
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val latch = CountDownLatch(1)
        var error: String? = null
        var result: File? = null
        ApkUpdater.downloadAny(
            ctx,
            listOf("$base/page.apk"),
            "page.apk",
            onProgress = {},
            onDone = { file, err -> result = file?.file; error = err; latch.countDown() },
        )
        assertTrue(latch.await(30, TimeUnit.SECONDS))
        assertNull(result)
        assertTrue("must say it is not a package, got: $error", error!!.contains("BUKAN PAKET APK"))
    }

    @Test
    fun hashesTheRealPublishedPackage() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val file = File(ApkUpdater.updatesDir(ctx), "sample.apk")
        file.writeBytes(fakeApk())
        assertEquals(64, ApkUpdater.sha256Of(file)!!.length)
        assertTrue(ApkUpdater.verifySha256(file, ApkUpdater.sha256Of(file)!!))
        assertFalse(ApkUpdater.verifySha256(file, ""))
    }
}
