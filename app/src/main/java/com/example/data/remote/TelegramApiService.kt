package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

@JsonClass(generateAdapter = true)
data class TgResponse<T>(
    @Json(name = "ok") val ok: Boolean = false,
    @Json(name = "result") val result: T? = null,
    @Json(name = "description") val description: String? = null
)

@JsonClass(generateAdapter = true)
data class TgBotUser(
    @Json(name = "id") val id: Long = 0,
    @Json(name = "username") val username: String? = null,
    @Json(name = "first_name") val firstName: String? = null
)

@JsonClass(generateAdapter = true)
data class TgChat(
    @Json(name = "id") val id: Long = 0,
    @Json(name = "title") val title: String? = null,
    @Json(name = "username") val username: String? = null,
    @Json(name = "first_name") val firstName: String? = null
)

@JsonClass(generateAdapter = true)
data class TgDocument(
    @Json(name = "file_id") val fileId: String = "",
    @Json(name = "file_name") val fileName: String? = null,
    @Json(name = "mime_type") val mimeType: String? = null,
    @Json(name = "file_size") val fileSize: Long = 0L
)

@JsonClass(generateAdapter = true)
data class TgPhotoSize(
    @Json(name = "file_id") val fileId: String = "",
    @Json(name = "width") val width: Int = 0,
    @Json(name = "height") val height: Int = 0,
    @Json(name = "file_size") val fileSize: Long = 0L
)

@JsonClass(generateAdapter = true)
data class TgFileResult(
    @Json(name = "file_id") val fileId: String = "",
    @Json(name = "file_path") val filePath: String? = null,
    @Json(name = "file_size") val fileSize: Long = 0L
)

@JsonClass(generateAdapter = true)
data class TgMessage(
    @Json(name = "message_id") val messageId: Long = 0,
    @Json(name = "date") val date: Long = 0,
    @Json(name = "chat") val chat: TgChat? = null,
    @Json(name = "text") val text: String? = null,
    @Json(name = "caption") val caption: String? = null,
    @Json(name = "document") val document: TgDocument? = null,
    @Json(name = "photo") val photo: List<TgPhotoSize>? = null
) {
    fun bestPhotoUnder(maxBytes: Long = TelegramClient.MAX_ATTACHMENT_BYTES): TgPhotoSize? =
        photo.orEmpty()
            .filter { it.fileId.isNotBlank() && (it.fileSize <= 0L || it.fileSize <= maxBytes) }
            .maxByOrNull { it.width * it.height }
}

@JsonClass(generateAdapter = true)
data class TgUpdate(
    @Json(name = "update_id") val updateId: Long = 0,
    @Json(name = "message") val message: TgMessage? = null,
    @Json(name = "channel_post") val channelPost: TgMessage? = null,
    @Json(name = "edited_message") val editedMessage: TgMessage? = null,
    @Json(name = "edited_channel_post") val editedChannelPost: TgMessage? = null
) {
    fun effectiveMessage(): TgMessage? =
        message ?: channelPost ?: editedMessage ?: editedChannelPost
}

interface TelegramBotApi {
    @GET
    suspend fun getMeUrl(@Url url: String): TgResponse<TgBotUser>

    @GET
    suspend fun getUpdatesUrl(
        @Url url: String,
        @Query("offset") offset: Long? = null,
        @Query("limit") limit: Int = 25,
        @Query("timeout") timeout: Int = 0
    ): TgResponse<List<TgUpdate>>

    @GET
    suspend fun getFileUrl(
        @Url url: String,
        @Query("file_id") fileId: String
    ): TgResponse<TgFileResult>
}

@JsonClass(generateAdapter = true)
data class TgErrorBody(
    @Json(name = "ok") val ok: Boolean = false,
    @Json(name = "error_code") val errorCode: Int? = null,
    @Json(name = "description") val description: String? = null
)

object TelegramClient {
    const val MAX_ATTACHMENT_BYTES = 10L * 1024L * 1024L // 10 MB mobile safety cap

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val errorAdapter = moshi.adapter(TgErrorBody::class.java)

