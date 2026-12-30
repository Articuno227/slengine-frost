package com.slesdrafts.slengine.service

import android.content.Context
import coil.ImageLoader
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.slesdrafts.slengine.model.BrawlerCatalog
import okhttp3.Interceptor
import com.slesdrafts.slengine.engine.SlesdraftsApp
import okhttp3.Response

/**
 * Pictures of the brawlers are asked for once and then lie on the phone for two weeks. The servers say "one day": after
 * that every portrait waited for an answer from the network, in the middle of a draft, although nothing had changed.
 */
internal object PictureStore {
    private const val KEEP_S = 14 * 24 * 3600
    private const val KEEP_MS = KEEP_S * 1000L

    /** What the server sends about keeping a picture. A page instead of a picture (a file that is not there yet) is never kept. */
    fun cacheControl(type: String?, from: String?): String? = when {
        type == null -> from
        type.startsWith("image/") -> "public, max-age=$KEEP_S"
        else -> "no-store"
    }

    private val age = Interceptor { chain ->
        val answer: Response = chain.proceed(chain.request())
        val rule = cacheControl(answer.header("Content-Type"), answer.header("Cache-Control"))
        if (!answer.isSuccessful || rule == null) answer
        else answer.newBuilder().header("Cache-Control", rule).removeHeader("Pragma").removeHeader("Expires").removeHeader("Age").build()
    }

    fun loader(context: Context): ImageLoader =
        ImageLoader.Builder(context).okHttpClient { SlesdraftsApp.clientBuilder().addNetworkInterceptor(age).build() }.build()

    /** Once every ten days: all portraits, so that none is missing when it is suggested. About 1 MB. */
    fun fill(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("slengine_live", Context.MODE_PRIVATE)
        if (nowMs - prefs.getLong("portraits_at", 0L) in 0 until KEEP_MS * 5 / 7) return
        val urls = BrawlerCatalog.all.mapNotNull { BrawlerCatalog.portraitUrl(it.key) }.distinct()
        var open = urls.size
        var missing = 0
        fun done(ok: Boolean) {
            if (!ok) missing++
            if (--open == 0 && missing <= 3) prefs.edit().putLong("portraits_at", nowMs).apply()
        }
        for (url in urls) app.imageLoader.enqueue(
            ImageRequest.Builder(app).data(url).size(32).allowHardware(false).memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.WRITE_ONLY)
                .target(onSuccess = { done(true) }, onError = { done(false) }).build()
        )
    }
}
