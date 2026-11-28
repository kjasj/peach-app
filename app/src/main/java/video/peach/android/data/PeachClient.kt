package video.peach.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class PeachError(val status: Int, message: String, val fields: JSONObject? = null) : IOException(message)

class SessionCookies(private val id: String, private val base: HttpUrl, private val secrets: SessionStorage) : CookieJar {
    private var cookies = mutableListOf<Cookie>()
    private var restored = false

    @Synchronized override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (url.scheme != base.scheme || url.host != base.host || url.port != base.port) return emptyList()
        if (!restored) {
            val saved = runCatching { JSONArray(secrets.read("cookies:$id")) }.getOrElse { JSONArray() }
            cookies = (0 until saved.length()).mapNotNull { Cookie.parse(url, saved.getString(it)) }.toMutableList()
            restored = true
        }
        return cookies.filter { it.matches(url) && it.expiresAt > System.currentTimeMillis() }
    }

    @Synchronized override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (url.scheme != base.scheme || url.host != base.host || url.port != base.port) return
        loadForRequest(url)
        for (cookie in cookies) {
            this.cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis()) this.cookies.add(cookie)
        }
        secrets.write("cookies:$id", JSONArray(this.cookies.map { it.toString() }).toString())
    }

    @Synchronized fun clear() {
        cookies.clear()
        restored = true
        secrets.write("cookies:$id", "")
    }
}

class PeachClient(val profile: ServerProfile, secrets: SessionStorage) {
    val base: HttpUrl = normalizeAddress(profile.url).toHttpUrl()
    private val cookies = SessionCookies(profile.id, base, secrets)
    private val http: OkHttpClient
    val readHttp: OkHttpClient
    val mediaHttp: OkHttpClient

