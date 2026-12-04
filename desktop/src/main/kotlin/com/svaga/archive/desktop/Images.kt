package com.svaga.archive.desktop

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration

/** Covers and avatars: memory cache, then a disk cache in %LOCALAPPDATA%, then the network. */
object Images {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build()
    private val gate = Semaphore(6)
    private val memory = object : LinkedHashMap<String, ImageBitmap>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 400
    }

    private fun key(url: String): String =
        MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }

    fun cached(url: String): ImageBitmap? = synchronized(memory) { memory[url] }

    suspend fun load(url: String): ImageBitmap? {
        cached(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cached(url)?.let { return@withPermit it }
                val file = File(AppDirs.cache, key(url))
                // avatars change under the same address only with a new ?v=, so the disk copy is always right
                val bytes = if (file.exists() && file.length() > 0) runCatching { file.readBytes() }.getOrNull() else null
                    ?: runCatching {
                        val r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
                        if (r.statusCode() == 200) r.body().also { b -> runCatching { file.writeBytes(b) } } else null
                    }.getOrNull()
                val bmp = bytes?.let { runCatching { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
                if (bmp != null) synchronized(memory) { memory[url] = bmp }
                bmp
            }
        }
    }
}

@Composable
fun NetImage(url: String, modifier: Modifier, scale: ContentScale = ContentScale.Crop, placeholder: @Composable () -> Unit = {}) {
    val bmp by produceState(Images.cached(url), url) { if (value == null) value = Images.load(url) }
    val b = bmp
    if (b != null) Image(b, null, modifier, contentScale = scale) else placeholder()
}
