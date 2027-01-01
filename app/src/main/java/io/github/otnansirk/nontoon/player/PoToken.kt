package io.github.otnansirk.nontoon.player

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Playback tokens ("PO tokens"): the site's proof that a request comes from a real browser. Its newer streaming
 * protocol (SABR) needs one; the plain files we play today do not.
 *
 * How one is made (the same steps as PipePipe's LocalDomPoTokenProvider, GPL-3.0, written again for Nontoon):
 * 1. Read the site's home page: client context, visitor data and the anti-bot challenge.
 * 2. Run the challenge script in a hidden WebView that loads nothing from the network itself.
 * 3. Send its answer to the site's attestation service (jnn-pa.googleapis.com), which returns an integrity token.
 * 4. The WebView turns that into a minter; each token is minted for a video id (or the visitor data).
 *
 * Step 1 of the SABR work: only the hidden Diagnostics page uses it, to see how this runs across phones, tablets
 * and head units (time, memory, WebView version). Nothing is sent anywhere else and nothing runs on its own.
 */
object PoToken {

    data class Bootstrap(
        val visitorData: String,
        val clientVersion: String,
        val eventId: String,
        /** "content": a token per video id; "session": one token for the visitor data. */
        val binding: String,
        val program: String,
        val globalName: String,
        val interpreterJs: String?,
        val interpreterUrl: String?,
    )

    /** What the Diagnostics page shows (and copies for a bug report). */
    data class Report(
        val ok: Boolean,
        val stages: List<Pair<String, Long>>,
        val error: String?,
        val tokenBytes: Int,
        val binding: String?,
        val appRamBeforeMb: Int,
        val appRamAfterMb: Int,
        val systemFreeBeforeMb: Int,
        val systemFreeLowestMb: Int,
    )

    /** The device facts that decide whether the WebView route can work. */
    fun deviceInfo(context: Context): List<Pair<String, String>> {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val wv = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        return listOf(
            "Device" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "RAM" to "${mem.totalMem / MB} MB" + if (am.isLowRamDevice) " (low-RAM device)" else "",
            "Screen" to context.resources.configuration.let { "${it.screenWidthDp}x${it.screenHeightDp} dp, sw${it.smallestScreenWidthDp}" },
            "WebView" to (wv?.let { "${it.packageName} ${it.versionName}" } ?: "not available"),
        )
    }

    /** A WebView engine the system can load; without one the token route is not possible on this device. */
    fun hasWebView(): Boolean = runCatching { WebView.getCurrentWebViewPackage() != null }.getOrDefault(false)

    /** Makes one token from scratch and measures each step. Never throws. */
    suspend fun diagnose(context: Context, videoId: String = TEST_VIDEO_ID): Report {
        val app = context.applicationContext
        val am = app.getSystemService(ActivityManager::class.java)
        fun freeMb(): Int = (ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem / MB).toInt()
        fun appMb(): Int = Debug.getPss().toInt() / 1024
        val stages = ArrayList<Pair<String, Long>>()
        val ramBefore = appMb()
        val freeBefore = freeMb()
        var lowest = freeBefore
        var last = SystemClock.elapsedRealtime()
        fun mark(name: String) {
            val now = SystemClock.elapsedRealtime()
            stages += name to (now - last); last = now
            lowest = minOf(lowest, freeMb())
        }
        var session: Session? = null
        return try {
            // No working WebView (seen on some HU / TV images): stop before any request
            if (!hasWebView()) throw IllegalStateException(NO_WEBVIEW)
            val ua = userAgent(app)
            val boot = withContext(Dispatchers.IO) { fetchBootstrap(ua) }
            mark("Read site page")
            val cached = boot.interpreterJs == null && withContext(Dispatchers.IO) { cachedScript(app, boot.interpreterUrl!!) } != null
            val interpreter = boot.interpreterJs ?: withContext(Dispatchers.IO) { interpreterScript(app, boot.interpreterUrl!!, ua) }
            if (boot.interpreterJs == null) mark(if (cached) "Challenge script (cached)" else "Download challenge script")
            session = try { Session.open(app, ua) } catch (e: Throwable) {
                // The provider can still fail to load although a package is listed
                if ("WebView" in (e.message ?: "") && "provider" in (e.message ?: "")) throw IllegalStateException(NO_WEBVIEW)
                throw e
            }
            mark("Start WebView")
            val answer = session.runChallenge(boot, interpreter)
            mark("Run challenge")
            val integrity = withContext(Dispatchers.IO) { integrityToken(answer, ua) }.first
            mark("Attestation")
            session.createMinter(integrity)
            mark("Create minter")
            val token = session.mint(if (boot.binding == "session") boot.visitorData else videoId)
            mark("Mint token")
            Health.clear(app) // a manual test that passes lifts a pause
            Report(true, stages, null, token.size, boot.binding, ramBefore, appMb(), freeBefore, lowest)
        } catch (e: Throwable) {
            mark("Failed")
            Report(false, stages, (e.message ?: e.javaClass.simpleName).take(400), 0, null, ramBefore, appMb(), freeBefore, lowest)
        } finally {
            session?.close()
        }
    }

    /**
     * Remembers, per device, that making a token keeps failing (a WebView that can't run the check, a blocked
     * attestation...), so "Auto" stops trying the newer method for [PAUSE_MS] instead of paying the wait on every
     * video. Cleared by a later success, by a WebView update and by a passing Diagnostics test. Lack of internet
     * doesn't count. Stored in the app's own preferences only.
     */
    object Health {
        private const val PREFS = "po_token"
        private const val FAILURES_TO_PAUSE = 2
        const val PAUSE_MS = 24L * 60 * 60 * 1000

        class Status(val pausedUntil: Long, val reason: String)

        private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        private fun webViewVersion(): String =
            runCatching { WebView.getCurrentWebViewPackage()?.let { "${it.packageName} ${it.versionName}" } }.getOrNull() ?: ""

        /** Non-null while the newer method is paused on this device. */
        fun status(c: Context): Status? {
            val p = prefs(c)
            val until = p.getLong("paused_until", 0)
            if (until <= System.currentTimeMillis()) return null
            if (p.getString("webview", "") != webViewVersion()) { clear(c); return null } // updated: try again
            return Status(until, p.getString("reason", "").orEmpty())
        }

        fun paused(c: Context): Boolean = status(c) != null

        fun onSuccess(c: Context) {
            if (prefs(c).getInt("failures", 0) != 0 || prefs(c).contains("paused_until")) clear(c)
        }

        fun onFailure(c: Context, e: Throwable) {
            if (isNetwork(e)) return
            val p = prefs(c)
            val n = p.getInt("failures", 0) + 1
            val edit = p.edit().putInt("failures", n)
                .putString("reason", (e.message ?: e.javaClass.simpleName).take(200))
                .putString("webview", webViewVersion())
            if (n >= FAILURES_TO_PAUSE) edit.putLong("paused_until", System.currentTimeMillis() + PAUSE_MS)
            edit.apply()
        }

        fun clear(c: Context) = prefs(c).edit().clear().apply()

        private fun isNetwork(e: Throwable): Boolean {
            var t: Throwable? = e
            while (t != null) {
                if (t is java.net.UnknownHostException || t is java.net.ConnectException ||
                    t is java.net.NoRouteToHostException || t is javax.net.ssl.SSLException) return true
                t = t.cause
            }
            return false
        }
    }

    /** A token with the minter generation that made it (a rejected token retires its whole minter). */
    class Minted(val token: ByteArray, val generation: Long)

    /**
     * The token source for playback (the extractor's resolver and the SABR retry handler call it from background
     * threads). One minter is kept while its integrity token is valid; its WebView is closed after
     * [IDLE_CLOSE_MS] without use so a head unit does not keep it in memory.
     */
    object Provider {
        private class State(val boot: Bootstrap, val session: Session, val generation: Long, val expiresAt: Long, val sessionToken: ByteArray?)

        private lateinit var app: Context
        private val lock = Any()
        @Volatile private var state: State? = null
        private var generations = 0L
        private val minted = object : LinkedHashMap<String, Long>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > 64
        }
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        private val idleClose = Runnable { synchronized(lock) { state?.session?.close(); state = null } }

        /** The newer method is usable on this device right now (a WebView, and tokens haven't kept failing). */
        fun available(): Boolean = hasWebView() && (!::app.isInitialized || !Health.paused(app))

        fun init(context: Context) {
            app = context.applicationContext
            org.schabi.newpipe.extractor.NewPipe.setYoutubePoTokenResolver { id -> playerPoToken(id) }
        }

        /** What the extractor sends with an mweb (SABR) player request. */
        fun playerPoToken(videoId: String): org.schabi.newpipe.extractor.services.youtube.YoutubePoTokenResult {
            val st = state()
            val token = mint(st, videoId)
            return org.schabi.newpipe.extractor.services.youtube.YoutubePoTokenResult(
                st.boot.visitorData, st.boot.clientVersion, Base64.getUrlEncoder().withoutPadding().encodeToString(token)
            )
        }

        fun mintPlayerPoToken(videoId: String): Minted { val st = state(); return Minted(mint(st, videoId), st.generation) }

        fun generationOf(token: ByteArray): Long? = synchronized(minted) { minted[key(token)] }

        /** Drops the minter if it is still the one of [generation]; the next call makes a new one. */
        fun invalidate(generation: Long) = synchronized(lock) {
            val st = state ?: return@synchronized
            if (st.generation == generation) { st.session.close(); state = null }
        }

        /** Forgets the current minter (e.g. the site still asked for a bot check); the next call makes a new one. */
        fun reset() = synchronized(lock) { state?.session?.close(); state = null }

        private fun key(t: ByteArray) = Base64.getEncoder().encodeToString(t)

        private fun mint(st: State, videoId: String): ByteArray {
            val t = st.sessionToken?.clone() ?: kotlinx.coroutines.runBlocking { st.session.mint(videoId) }
            synchronized(minted) { minted[key(t)] = st.generation }
            return t
        }

        private fun state(): State = synchronized(lock) {
            check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { "Playback token asked on the main thread" }
            if (!hasWebView()) throw IllegalStateException(NO_WEBVIEW)
            main.removeCallbacks(idleClose); main.postDelayed(idleClose, IDLE_CLOSE_MS)
            state?.takeIf { System.currentTimeMillis() < it.expiresAt - 60_000 }?.let { return it }
            state?.session?.close(); state = null
            runCatching { kotlinx.coroutines.runBlocking {
                val ua = userAgent(app)
                val boot = fetchBootstrap(ua)
                val interpreter = boot.interpreterJs ?: interpreterScript(app, boot.interpreterUrl!!, ua)
                val session = Session.open(app, ua)
                try {
                    val answer = session.runChallenge(boot, interpreter)
                    val (integrity, ttl) = integrityToken(answer, ua)
                    session.createMinter(integrity)
                    val sessionToken = if (boot.binding == "session") session.mint(boot.visitorData) else null
                    State(boot, session, ++generations, System.currentTimeMillis() + ttl * 1000, sessionToken)
                } catch (e: Throwable) { session.close(); throw e }
            } }.onSuccess { Health.onSuccess(app) }.onFailure { Health.onFailure(app, it) }.getOrThrow().also { state = it }
        }
    }

    fun reportText(context: Context, r: Report?): String = buildString {
        appendLine("Nontoon ${io.github.otnansirk.nontoon.BuildConfig.VERSION_NAME} diagnostics")
        deviceInfo(context).forEach { (k, v) -> appendLine("$k: $v") }
        appendLine("Newer method: " + (Health.status(context)?.let { "paused (${it.reason})" } ?: "available"))
        if (r == null) return@buildString
        appendLine("Playback token: ${if (r.ok) "OK (${r.tokenBytes} bytes, ${r.binding} binding)" else "FAILED"}")
        r.error?.let { appendLine("Error: $it") }
        r.stages.forEach { (k, ms) -> appendLine("  $k: $ms ms") }
        appendLine("  Total: ${r.stages.sumOf { it.second }} ms")
        appendLine("App memory: ${r.appRamBeforeMb} → ${r.appRamAfterMb} MB")
        appendLine("System free memory: ${r.systemFreeBeforeMb} MB, lowest ${r.systemFreeLowestMb} MB")
    }

    // ---- network (the site and its attestation service only) ----

    private val http = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()

    /**
     * The challenge interpreter script (~100 KB). Its URL changes with its content, so a copy saved under that URL
     * stays valid: one file kept in the app's cache, replaced when the site moves to a new script.
     */
    private fun interpreterScript(context: Context, url: String, ua: String): String {
        cachedScript(context, url)?.let { return it }
        val js = get(url, ua)
        runCatching {
            val dir = scriptDir(context)
            dir.listFiles()?.forEach { it.delete() }
            java.io.File(dir, scriptName(url)).writeText(js)
        }
        return js
    }

    private fun cachedScript(context: Context, url: String): String? =
        runCatching { java.io.File(scriptDir(context), scriptName(url)).takeIf { it.length() > 0 }?.readText() }.getOrNull()

    private fun scriptDir(context: Context) = java.io.File(context.cacheDir, "po-token-script").apply { mkdirs() }

    private fun scriptName(url: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32) + ".js"

    private fun get(url: String, ua: String, cookie: String? = null): String {
        val req = Request.Builder().url(url).header("User-Agent", ua).header("Accept-Language", "en-US")
            .apply { cookie?.let { header("Cookie", it) } }.build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code} for ${url.substringBefore('?')}")
            return r.body.string()
        }
    }

    /** The desktop home page carries the web client's context and the first challenge. */
    fun fetchBootstrap(ua: String): Bootstrap = parseBootstrap(get(HOME, ua, HOME_COOKIE))

    private fun integrityToken(botguardResponse: String, ua: String): Pair<ByteArray, Long> {
        val body = JSONArray().put(REQUEST_KEY).put(botguardResponse).toString()
            .toRequestBody("application/json+protobuf".toMediaType())
        val req = Request.Builder().url(GENERATE_IT).post(body)
            .header("User-Agent", ua).header("Accept", "application/json")
            .header("x-goog-api-key", ATTESTATION_KEY).header("x-user-agent", "grpc-web-javascript/0.1")
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("Attestation HTTP ${r.code}")
            val a = JSONArray(r.body.string())
            return base64(a.getString(0)) to a.optLong(1, 3600L)
        }
    }

    // ---- page parsing (pure, unit tested) ----

    fun parseBootstrap(html: String): Bootstrap {
        val configs = objectCalls(html, "ytcfg.set").mapNotNull { (at, arg) -> runCatching { at to JSONObject(arg) }.getOrNull() }
        val (challengeAt, challenge) = objectCalls(html, "window.ytAtN").firstNotNullOfOrNull { (at, arg) ->
            challengeOf(arg)?.let { at to it }
        } ?: throw IllegalStateException("The site page has no anti-bot challenge")
        val before = configs.filter { it.first < challengeAt }.map { it.second }
        val client = before.lastOrNull { it.has("INNERTUBE_CONTEXT") } ?: throw IllegalStateException("No client context")
        fun str(o: JSONObject?, k: String) = o?.optString(k)?.takeIf { it.isNotEmpty() }
        val eventId = before.mapNotNull { str(it, "EVENT_ID") }.lastOrNull() ?: throw IllegalStateException("No EVENT_ID")
        val visitor = (str(client, "EOM_VISITOR_DATA") ?: str(client, "VISITOR_DATA"))?.replace("%3D", "=", ignoreCase = true)
            ?: throw IllegalStateException("No visitor data")
        val ctx = client.getJSONObject("INNERTUBE_CONTEXT").getJSONObject("client")
        if (ctx.optString("clientName") != "WEB") throw IllegalStateException("Unexpected client ${ctx.optString("clientName")}")
        val version = str(ctx, "clientVersion") ?: throw IllegalStateException("No client version")
        val watch = client.optJSONObject("WEB_PLAYER_CONTEXT_CONFIGS")?.optJSONObject("WEB_PLAYER_CONTEXT_CONFIG_ID_KEVLAR_WATCH")
        val flags = watch?.optString("serializedExperimentFlags").orEmpty().split('&')
            .associate { p -> p.substringBefore('=') to (if ('=' in p) p.substringAfter('=') else "true") }
        val binding = when {
            flags["html5_generate_content_po_token"] == "true" -> "content"
            flags["html5_generate_session_po_token"] == "true" -> "session"
            watch == null -> "content"
            else -> throw IllegalStateException("The site page asks for no token")
        }
        return Bootstrap(visitor, version, eventId, binding, challenge.program, challenge.globalName, challenge.js, challenge.url)
    }

    private class Challenge(val program: String, val globalName: String, val js: String?, val url: String?)

    private fun challengeOf(arg: String): Challenge? {
        val m = Regex("['\"]R['\"]\\s*:\\s*(['\"])").find(arg) ?: return null
        val raw = runCatching { jsString(arg, m.range.last + 1, m.groupValues[1][0]) }.getOrNull() ?: return null
        val bg = runCatching { JSONObject(raw).getJSONObject("bgChallenge") }.getOrNull() ?: return null
        val js = bg.optJSONObject("interpreterJavascript")?.optString("privateDoNotAccessOrElseSafeScriptWrappedValue")?.takeIf { it.isNotEmpty() }
        val url = bg.optJSONObject("interpreterUrl")?.optString("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue")
            ?.takeIf { it.isNotEmpty() }?.let { if (it.startsWith("//")) "https:$it" else it }
        val program = bg.optString("program").takeIf { it.isNotEmpty() } ?: return null
        val name = bg.optString("globalName").takeIf { it.isNotEmpty() } ?: return null
        if (js == null && url == null) return null
        return Challenge(program, name, js, url)
    }

    /** `callee({...})` calls in a page: where each starts and its object literal. */
    private fun objectCalls(src: String, callee: String): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        var from = 0
        while (true) {
            val at = src.indexOf(callee, from).takeIf { it >= 0 } ?: return out
            var i = at + callee.length
            while (i < src.length && src[i].isWhitespace()) i++
            if (i >= src.length || src[i] != '(') { from = at + callee.length; continue }
            i++
            while (i < src.length && src[i].isWhitespace()) i++
            if (i >= src.length || src[i] != '{') { from = at + callee.length; continue }
            val end = objectEnd(src, i)
            if (end < 0) { from = i + 1; continue }
            out += at to src.substring(i, end + 1)
            from = end + 1
        }
    }

    private fun objectEnd(s: String, start: Int): Int {
        var depth = 0; var quote = 0.toChar(); var esc = false
        for (i in start until s.length) {
            val c = s[i]
            if (quote != 0.toChar()) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == quote) quote = 0.toChar()
                continue
            }
            when (c) {
                '\'', '"' -> quote = c
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
        }
        return -1
    }

    private fun jsString(s: String, start: Int, quote: Char): String {
        val sb = StringBuilder(); var i = start
        while (i < s.length) {
            val c = s[i++]
            if (c == quote) return sb.toString()
            if (c != '\\') { sb.append(c); continue }
            require(i < s.length)
            when (val e = s[i++]) {
                'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                'r' -> sb.append('\r'); 't' -> sb.append('\t'); 'v' -> sb.append('\u000B')
                'x' -> { sb.append(s.substring(i, i + 2).toInt(16).toChar()); i += 2 }
                'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                '\n' -> Unit
                '\r' -> if (i < s.length && s[i] == '\n') i++
                else -> sb.append(e)
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun base64(s: String): ByteArray =
        Base64.getDecoder().decode(s.replace('-', '+').replace('_', '/').replace('.', '='))

    private fun u8(bytes: ByteArray) = "new Uint8Array([" + bytes.joinToString(",") { (it.toInt() and 0xFF).toString() } + "])"

    private fun js(s: String) = JSONObject.quote(s)

    /**
     * The WebView's own user agent without the "wv" mark and always "Mobile": the challenge checks the browser
     * matches the engine, and an old desktop Chrome (TV boxes, tablets, HUs report no "Mobile") gets a page
     * without the challenge (same fix as PipePipe).
     */
    fun userAgent(context: Context): String {
        val ua = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull() ?: FALLBACK_UA
        val v = ua.replace("; wv", "")
        if (" Mobile " in v || " Mobile/" in v) return v
        val at = v.lastIndexOf(" Safari/").takeIf { it >= 0 } ?: return v
        return v.substring(0, at) + " Mobile" + v.substring(at)
    }

    // ---- the hidden WebView ----

    private class Session private constructor(private val web: WebView) {
        private val botguard = CompletableDeferred<String>()
        private val minter = CompletableDeferred<Unit>()
        private val tokens = ConcurrentHashMap<String, CompletableDeferred<ByteArray>>()
        private val ready = CompletableDeferred<Unit>()
        @Volatile private var failure: String? = null

        @Suppress("unused")
        inner class Bridge {
            @JavascriptInterface fun onReady() { ready.complete(Unit) }
            @JavascriptInterface fun onBotGuard(response: String) { botguard.complete(response) }
            @JavascriptInterface fun onMinterReady() { minter.complete(Unit) }
            @JavascriptInterface fun onToken(id: String, csv: String) {
                tokens.remove(id)?.complete(csv.split(',').filter { it.isNotEmpty() }.map { it.toInt().toByte() }.toByteArray())
            }
            @JavascriptInterface fun onTokenError(id: String, error: String) { tokens.remove(id)?.completeExceptionally(IllegalStateException(error.lineSequence().first())) }
            @JavascriptInterface fun onError(error: String) {
                failure = error.lineSequence().first()
                val e = IllegalStateException(failure)
                ready.completeExceptionally(e); botguard.completeExceptionally(e); minter.completeExceptionally(e)
            }
        }

        private suspend fun eval(script: String) = withContext(Dispatchers.Main) { web.evaluateJavascript(script, null) }

        suspend fun runChallenge(b: Bootstrap, interpreter: String): String {
            eval(SCRIPT ?: throw IllegalStateException("Token script missing"))
            val data = JSONObject()
                .put("interpreterJavascript", JSONObject().put("privateDoNotAccessOrElseSafeScriptWrappedValue", interpreter))
                .put("program", b.program).put("globalName", b.globalName)
            eval("nontoonRunBotGuard(${js(b.eventId)}, $data);")
            return withTimeout(STEP_TIMEOUT_MS) { botguard.await() }
        }

        suspend fun createMinter(integrity: ByteArray) {
            eval("nontoonCreateMinter(${u8(integrity)});")
            withTimeout(STEP_TIMEOUT_MS) { minter.await() }
        }

        suspend fun mint(identifier: String): ByteArray {
            val d = CompletableDeferred<ByteArray>().also { tokens[identifier] = it }
            eval("nontoonMint(${js(identifier)}, ${u8(identifier.toByteArray())});")
            return withTimeout(STEP_TIMEOUT_MS) { d.await() }.also { if (it.isEmpty()) throw IllegalStateException("Empty token") }
        }

        fun close() {
            web.post { runCatching { web.stopLoading(); web.removeJavascriptInterface(BRIDGE); web.destroy() } }
        }

        companion object {
            @Volatile var SCRIPT: String? = null

            @SuppressLint("SetJavaScriptEnabled")
            suspend fun open(context: Context, ua: String): Session {
                if (SCRIPT == null) SCRIPT = withContext(Dispatchers.IO) {
                    context.assets.open("po_token.js").bufferedReader().use { it.readText() }
                }
                val s = withContext(Dispatchers.Main) {
                    val web = WebView(context)
                    web.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        userAgentString = ua
                        blockNetworkLoads = true // the page fetches nothing; the app does the requests
                        safeBrowsingEnabled = false
                    }
                    Session(web).also { s ->
                        web.addJavascriptInterface(s.Bridge(), BRIDGE)
                        web.loadDataWithBaseURL(
                            "https://www.youtube.com/",
                            "<!doctype html><html><head><script>$BRIDGE.onReady();</script></head><body></body></html>",
                            "text/html", "UTF-8", null
                        )
                    }
                }
                try {
                    withTimeout(STEP_TIMEOUT_MS) { s.ready.await() }
                } catch (e: Throwable) {
                    s.close(); throw IllegalStateException("WebView did not start: ${e.message}")
                }
                return s
            }
        }
    }

    const val NO_WEBVIEW = "No working Android System WebView on this device"
    private const val MB = 1024L * 1024L
    private const val IDLE_CLOSE_MS = 10 * 60_000L
    private const val BRIDGE = "NontoonPoToken"
    private const val STEP_TIMEOUT_MS = 20_000L
    private const val TEST_VIDEO_ID = "aqz-KE-bpKQ"
    private const val HOME = "https://www.youtube.com/?app=desktop&persist_app=1"
    private const val HOME_COOKIE = "PREF=hl=en&gl=US&app=desktop"
    private const val GENERATE_IT = "https://jnn-pa.googleapis.com/\$rpc/google.internal.waa.v1.Waa/GenerateIT"
    /** Public values from the site's own web player (not secrets), as used by PipePipe. */
    private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
    private const val ATTESTATION_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
    private const val FALLBACK_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
}
