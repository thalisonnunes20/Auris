package com.thalison.auris.youtube

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.security.MessageDigest

class OkHttpNewPipeDownloader(
    private val client: OkHttpClient,
    private val cookieHeaderProvider: () -> String = { "" },
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> dataToSend.toRequestBody(null)
            httpMethod.equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody(
                "application/octet-stream".toMediaTypeOrNull()
            )
            else -> null
        }

        val okRequest = okhttp3.Request.Builder()
            .method(httpMethod, requestBody)
            .url(url)
            .header("User-Agent", USER_AGENT)
            .apply {
                headers.forEach { (headerName, headerValues) ->
                    removeHeader(headerName)
                    headerValues.forEach { value ->
                        addHeader(headerName, value)
                    }
                }
                val lowerUrl = url.lowercase()
                val reqUa = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                    ?.value?.firstOrNull().orEmpty().lowercase()
                val isMobileAppClient = reqUa.contains("com.google.android.youtube") ||
                    reqUa.contains("com.google.ios.youtube")
                if (useAuthCookies.get() == true &&
                    !isMobileAppClient &&
                    (lowerUrl.contains("youtube.com") || lowerUrl.contains("googlevideo.com") || lowerUrl.contains("youtu.be"))
                ) {
                    val cookie = cookieHeaderProvider().trim()
                    if (cookie.isNotEmpty()) {
                        header("Cookie", cookie)
                        if (lowerUrl.contains("youtube.com")) {
                            buildSapisidHashAuth(cookie)?.let { auth ->
                                header("Authorization", auth)
                                header("Origin", "https://www.youtube.com")
                                header("X-Origin", "https://www.youtube.com")
                            }
                        }
                    }
                }
            }
            .build()

        client.newCall(okRequest).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val bodyString = response.body?.string()
            val latestUrl = response.request.url.toString()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                bodyString,
                latestUrl,
            )
        }
    }

    private fun buildSapisidHashAuth(cookieHeader: String): String? {
        val pairs = cookieHeader.split(";").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
        }.toMap()
        val sapisid = pairs["SAPISID"]
            ?: pairs["__Secure-3PAPISID"]
            ?: pairs["__Secure-1PAPISID"]
            ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val input = "$ts $sapisid https://www.youtube.com"
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    companion object {
        private val useAuthCookies = ThreadLocal.withInitial { false }

        fun <T> withAuthCookies(enabled: Boolean, block: () -> T): T {
            val prev = useAuthCookies.get() ?: false
            useAuthCookies.set(enabled)
            return try {
                block()
            } finally {
                useAuthCookies.set(prev)
            }
        }

        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
