package com.example.switchdns.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.switchdns.data.model.DnsServer
import com.google.gson.Gson
import kotlinx.coroutines.flow.first

interface CustomDnsStore {
    suspend fun getCustomDnsList(): List<DnsServer>
    suspend fun saveCustomDnsList(list: List<DnsServer>)
}

private val Context.customDnsStore by preferencesDataStore(name = "custom_dns")

class DataStoreCustomDnsManager internal constructor(
    private val store: DataStore<Preferences>
) : CustomDnsStore {
    constructor(context: Context) : this(context.applicationContext.customDnsStore)

    private val key = stringPreferencesKey("servers")
    private val gson = Gson()

    override suspend fun getCustomDnsList(): List<DnsServer> {
        val json = store.data.first()[key] ?: return emptyList()
        return gson.fromJson(json, Array<DnsServer>::class.java)?.toList().orEmpty()
    }

    override suspend fun saveCustomDnsList(list: List<DnsServer>) {
        store.edit { it[key] = gson.toJson(list) }
    }
}
