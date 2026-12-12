package com.example.switchdns.data.source

import com.example.switchdns.data.model.DnsServer
import com.example.switchdns.domain.speedtest.SpeedTestConfig
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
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
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 远程 DNS 列表响应格式
     */
    data class DnsListResponse(
        @SerializedName("version") val version: String,
        @SerializedName("updated") val updated: String,
        @SerializedName("servers") val servers: List<RemoteDnsItem>
    )

    data class RemoteDnsItem(
        @SerializedName("id") val id: String?,
        @SerializedName("name") val name: String,
        @SerializedName("primary") val primary: String,
        @SerializedName("secondary") val secondary: String?,
        @SerializedName("description") val description: String?
    )

    /**
     * 从远程服务器获取 DNS 列表
     *
     * @param url 自定义 URL（可选）
     * @return DNS 服务器列表，失败返回空列表
     */
    suspend fun fetchDnsList(
        url: String = SpeedTestConfig.REMOTE_DNS_LIST_URL
    ): List<DnsServer> = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext emptyList()
        try {
            val request = Request.Builder()
                .url(url)
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use emptyList()
                }

                val body = response.body?.string() ?: return@use emptyList()
                val dnsResponse = Gson().fromJson(body, DnsListResponse::class.java)

                dnsResponse.servers.map { item ->
                    DnsServer(
                        id = item.id ?: DnsServer.generateId(item.name, item.primary),
                        name = item.name,
                        primaryDns = item.primary,
                        secondaryDns = item.secondary,
                        description = item.description ?: "",
                        isBuiltIn = false
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }
}
