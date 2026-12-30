package io.github.otnansirk.nontoon.data

import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.CancellableCall
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.downloader.StreamingResponse
import org.schabi.newpipe.extractor.exceptions.AntiBotException
import org.schabi.newpipe.extractor.localization.Localization
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The HTTP layer the extractor needs, on OkHttp. Plain JVM code (no Android imports) so unit tests can use it.
 * Lean on purpose: no login cookies, no other services, no response cache.
 */
class OkHttpDownloader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) : Downloader() {

    override fun execute(request: Request): Response {
        client(request).newCall(build(request)).execute().use { resp ->
            checkBlocked(resp, request.url())
            val raw = resp.body.bytes()
            return Response(
                resp.code, resp.message, resp.headers.toMultimap(),
                String(raw, Charsets.UTF_8), raw, resp.request.url.toString()
            )
        }
    }

    override fun executeAsync(request: Request, callback: AsyncCallback): CancellableCall {
        val call = client(request).newCall(build(request))
        val cancellable = CancellableCall(call)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                try { callback.onError(e) } finally { cancellable.setFinished() }
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                try {
                    response.use { resp ->
                        checkBlocked(resp, request.url())
                        val raw = resp.body.bytes()
                        callback.onSuccess(
                            Response(
                                resp.code, resp.message, resp.headers.toMultimap(),
                                String(raw, Charsets.UTF_8), raw, resp.request.url.toString()
                            )
                        )
                    }
                } catch (e: Exception) {
                    callback.onError(e)
                } finally {
                    cancellable.setFinished()
                }
            }
        })
        return cancellable
    }

    // Streaming (SABR media batches can be large): hand the body stream over instead of buffering it.
    override fun getStreaming(
        url: String, headers: MutableMap<String, MutableList<String>>?, localization: Localization?
    ): StreamingResponse = stream(Request.newBuilder().get(url).headers(headers).localization(localization).build(), client)

    override fun getStreaming(
        url: String, headers: MutableMap<String, MutableList<String>>?, localization: Localization?, timeoutMs: Long
    ): StreamingResponse {
        val t = timeoutMs.coerceAtLeast(1)
        val bounded = client.newBuilder()
            .callTimeout(t, TimeUnit.MILLISECONDS)
            .connectTimeout(t, TimeUnit.MILLISECONDS)
            .readTimeout(t, TimeUnit.MILLISECONDS)
            .build()
        return stream(Request.newBuilder().get(url).headers(headers).localization(localization).build(), bounded)
    }

    override fun postStreaming(
        url: String, headers: MutableMap<String, MutableList<String>>?, dataToSend: ByteArray?, localization: Localization?
    ): StreamingResponse =
        stream(Request.newBuilder().post(url, dataToSend).headers(headers).localization(localization).build(), client)

    private fun stream(request: Request, http: OkHttpClient): StreamingResponse {
        val resp = http.newCall(build(request)).execute()
        try {
            checkBlocked(resp, request.url())
        } catch (e: AntiBotException) {
            resp.close()
            throw e
        }
        return StreamingResponse(resp.code, resp.headers.toMultimap(), resp.body.byteStream())
    }

    private fun client(request: Request): OkHttpClient =
        if (request.followRedirects()) client
        else client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    private fun build(request: Request): okhttp3.Request {
        val body = request.dataToSend()?.toRequestBody()
            ?: if (request.httpMethod() == "POST") ByteArray(0).toRequestBody() else null
        val builder = okhttp3.Request.Builder().method(request.httpMethod(), body).url(request.url())
        var hasUserAgent = false
        request.headers().forEach { (name, values) ->
            if (name.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        if (!hasUserAgent) builder.header("User-Agent", USER_AGENT)
        return builder.build()
    }

    private fun checkBlocked(resp: okhttp3.Response, url: String) {
        if (resp.code == 429) throw AntiBotException(-1, "Rate limited (HTTP 429)", url, null)
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
    }
}
