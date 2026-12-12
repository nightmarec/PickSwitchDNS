package com.example.switchdns.data.model

/**
 * DNS 服务器信息
 *
 * @param id 唯一标识符
 * @param name 显示名称（如 "阿里 DNS"）
 * @param primaryDns 主 DNS 地址
 * @param secondaryDns 备用 DNS 地址（可选）
 * @param description 描述信息
 * @param isBuiltIn 是否为内置 DNS（区分用户自定义）
 * @param region 所属地区或分类
 */
data class DnsServer(
    val id: String,
    val name: String,
    val primaryDns: String,
    val secondaryDns: String? = null,
    val description: String = "",
    val isBuiltIn: Boolean = true,
    val region: String = ""
) {
    companion object {
        fun generateId(name: String, primaryDns: String): String {
            return "${name}_${primaryDns}".hashCode().toString()
        }
    }
}
