package com.lazasons.desktoptodo.domain

/** 三端同步用的字段对照。优先级与桌面版 0–3 对齐，颜色收成 #RRGGBB。 */
object SyncMap {
    fun priorityToInt(value: String?): Int = when (value) {
        "low" -> 1
        "med" -> 2
        "high" -> 3
        else -> 0
    }

    fun priorityFromInt(value: Int): String? = when (value) {
        1 -> "low"
        2 -> "med"
        3 -> "high"
        else -> null
    }

    fun linkKindToCanonical(kind: String, url: String): String = when {
        kind == "url" || kind == "web" || url.startsWith("http://", true) || url.startsWith("https://", true) -> "url"
        kind == "folder" || url.endsWith("/") -> "folder"
        else -> "file"
    }

    fun linkKindFromCanonical(kind: String): String = if (kind == "url") "web" else kind

    fun colorToHex(color: Long): String = String.format("#%06X", color and 0xFFFFFF)

    fun hexToColor(hex: String): Long {
        val clean = hex.removePrefix("#")
        val rgb = clean.toLongOrNull(16) ?: 0xC7A98C
        return 0xFF000000 or (rgb and 0xFFFFFF)
    }

    /** 时间新的赢；同一毫秒 deviceId 字典序较大者赢。 */
    fun incomingWins(
        remoteAt: Long,
        remoteDevice: String,
        localAt: Long?,
        localDevice: String?,
    ): Boolean {
        if (localAt == null) return true
        if (remoteAt > localAt) return true
        if (remoteAt < localAt) return false
        if (localDevice.isNullOrEmpty() || remoteDevice == localDevice) return true
        return remoteDevice > localDevice
    }
}
