package com.example.ui.components

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex++
    }
    return if (value < 10.0 && unitIndex > 0) {
        String.format(Locale.US, "%.1f %s", value, units[unitIndex])
    } else {
        "${value.roundToInt()} ${units[unitIndex]}"
    }
}

fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return ""
    return "${formatBytes(bytesPerSec)}/s"
}

fun formatTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return runCatching {
        DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(epochMs))
    }.getOrDefault("")
}
