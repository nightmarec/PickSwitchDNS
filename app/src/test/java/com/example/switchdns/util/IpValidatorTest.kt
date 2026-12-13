package com.example.switchdns.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpValidatorTest {
    @Test
    fun acceptsDecimalOctetsIncludingBothLimits() {
        listOf("0.0.0.0", "1.2.3.4", "192.168.10.100", "255.255.255.255").forEach {
            assertTrue(it, IpValidator.isValidIpv4(it))
        }
    }

    @Test
    fun rejectsNonCanonicalOrMalformedAddresses() {
        listOf(
            "", " ", "1.2.3", "1.2.3.4.5", ".1.2.3", "1..2.3", "1.2.3.", "1.2.3.4.",
            "256.0.0.0", "1.2.3.999", "1234.0.0.1", "-1.2.3.4", "1.+2.3.4",
            "01.2.3.4", "1.00.3.4", "1.2.3.004", " 1.2.3.4", "1.2.3.4 ", "1.2.3.4\n",
            "1.2.3.a", "１.2.3.4", "1.2.٣.4", "1.2.3.4/32", "::1", "localhost"
        ).forEach { assertFalse(it, IpValidator.isValidIpv4(it)) }
    }

    @Test
    fun subnet24ComparesExactlyThreeCompleteOctets() {
        assertTrue(IpValidator.isSameIpv4Subnet24("203.0.113.0", "203.0.113.255"))
        assertTrue(IpValidator.isSameIpv4Subnet24("1.2.3.4", "1.2.3.4"))
        for (other in listOf("2.2.3.4", "1.3.3.4", "1.2.30.4", "1.2.4.4")) {
            assertFalse(other, IpValidator.isSameIpv4Subnet24("1.2.3.4", other))
        }
    }

    @Test
    fun subnet24RejectsInvalidAddressesOnEitherSide() {
        for (invalid in listOf("", "1.2.3.", "1.2.3.256", "1.2.3.01", "1.2.3.1 ", "::1")) {
            assertFalse(invalid, IpValidator.isSameIpv4Subnet24("1.2.3.1", invalid))
            assertFalse(invalid, IpValidator.isSameIpv4Subnet24(invalid, "1.2.3.1"))
            assertFalse(invalid, IpValidator.isSameIpv4Subnet24(invalid, invalid))
        }
    }

    @Test
    fun detectsOnlyBenchmarkLoopbackAndUnspecifiedAddresses() {
        listOf(
            "198.18.0.0", "198.18.0.1", "198.19.255.254", "198.19.255.255",
            "127.0.0.0", "127.0.0.1", "127.255.255.255", "0.0.0.0"
        ).forEach { assertTrue(it, IpValidator.isFakeOrLocalIp(it)) }
        listOf(
            "198.17.255.255", "198.20.0.0", "198.20.0.1", "198.180.1.2", "0.0.0.1",
            "126.255.255.255", "128.0.0.0", "10.0.0.1", "192.168.1.1", "127.x.0.1",
            "198.18.0.256", "127.0.0.1 "
        ).forEach { assertFalse(it, IpValidator.isFakeOrLocalIp(it)) }
    }
}
