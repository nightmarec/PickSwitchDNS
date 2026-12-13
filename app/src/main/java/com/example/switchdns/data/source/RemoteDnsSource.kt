package com.example.switchdns.data.source

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.domain.speedtest.SpeedTestConfig
import com.example.switchdns.util.IpValidator
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.Strictness
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 远程 DNS 列表数据源
 *
 * 从在线服务器获取最新的 DNS 列表
 */
class RemoteDnsSource(
    private val httpClient: OkHttpClient = defaultHttpClient
) {
    companion object {
        private val defaultHttpClient = OkHttpClient.Builder()
            .callTimeout(SpeedTestConfig.REMOTE_DNS_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
        private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
        private val itemFields = setOf("id", "name", "primary", "secondary", "description", "region")
    }

    /**
     * 远程 DNS 列表响应格式
     */
    data class DnsListResponse(
        @SerializedName("version") val version: String?,
        @SerializedName("updated") val updated: String?,
        @SerializedName("servers") val servers: List<JsonElement>?
    )

    data class RemoteDnsItem(
        @SerializedName("id") val id: String?,
        @SerializedName("name") val name: String?,
        @SerializedName("primary") val primary: String?,
        @SerializedName("secondary") val secondary: String?,
        @SerializedName("description") val description: String?,
        @SerializedName("region") val region: String? = null
    )

    /**
     * 从远程服务器获取 DNS 列表
     *
     * @param url 自定义 URL（可选）
     * @return DNS 服务器列表，失败返回空列表
     */
    suspend fun fetchDnsList(
        url: String = SpeedTestConfig.REMOTE_DNS_LIST_URL
    ): List<DnsServer> = fetchDnsListResult(url).getOrDefault(emptyList())

    suspend fun fetchDnsListResult(url: String): Result<List<DnsServer>> = withContext(Dispatchers.IO) {
        try {
            val trimmed = url.trim()
            require(trimmed.isNotEmpty()) { "订阅地址不能为空" }
            require(trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true)) {
                "订阅地址必须以 http:// 或 https:// 开头"
            }
            val httpUrl = requireNotNull(trimmed.toHttpUrlOrNull()) { "订阅地址格式无效" }
            val request = Request.Builder().url(httpUrl).build()
            Result.success(fetch(request))
        } catch (e: CancellationException) {
            throw e
        } catch (e: JsonParseException) {
            Result.failure(IllegalArgumentException("订阅源 JSON 格式无效", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun fetch(request: Request): List<DnsServer> = suspendCancellableCoroutine { continuation ->
        val call = httpClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        continuation.resumeWith(runCatching {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val data = response.body?.let { gson.fromJson(it.charStream(), DnsListResponse::class.java) }
                val servers = data?.servers.orEmpty().mapNotNull(::parseServer)
                require(servers.isNotEmpty()) { "订阅源中无有效 DNS 条目" }
                servers
            }
        })
    }

    private fun parseServer(element: JsonElement): DnsServer? {
        if (!element.isJsonObject) return null
        // 逐条检查类型，防止 Gson 将布尔值、数字转为字符串或因单条类型错误丢弃整个订阅。
        val fields = element.asJsonObject
        for (key in itemFields) {
            val value = fields[key] ?: continue
            if (!value.isJsonNull && !(value.isJsonPrimitive && value.asJsonPrimitive.isString)) return null
        }
        val item = gson.fromJson(fields, RemoteDnsItem::class.java)
        val name = item.name?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val primary = item.primary?.takeIf(IpValidator::isValidIpv4) ?: return null
        val secondary = item.secondary?.takeIf { it.isNotBlank() }
        if (secondary != null && !IpValidator.isValidIpv4(secondary)) return null
        return DnsServer(
            id = item.id?.trim()?.takeIf { it.isNotBlank() } ?: DnsServer.generateId(name, primary),
            name = name,
            primaryDns = primary,
            secondaryDns = secondary,
            description = item.description.orEmpty(),
            region = item.region?.trim()?.takeIf { it.isNotBlank() } ?: "远程",
            isBuiltIn = false
        )
    }
}
