package com.example.switchdns.data.source

import com.example.switchdns.data.model.DnsServer

/**
 * 本地内置 DNS 列表数据源
 *
 * 包含国内外常用公共 DNS，针对中国网络环境优化 Switch 下载体验
 */
object LocalDnsSource {

    /**
     * 获取所有内置 DNS 服务器列表
     */
    fun getBuiltInDnsList(): List<DnsServer> = builtInDnsList

    private val builtInDnsList = listOf(
        // 国内
        DnsServer(
            id = "ali_dns",
            name = "阿里 DNS",
            primaryDns = "223.5.5.5",
            secondaryDns = "223.6.6.6",
            description = "阿里云公共 DNS，国内解析速度快",
            region = "国内"
        ),
        DnsServer(
            id = "tencent_dns",
            name = "腾讯 DNS",
            primaryDns = "119.29.29.29",
            secondaryDns = "119.28.28.28",
            description = "腾讯 DNSPod 公共 DNS",
            region = "国内"
        ),
        DnsServer(
            id = "baidu_dns",
            name = "百度 DNS",
            primaryDns = "180.76.76.76",
            secondaryDns = null,
            description = "百度公共 DNS",
            region = "国内"
        ),
        DnsServer(
            id = "114_dns",
            name = "114 DNS",
            primaryDns = "114.114.114.114",
            secondaryDns = "114.114.115.115",
            description = "国内老牌公共 DNS，稳定可靠",
            region = "国内"
        ),
        DnsServer(
            id = "360_dns",
            name = "360 DNS",
            primaryDns = "101.226.4.6",
            secondaryDns = "218.30.118.6",
            description = "360 安全 DNS",
            region = "国内"
        ),
        DnsServer(
            id = "china_mobile_dns",
            name = "中国移动",
            primaryDns = "211.137.96.205",
            secondaryDns = "211.136.192.6",
            description = "中国移动公共 DNS",
            region = "国内"
        ),
        DnsServer(
            id = "china_unicom_dns",
            name = "中国联通",
            primaryDns = "123.125.81.6",
            secondaryDns = "140.207.198.6",
            description = "中国联通公共 DNS",
            region = "国内"
        ),
        DnsServer(
            id = "china_telecom_dns",
            name = "中国电信",
            primaryDns = "202.103.24.68",
            secondaryDns = "202.103.44.150",
            description = "中国电信公共 DNS",
            region = "国内"
        ),
        DnsServer(
            id = "onedns",
            name = "OneDNS",
            primaryDns = "117.50.10.10",
            secondaryDns = "52.80.52.52",
            description = "OneDNS 纯净版",
            region = "国内"
        ),
        DnsServer(
            id = "cnnic_dns",
            name = "CNNIC DNS",
            primaryDns = "1.2.4.8",
            secondaryDns = "210.2.4.8",
            description = "中国互联网络信息中心 DNS",
            region = "国内"
        ),

        // 东亚地区 DNS，可用于比较不同地区的 CDN 调度结果
        DnsServer(
            id = "kt_dns",
            name = "KT",
            primaryDns = "168.126.63.1",
            secondaryDns = "168.126.63.2",
            region = "韩国"
        ),
        DnsServer(
            id = "sk_broadband_dns",
            name = "SK Broadband",
            primaryDns = "210.220.163.82",
            secondaryDns = "219.250.36.130",
            region = "韩国"
        ),
        DnsServer(
            id = "lg_uplus_dns",
            name = "LG U+",
            primaryDns = "164.124.101.2",
            secondaryDns = "203.248.252.2",
            region = "韩国"
        ),
        DnsServer(
            id = "hinet_dns",
            name = "中华电信 HiNet",
            primaryDns = "168.95.1.1",
            secondaryDns = "168.95.192.1",
            region = "台湾"
        ),
        DnsServer(
            id = "quad101_dns",
            name = "TWNIC Quad101",
            primaryDns = "101.101.101.101",
            secondaryDns = "101.102.103.104",
            region = "台湾"
        ),
        DnsServer(
            id = "pccw_dns",
            name = "香港 PCCW",
            primaryDns = "203.80.96.10",
            secondaryDns = "203.80.96.9",
            region = "香港"
        ),
        DnsServer(
            id = "hgc_dns",
            name = "香港宽频/HGC",
            primaryDns = "202.45.84.58",
            region = "香港"
        ),
        DnsServer(
            id = "iij_dns",
            name = "日本 IIJ",
            primaryDns = "210.130.1.1",
            region = "日本"
        ),
        DnsServer(
            id = "ocn_dns",
            name = "日本 OCN/公共",
            primaryDns = "202.232.2.2",
            region = "日本"
        ),

        // 国际
        DnsServer(
            id = "cloudflare_dns",
            name = "Cloudflare",
            primaryDns = "1.1.1.1",
            secondaryDns = "1.0.0.1",
            description = "Cloudflare DNS，全球最快的 DNS 之一",
            region = "国际"
        ),
        DnsServer(
            id = "google_dns",
            name = "Google DNS",
            primaryDns = "8.8.8.8",
            secondaryDns = "8.8.4.4",
            description = "Google 公共 DNS",
            region = "国际"
        ),
        DnsServer(
            id = "opendns",
            name = "OpenDNS",
            primaryDns = "208.67.222.222",
            secondaryDns = "208.67.220.220",
            description = "Cisco OpenDNS",
            region = "国际"
        ),
        DnsServer(
            id = "quad9_dns",
            name = "Quad9",
            primaryDns = "9.9.9.9",
            secondaryDns = "149.112.112.112",
            description = "Quad9 安全 DNS",
            region = "国际"
        )
    )

    /**
     * 根据 ID 查找 DNS
     */
    fun findById(id: String): DnsServer? {
        return builtInDnsList.find { it.id == id }
    }

    /**
     * DNS 数量
     */
    val count: Int
        get() = builtInDnsList.size
}
