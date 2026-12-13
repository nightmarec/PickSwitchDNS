package com.example.switchdns.data.source

import com.example.switchdns.data.model.DnsServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RemoteDnsSourceTest {
    private val server = MockWebServer()
    private val url = server.url("/dns.json").toString()
    private val source = RemoteDnsSource()

    @After
    fun closeServer() = server.shutdown()

    @Test
    fun loadsAndNormalizesEntriesWithOptionalFields() = runTest {
        server.enqueue(MockResponse().setBody("""
            {"version":"1","servers":[
                {"id":"a","name":" A ","primary":"192.0.2.1","secondary":"192.0.2.2",
                 "region":" 日本 ","description":"备注"},
                {"name":"B","primary":"192.0.2.3"},
                {"id":" ","name":"C","primary":"192.0.2.4","secondary":"  ","region":" "},
                {"id":null,"name":"D","primary":"192.0.2.5","secondary":null,"description":null,"region":null}
            ]}
        """.trimIndent()))
        val result = source.fetchDnsListResult("  $url\n").getOrThrow()
        assertEquals("/dns.json", server.takeRequest().path)
        assertEquals(4, result.size)
        assertEquals(DnsServer("a", "A", "192.0.2.1", "192.0.2.2", "备注", false, "日本"), result.first())
        for (item in result.drop(1)) {
            assertEquals(DnsServer.generateId(item.name, item.primaryDns), item.id)
            assertEquals("远程", item.region)
            assertFalse(item.isBuiltIn)
            assertNull(item.secondaryDns)
            assertEquals("", item.description)
        }
    }

    @Test
    fun skipsInvalidRowsWithoutDiscardingValidNeighbors() = runTest {
        server.enqueue(MockResponse().setBody("""
            {"servers":[
                {"name":"A","primary":"192.0.2.10"},
                null, {}, [], 1,
                {"name":"  ","primary":"192.0.2.1"},
                {"name":null,"primary":"192.0.2.1"},
                {"name":false,"primary":"192.0.2.1"},
                {"name":"bad","primary":null},
                {"name":"bad","primary":"192.0.2.256"},
                {"name":"bad","primary":"192.0.2.01"},
                {"name":"bad","primary":"192.0.2.1 "},
                {"name":"bad","primary":"::1"},
                {"name":"bad","primary":"192.0.2.1","secondary":"1.2.3"},
                {"name":"bad","primary":"192.0.2.1","secondary":{}},
                {"name":"B","primary":"192.0.2.11"}
            ]}
        """.trimIndent()))
        assertEquals(listOf("A", "B"), source.fetchDnsList(url).map { it.name })
    }

    @Test
    fun emptyMissingNullAndAllInvalidServersReturnClearFailure() = runTest {
        for (body in listOf(
            "", "null", "{}", """{"servers":null}""", """{"servers":[]}""",
            """{"servers":[null,{"name":"bad","primary":"1.1.1.999"}]}"""
        )) {
            server.enqueue(MockResponse().setBody(body))
            val error = source.fetchDnsListResult(url).exceptionOrNull()
            assertTrue(body, error is IllegalArgumentException)
            assertEquals("订阅源中无有效 DNS 条目", error?.message)
        }
    }

    @Test
    fun reportsHttpStatusAndLegacyApiReturnsEmptyList() = runTest {
        for (code in listOf(404, 500)) {
            server.enqueue(MockResponse().setResponseCode(code).setBody("error"))
            assertEquals("HTTP $code", source.fetchDnsListResult(url).exceptionOrNull()?.message)
        }
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(source.fetchDnsList(url).isEmpty())
    }

    @Test
    fun rejectsMalformedJsonIncludingLenientSyntax() = runTest {
        for (body in listOf(
            "{", """{"servers":[}""", """{"servers":{}}""",
            """{servers:[{"name":"A","primary":"192.0.2.1"}]}"""
        )) {
            server.enqueue(MockResponse().setBody(body))
            val error = source.fetchDnsListResult(url).exceptionOrNull()
            assertTrue(body, error is IllegalArgumentException)
            assertTrue(body, error?.message.orEmpty().contains("JSON"))
        }
    }

    @Test
    fun rejectsBlankNonHttpAndMissingHostBeforeMakingRequests() = runTest {
        for (invalid in listOf("", "  ", "ftp://localhost/dns", "file:///dns", "ws://localhost", "http://")) {
            val error = source.fetchDnsListResult(invalid).exceptionOrNull()
            assertTrue(invalid, error is IllegalArgumentException)
            assertTrue(invalid, error?.message.orEmpty().contains("订阅地址"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cancellationEscapesBothFetchApis() = runTest {
        val client = OkHttpClient.Builder().addInterceptor { throw CancellationException("停止订阅") }.build()
        val cancelled = RemoteDnsSource(client)
        for (legacy in listOf(false, true)) {
            try {
                if (legacy) cancelled.fetchDnsList(url) else cancelled.fetchDnsListResult(url)
                fail("订阅取消被吞掉")
            } catch (e: CancellationException) {
                assertEquals("停止订阅", e.message)
            }
        }
    }
}