    // Intentionally omit HTTP body/URL logging so the Bot Token is never written to logcat.
    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    val api: TelegramBotApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.telegram.org/")
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(TelegramBotApi::class.java)
    }

    fun botMethodUrl(token: String, method: String): String =
        "https://api.telegram.org/bot${normalizeToken(token)}/$method"

    fun botFileUrl(token: String, filePath: String): String =
        "https://api.telegram.org/file/bot${normalizeToken(token)}/${filePath.trimStart('/')}"

    suspend fun getMe(token: String): TgResponse<TgBotUser> =
        api.getMeUrl(botMethodUrl(token, "getMe"))

    suspend fun getUpdates(
        token: String,
        offset: Long? = null,
        limit: Int = 25,
        timeout: Int = 0
    ): TgResponse<List<TgUpdate>> =
        api.getUpdatesUrl(botMethodUrl(token, "getUpdates"), offset, limit, timeout)

    suspend fun getFile(token: String, fileId: String): TgResponse<TgFileResult> =
        api.getFileUrl(botMethodUrl(token, "getFile"), fileId)

    /** Downloads a Telegram attachment into memory strictly capped at [MAX_ATTACHMENT_BYTES]. */
    fun downloadFileBytes(token: String, filePath: String, maxBytes: Long = MAX_ATTACHMENT_BYTES): ByteArray {
        val request = Request.Builder()
            .url(botFileUrl(token, filePath))
            .get()
            .build()
        okHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("File download HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty file response")
            if (body.contentLength() > maxBytes) {
                throw IOException("Attachment exceeds ${maxBytes / (1024 * 1024)} MB safety limit")
            }
            val bytes = body.bytes()
            if (bytes.size > maxBytes) {
                throw IOException("Attachment exceeds ${maxBytes / (1024 * 1024)} MB safety limit")
            }
            return bytes
        }
    }

    fun normalizeToken(raw: String): String {
        val compact = raw.filterNot { it.isWhitespace() }
        return if (Regex("""^bot\d{6,14}:""").containsMatchIn(compact)) {
            compact.removePrefix("bot")
        } else {
            compact
        }
    }

    fun isValidTokenFormat(token: String): Boolean {
        val normalized = normalizeToken(token)
        return Regex("""^\d{6,14}:[A-Za-z0-9_-]{30,50}$""").matches(normalized)
    }

    fun describeError(e: Exception, prefix: String = "Telegram error"): String {
        return when (e) {
            is HttpException -> {
                val rawBody = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
                val tgDesc = rawBody
                    ?.let { runCatching { errorAdapter.fromJson(it)?.description }.getOrNull() }
                    ?.takeIf { it.isNotBlank() }
                when (e.code()) {
                    401 -> "Invalid or revoked Bot Token (HTTP 401)${tgDesc?.let { ": $it" } ?: "."}"
                    404 -> "Bot Token not found by Telegram (HTTP 404). Re-copy the exact token from @BotFather."
                    409 -> "Conflict (HTTP 409): a webhook is active on this bot. Remove webhook before polling."
                    429 -> "Rate limited by Telegram (HTTP 429). Wait a moment and try again."
                    else -> "$prefix (HTTP ${e.code()})${tgDesc?.let { ": $it" } ?: "."}"
                }
            }
            is UnknownHostException ->
                "Cannot resolve api.telegram.org. Check internet, Private DNS, or try mobile data/VPN."
            is SocketTimeoutException ->
                "Timed out reaching api.telegram.org. Your network or ISP may be blocking Telegram API."
            is ConnectException ->
                "Connection refused by api.telegram.org. Check firewall, network, or VPN."
            is SSLException ->
                "Secure connection (TLS/SSL) failed to api.telegram.org."
            is IOException ->
                "Network error reaching Telegram (${e.javaClass.simpleName}). Check internet or VPN."
            else -> {
                val safeDetail = e.message.orEmpty()
                    .replace(Regex("""\d{6,14}:[A-Za-z0-9_-]{15,}"""), "[TOKEN]")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .take(120)
                if (safeDetail.isNotBlank()) "$prefix (${e.javaClass.simpleName}: $safeDetail)"
                else "$prefix (${e.javaClass.simpleName})."
            }
        }
    }
}
