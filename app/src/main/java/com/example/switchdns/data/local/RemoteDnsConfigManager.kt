package com.example.switchdns.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.switchdns.data.model.DnsServer
import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.flow.first

interface RemoteDnsStore {
    suspend fun getRemoteUrl(): String
    suspend fun saveRemoteUrl(url: String)
    suspend fun getCachedRemoteDns(): List<DnsServer>
    suspend fun saveCachedRemoteDns(servers: List<DnsServer>)
    suspend fun clearRemoteConfig()

    suspend fun saveRemoteConfig(url: String, servers: List<DnsServer>) {
        saveRemoteUrl(url)
        saveCachedRemoteDns(servers)
    }
}

private val Context.remoteDnsStore by preferencesDataStore(name = "remote_dns")

class DataStoreRemoteDnsManager internal constructor(
    private val store: DataStore<Preferences>
) : RemoteDnsStore {
    constructor(context: Context) : this(context.applicationContext.remoteDnsStore)

    private val urlKey = stringPreferencesKey("remote_url")
    private val serversKey = stringPreferencesKey("remote_servers")
    private val gson = Gson()

    override suspend fun getRemoteUrl(): String = store.data.first()[urlKey].orEmpty()

    override suspend fun saveRemoteUrl(url: String) {
        store.edit { it[urlKey] = url.trim() }
    }

    override suspend fun getCachedRemoteDns(): List<DnsServer> {
        val json = store.data.first()[serversKey] ?: return emptyList()
        return try {
            gson.fromJson(json, Array<DnsServer>::class.java)?.filterNotNull().orEmpty()
        } catch (_: JsonParseException) {
            emptyList()
        }
    }

    override suspend fun saveCachedRemoteDns(servers: List<DnsServer>) {
        store.edit { it[serversKey] = gson.toJson(servers) }
    }

    // 切换订阅时，地址和对应的完整缓存必须一起提交。
    override suspend fun saveRemoteConfig(url: String, servers: List<DnsServer>) {
        store.edit {
            it[urlKey] = url.trim()
            it[serversKey] = gson.toJson(servers)
        }
    }

    override suspend fun clearRemoteConfig() {
        store.edit {
            it.remove(urlKey)
            it.remove(serversKey)
        }
    }
}
