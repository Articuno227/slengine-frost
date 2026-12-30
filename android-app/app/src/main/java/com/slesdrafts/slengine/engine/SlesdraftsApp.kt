package com.slesdrafts.slengine.engine

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.Request
import java.net.ProtocolException

/**
 * iOS 89156ba `SlesdraftsApp`: every request to slesdrafts.com carries `x-sd-app: android-frost/<versionName>+<versionCode>`
 * so the website's server switch (Build 819–821, D1 `sd_schalter`) can pause the apps or single versions.
 * Frost observes the server's restrictions: 429 daily limit and 503 five-minute pause,
 * with no request retries around either condition.
 */
object SlesdraftsApp {
    const val PAUSE_MS = 5 * 60_000L

    @Volatile
    var tag: String = "android-frost/0+0"
        private set

    @Volatile
    var versionName: String = "0"
        private set

    @Volatile
    var versionCode: Long = 0L
        private set

    const val DAILY_LIMIT_MESSAGE = "429 · Daily limit reached. Contact the Frost maintainer."
    const val PAUSE_MESSAGE = "503 · Slesdrafts paused. Try again after 5 min."
    private val availability = ServerAvailability()
    val pausedUntilMs: Long get() = availability.pausedUntilMs
    val isPaused: Boolean get() = availability.isPaused
    val dailyLimitUntil = availability.dailyLimitUntil
    val pauseUntil = availability.pauseUntil
    val isRateLimited: Boolean get() = availability.isRateLimited
    val isBlocked: Boolean get() = isPaused || isRateLimited

    // ProtocolException is not a recoverable OkHttp transport failure.
    class PausedException : ProtocolException("Slengine pausiert")
    class RateLimitedException : ProtocolException(DAILY_LIMIT_MESSAGE)

    internal fun restoreDailyLimit(until: Long, save: (Long) -> Unit) =
        availability.restoreDailyLimit(until, save)

    internal fun restorePause(until: Long, save: (Long) -> Unit) =
        availability.restorePause(until, save)

    /** Called once at start (from `SlengineSessionStore.init`) with the installed versionName/versionCode. */
    fun setVersion(name: String?, code: Long) {
        versionName = name ?: "0"
        versionCode = code
        tag = appTag(name, code)
    }

    internal fun appTag(name: String?, code: Long): String {
        val safe = name.orEmpty().trim().replace(Regex("[^A-Za-z0-9.-]"), "-").ifEmpty { "0" }
        val version = if (safe.first() in '0'..'9') safe else "0-$safe"
        return "android-frost/$version+${code.coerceAtLeast(0L)}"
    }

    fun isSlesdraftsHost(host: String): Boolean {
        val normalized = host.trimEnd('.').lowercase(java.util.Locale.ROOT)
        return normalized == "slesdrafts.com" || normalized.endsWith(".slesdrafts.com")
    }

    /** Account, reference and recommendation requests contact the same host. Derive clients
     * from one base to share its TLS configuration and reusable connections. Each caller
     * preserves its original timeout and request headers; this is not an HTTP response cache. */
    private val baseClient by lazy {
        OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .addInterceptor(interceptor)
            .addNetworkInterceptor(wireInterceptor)
            .build()
    }

    internal fun clientBuilder(): OkHttpClient.Builder = baseClient.newBuilder()

    /** The header belongs only to the actual destination, including redirect exchanges. */
    internal fun requestForHost(req: Request): Request =
        if (isSlesdraftsHost(req.url.host)) {
            availability.requireAvailable()
            req.newBuilder().header("x-sd-app", tag).build()
        } else if (req.header("x-sd-app") != null) {
            req.newBuilder().removeHeader("x-sd-app").build()
        } else req

    private fun inspect(resp: Response): Response {
        if (isSlesdraftsHost(resp.request.url.host)) {
            try {
                availability.observe(resp.code, resp.header("Retry-After"), resp.header("Date"))
            } catch (e: ProtocolException) {
                resp.close()
                throw e
            }
        }
        return resp
    }

    /** Preflight blocks before any network work, including while the app is idle.
     * Also inspect a final response served by a cache. */
    val interceptor = Interceptor { chain ->
        inspect(chain.proceed(requestForHost(chain.request())))
    }

    /** OkHttp invokes application interceptors only once, but invokes network interceptors
     * for every exchange. Reject 429/503 before any automatic HTTP follow-up and mark
     * the shared state first, even though the application interceptor will see an exception. */
    internal val wireInterceptor = Interceptor { chain ->
        inspect(chain.proceed(requestForHost(chain.request())))
    }
}