    init {
        val builder = OkHttpClient.Builder().cookieJar(cookies).retryOnConnectionFailure(false)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                // Cookie、Origin 仅用于当前服务器，媒体重定向不能携带服务器凭据。
                val same = request.url.host == base.host && request.url.port == base.port && request.url.scheme == base.scheme
                val adjusted = request.newBuilder()
                if (request.header("Accept") == null && request.header("Range") == null && !request.url.encodedPath.contains("stream")) {
                    adjusted.header("Accept", "application/json")
                }
                if (same && request.method !in listOf("GET", "HEAD")) adjusted.header("Origin", origin(base))
                chain.proceed(adjusted.build())
            }
        if (profile.caPem.isNotBlank()) {
            val certificates = CertificateFactory.getInstance("X.509").generateCertificates(profile.caPem.byteInputStream())
            require(certificates.isNotEmpty()) { "证书文件不包含有效的 X.509 CA" }
            val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) }
            certificates.forEachIndexed { index, certificate -> store.setCertificateEntry("server-ca-$index", certificate) }
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
            val manager = factory.trustManagers.filterIsInstance<X509TrustManager>().single()
            val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
            builder.sslSocketFactory(ssl.socketFactory, manager)
        }
        http = builder.build()
        readHttp = http.newBuilder()
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 12 })
            .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build()
        mediaHttp = readHttp.newBuilder()
            .dispatcher(Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 16 })
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun resolve(path: String): String {
        val resolved = base.resolve(path) ?: throw IllegalArgumentException("无效的资源地址")
        require(resolved.scheme == base.scheme && resolved.host == base.host && resolved.port == base.port) { "服务器返回了不受信任的资源地址" }
        return resolved.toString()
    }

    suspend fun get(path: String, query: Map<String, String> = emptyMap()): JSONObject {
        val url = resolve(path).toHttpUrl().newBuilder()
            .apply { query.forEach { (key, value) -> if (value.isNotBlank()) addQueryParameter(key, value) } }
            .build()
        val (code, bodyText) = readHttp.executeCancellable(Request.Builder().url(url).get().build())
        return withContext(Dispatchers.Default) { decodeText(code, bodyText) }
    }

    suspend fun post(path: String, body: JSONObject = JSONObject()): JSONObject {
        val request = Request.Builder()
            .url(resolve(path))
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val (code, bodyText) = http.executeCancellable(request)
        val result = withContext(Dispatchers.Default) { decodeText(code, bodyText) }
        if (result.has("error") && !result.isNull("error") && result.optString("error").isNotBlank()) {
            throw PeachError(400, result.optString("error"), result.optJSONObject("errors"))
        }
        return result
    }

    suspend fun login(password: String, days: Int = 30): JSONObject {
        val request = Request.Builder()
            .url(resolve(ApiRoutes.LOGIN))
            .post(FormBody.Builder().add("token", password).add("days", days.toString()).add("next", "/").build())
            .build()
        val (code, _) = http.newBuilder().followRedirects(false).build().executeCancellable(request)
        if (code != 303 && code != 200) {
            throw PeachError(code, if (code == 401) "访问口令不正确" else "登录失败（$code）")
        }
        return get(ApiRoutes.LIBRARIES)
    }

    suspend fun importHistory(name: String, bytes: ByteArray): JSONObject {
        val request = Request.Builder()
            .url(resolve(ApiRoutes.TASTE_IMPORT))
            .post(bytes.toRequestBody("application/octet-stream".toMediaType()))
            .header("X-Peach-Filename", urlEncodeComponent(name))
            .build()
        val (code, bodyText) = http.executeCancellable(request)
        return withContext(Dispatchers.Default) { decodeText(code, bodyText) }
    }

    suspend fun convertSubtitle(name: String, bytes: ByteArray): String {
        val url = base.resolve(ApiRoutes.SUBTITLES_CONVERT)!!
            .newBuilder()
            .addQueryParameter("name", name)
            .build()
        val request = Request.Builder()
            .url(url)
            .post(bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val (code, bodyText) = http.executeCancellable(request)
        if (code !in 200..299) throw PeachError(code, "字幕转换失败")
        return bodyText
    }

    suspend fun requestExternalPlaybackUrl(assetId: String): String {
        val ticket = post("${ApiRoutes.EXTERNAL_PLAYBACK}?id=${urlEncodeComponent(assetId)}")
        return resolve(ticket.getString("url"))
    }

    suspend fun cancelStreamSession(session: String) {
        if (session.isNotBlank()) {
            post("${ApiRoutes.STREAM_CANCEL}?session=${urlEncodeComponent(session)}")
        }
    }

    fun logout() {
        cookies.clear()
    }

    private suspend fun OkHttpClient.executeCancellable(request: Request): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                val call = newCall(request)
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use { res ->
                                val bodyText = res.body?.string().orEmpty()
                                if (cont.isActive) cont.resume(res.code to bodyText)
                            }
                        } catch (t: Throwable) {
                            if (cont.isActive) cont.resumeWithException(t)
                        }
                    }
                })
            }
        }

    companion object {
        fun normalizeAddress(raw: String): String {
            require(raw.trim().startsWith("http://") || raw.trim().startsWith("https://")) { "请输入以 http:// 或 https:// 开头的 Peach 地址" }
            val url = raw.trim().toHttpUrl()
            require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) { "请输入不含口令和查询参数的服务器地址" }
            require(url.encodedPath == "/") { "请使用 Peach 服务的根地址" }
            return url.toString()
        }

        fun origin(base: HttpUrl) = base.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')

        fun decodeText(status: Int, text: String): JSONObject {
            val value = runCatching { JSONObject(text) }.getOrNull()
            if (status !in 200..299) {
                val reason = listOf("message", "detail", "error").mapNotNull { value?.opt(it) as? String }.firstOrNull { it.isNotBlank() }
                val fallback = when (status) {
                    401 -> "登录已过期，请重新连接服务器"
                    403 -> "服务器限制此操作，请在运行 Peach 的电脑上完成"
                    409 -> "数据已变化或服务器处于只读状态，请刷新后重试"
                    429 -> "请求较频繁，请稍后重试"
                    503 -> "媒体来源离线或服务暂不可用"
                    else -> "请求失败（$status）"
                }
                throw PeachError(status, reason?.let(MediaErrors::reason) ?: fallback, value?.optJSONObject("errors"))
            }
            return value ?: if (text.trim().startsWith("[")) JSONObject().put("items", JSONArray(text)) else throw PeachError(status, "服务器返回了非 JSON 内容，请检查地址与登录状态")
        }
    }
}
