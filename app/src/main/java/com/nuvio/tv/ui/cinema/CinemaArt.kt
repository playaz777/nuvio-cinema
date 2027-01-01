package com.nuvio.tv.ui.cinema

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import com.nuvio.tv.core.image.CustomPosterFallbackInterceptor
import com.nuvio.tv.ui.util.BlurTransformation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class ArtKey(
    val url: String,
    val width: Int,
    val height: Int,
    val fit: Boolean = false,
    val blur: Boolean = false,
    val fallbackUrl: String? = null
)

/**
 * Artwork that already lives in GPU memory. Bitmaps are uploaded on the decoding thread as
 * [Bitmap.Config.HARDWARE], so the first frame that shows a poster never pays for a texture upload.
 * Process-wide and byte-bounded: returning to Home finds the same textures and paints at once.
 */
internal object CinemaArtCache {
    private const val MAX_BYTES = 48 * 1024 * 1024
    private const val BACKGROUND_BYTES = 12 * 1024 * 1024

    private val cache = object : LruCache<ArtKey, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: ArtKey, value: Bitmap): Int = value.width * value.height * 4
    }

    operator fun get(key: ArtKey): Bitmap? = cache.get(key)

    fun put(key: ArtKey, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    /** Leaves enough for an instant return, and hands the rest to the player or the system. */
    fun trimForBackground() = cache.trimToSize(BACKGROUND_BYTES)

    fun clear() = cache.evictAll()
}

/** Loads what the grid wants, nearest first, and cancels whatever navigation has made obsolete. */
internal class CinemaArtLoader(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onLoaded: (ArtKey) -> Unit
) {
    private val jobs = HashMap<ArtKey, Job>()
    private val failed = HashSet<ArtKey>()
    private val permits = Semaphore(MAX_PARALLEL)

    /** [wanted] is ordered by priority. Main thread only. */
    fun request(wanted: LinkedHashSet<ArtKey>) {
        val iterator = jobs.entries.iterator()
        while (iterator.hasNext()) {
            val (key, job) = iterator.next()
            if (key !in wanted) {
                job.cancel()
                iterator.remove()
            }
        }
        for (key in wanted) {
            if (key in jobs || key in failed || CinemaArtCache[key] != null) continue
            jobs[key] = scope.launch {
                val bitmap = permits.withPermit { load(key) }
                jobs.remove(key)
                if (bitmap == null) failed += key else CinemaArtCache.put(key, bitmap)
                onLoaded(key)
            }
        }
    }

    /** New data gets another chance at artwork that failed earlier, e.g. while offline. */
    fun retryFailed() = failed.clear()

    private suspend fun load(key: ArtKey): Bitmap? = withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context)
            .data(key.url)
            .size(key.width, key.height)
            .scale(if (key.fit) Scale.FIT else Scale.FILL)
            .precision(Precision.EXACT)
            // The texture is the cached copy; a second one on the Java heap would only cost memory.
            .memoryCachePolicy(CachePolicy.READ_ONLY)
            .allowHardware(false)
            .allowRgb565(false)
            .apply {
                if (key.blur) transformations(BlurTransformation())
                if (!key.fallbackUrl.isNullOrBlank() && key.fallbackUrl != key.url) {
                    memoryCacheKeyExtra(CustomPosterFallbackInterceptor.FALLBACK_URL_KEY, key.fallbackUrl)
                }
            }
            .build()
        val image = (context.imageLoader.execute(request) as? SuccessResult)?.image ?: return@withContext null
        val software = image.toBitmap()
        software.copy(Bitmap.Config.HARDWARE, false) ?: software
    }

    private companion object {
        const val MAX_PARALLEL = 4
    }
}
