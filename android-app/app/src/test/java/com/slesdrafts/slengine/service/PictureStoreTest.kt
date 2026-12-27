package com.slesdrafts.slengine.service

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.request.SuccessResult
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PictureStoreTest {
    @Test fun picturesStayAndPagesDoNot() {
        assertEquals("public, max-age=1209600", PictureStore.cacheControl("image/png", "public, max-age=86400"))
        assertEquals("no-store", PictureStore.cacheControl("text/html; charset=utf-8", "public, max-age=86400"))
        assertEquals("no-cache", PictureStore.cacheControl(null, "no-cache"))
    }

    /** The server wants to be asked again at once; the picture still comes from the phone the second time. */
    @Test fun aPictureIsAskedForOnce() {
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val asked = AtomicInteger()
        val server = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) try {
                server.accept().use { c ->
                    val lines = c.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine()?.ifEmpty { null } }.toList() }
                    asked.incrementAndGet()
                    val page = "page" in lines.first()
                    val body = if (page) "page".toByteArray() else png
                    c.getOutputStream().apply {
                        write(("HTTP/1.1 200 OK\r\nContent-Type: ${if (page) "text/html" else "image/png"}\r\nCache-Control: public, max-age=0\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                        write(body); flush()
                    }
                }
            } catch (_: java.io.IOException) {
            }
        }
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val loader = PictureStore.loader(context)
            // The loader comes back on the main thread, which must not wait for it.
            fun load(path: String): ImageResult {
                val job = CoroutineScope(Dispatchers.IO).async {
                    loader.execute(ImageRequest.Builder(context).data("http://127.0.0.1:${server.localPort}/$path").memoryCachePolicy(CachePolicy.DISABLED).build())
                }
                val end = System.nanoTime() + 10_000_000_000L
                while (!job.isCompleted && System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
                assertTrue("$path did not come", job.isCompleted)
                return runBlocking { job.await() }
            }
            repeat(3) { assertTrue(load("a.png") is SuccessResult) }
            assertEquals(1, asked.get())
            repeat(2) { load("page.png") }
            assertEquals("a page is not kept as a picture", 3, asked.get())
        } finally {
            server.close()
        }
    }
}
