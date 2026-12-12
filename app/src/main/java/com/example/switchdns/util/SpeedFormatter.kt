package com.example.switchdns.util

/**
 * 速度格式化工具
 */
object SpeedFormatter {

    /**
     * 格式化速度（自动选择单位）
     *
     * @param bytesPerSecond 字节/秒
     * @return 格式化后的字符串，如 "12.5 MB/s" 或 "500 KB/s"
     */
    fun format(bytesPerSecond: Long): String {
        return when {
            bytesPerSecond >= 1_000_000_000 -> {
                String.format("%.2f GB/s", bytesPerSecond / 1_000_000_000.0)
            }
            bytesPerSecond >= 1_000_000 -> {
                String.format("%.2f MB/s", bytesPerSecond / 1_000_000.0)
            }
            bytesPerSecond >= 1_000 -> {
                String.format("%.1f KB/s", bytesPerSecond / 1_000.0)
            }
            else -> {
                "$bytesPerSecond B/s"
            }
        }
    }

    /**
     * 格式化速度（MB/s）
     *
     * @param mbps MB/秒
     * @return 格式化后的字符串
     */
    fun formatMbps(mbps: Double): String {
        return when {
            mbps >= 1000 -> String.format("%.1f GB/s", mbps / 1000)
            mbps >= 1 -> String.format("%.2f MB/s", mbps)
            mbps >= 0.001 -> String.format("%.0f KB/s", mbps * 1024)
            else -> "0 KB/s"
        }
    }

    /**
     * 格式化延迟
     *
     * @param milliseconds 毫秒
     * @return 格式化后的字符串
     */
    fun formatLatency(milliseconds: Long): String {
        return when {
            milliseconds >= 1000 -> String.format("%.1f s", milliseconds / 1000.0)
            else -> "$milliseconds ms"
        }
    }

    /**
     * 格式化数据大小
     *
     * @param bytes 字节数
     * @return 格式化后的字符串
     */
    fun formatBytes(bytes: Long): String {
        return when {
            bytes >= 1_073_741_824 -> String.format("%.2f GB", bytes / 1_073_741_824.0)
            bytes >= 1_048_576 -> String.format("%.2f MB", bytes / 1_048_576.0)
            bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
