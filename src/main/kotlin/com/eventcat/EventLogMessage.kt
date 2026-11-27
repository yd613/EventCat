package com.eventcat

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 一条解析后的事件日志。
 *
 * events buffer 的文本形如（threadtime,descriptive）：
 *   11-26 18:04:12.345  1937  2010 I screen_toggled: [0]
 * 若设备缺少 event-log-tags 数据库，tag 会是数字 ID，如 `I/900:`.
 */
data class EventLogMessage(
    val timestamp: String,
    val pid: String,
    val tid: String,
    val priority: Char,
    val tag: String,
    val message: String,
    val raw: String,
) {
    /** 用于时间过滤（age:）的绝对时间；解析失败时返回 null。 */
    val parsedTime: LocalDateTime? = parseTime(timestamp)

    companion object {
        private val FORMATTER = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")

        // 形如: 11-26 18:04:12.345  1937  2010 I screen_toggled: [0]
        // 也兼容数字 tag（设备缺 event-log-tags 时）: ... I/900: [0]
        private val LINE_RE = Regex(
            """^(\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+(?:([VDIWEFA])\s+([\w./_-]+)|([VDIWEFA])/([\w./_-]+)):\s?(.*)$"""
        )

        fun parse(raw: String): EventLogMessage? {
            val m = LINE_RE.matchEntire(raw) ?: return null
            val priority = m.groupValues[4].ifEmpty { m.groupValues[6] }.firstOrNull() ?: return null
            val tag = m.groupValues[5].ifEmpty { m.groupValues[7] }
            return EventLogMessage(
                timestamp = m.groupValues[1],
                pid = m.groupValues[2],
                tid = m.groupValues[3],
                priority = priority,
                tag = tag,
                message = m.groupValues[8],
                raw = raw,
            )
        }

        private fun parseTime(ts: String): LocalDateTime? = try {
            // 补上当前年份；events 日志只带月日
            val withYear = "${java.time.Year.now().value}-$ts"
            LocalDateTime.parse(withYear, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"))
        } catch (e: Exception) {
            null
        }
    }
}
