package com.yunduo.stretchbox.adb

/** 系统无线调试页提供的 IP:端口。IPv6 使用 [地址]:端口。 */
data class AdbEndpoint(val host: String, val port: Int) {
    companion object {
        fun parse(value: String): AdbEndpoint? {
            val text = value.trim()
            val split = if (text.startsWith("[")) text.indexOf("]:").takeIf { it > 1 }?.plus(1)
                else text.lastIndexOf(':').takeIf { it > 0 && text.indexOf(':') == it }
            if (split == null) return null
            val host = text.substring(0, split).removePrefix("[").removeSuffix("]")
            if (host.isBlank() || host.any { it.isWhitespace() } ||
                !host.matches(Regex("[a-zA-Z0-9:.%_-]+"))) return null
            val port = text.substring(split + 1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return AdbEndpoint(host, port)
        }
    }
}
