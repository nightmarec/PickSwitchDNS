package com.example.switchdns.util

object IpValidator {
    fun isValidIpv4(ip: String): Boolean {
        if (ip.length !in 7..15) return false
        val octets = ip.split('.')
        return octets.size == 4 && octets.all { part ->
            part.length in 1..3 &&
                (part.length == 1 || part.first() != '0') &&
                part.all { it in '0'..'9' } && part.toInt() <= 255
        }
    }

    fun isSameIpv4Subnet24(ip1: String, ip2: String): Boolean =
        isValidIpv4(ip1) && isValidIpv4(ip2) &&
            ip1.substringBeforeLast('.') == ip2.substringBeforeLast('.')

    fun isFakeOrLocalIp(ip: String): Boolean {
        if (!isValidIpv4(ip)) return false
        return ip.startsWith("198.18.") || ip.startsWith("198.19.") ||
            ip.startsWith("127.") || ip == "0.0.0.0"
    }
}
