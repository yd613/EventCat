package com.eventcat.filter

import com.eventcat.EventLogMessage
import java.time.Duration
import java.time.LocalDateTime

/**
 * Logcat 风格的过滤器。
 *
 * 支持的语法（与 Android Studio Logcat 基本一致，字段适配 events）：
 *   tag:screen_toggled          事件名包含
 *   message:foo                 内容包含
 *   pid:1234                    进程号
 *   tid:1234                    线程号
 *   level:W                     优先级 >= W（V<D<I<W<E<F<A）
 *   age:5m                      最近 5 分钟内（s/m/h/d）
 *   tag~:screen.*               正则匹配
 *   -tag:foo                    排除
 *   tag:a & message:b           与/或/括号组合
 *
 * 纯文本（无 key）视为对整行的子串匹配。
 */
class LogFilter(private val expression: String) {

    private val evaluator: (EventLogMessage) -> Boolean = try {
        Parser(expression).parse()
    } catch (e: Exception) {
        // 语法错误时不拦任何日志，避免界面空白
        { true }
    }

    val isValid: Boolean get() = expression.isBlank() || evaluator !is AlwaysTrueOnError

    fun matches(msg: EventLogMessage): Boolean = evaluator(msg)

    /** 用于提取需要在行内高亮的关键词（过滤框里的纯文本 / 正则片段）。 */
    fun highlightTerms(): List<HighlightTerm> = extractTerms(expression)

    data class HighlightTerm(val text: String, val regex: Boolean)

    // ------------------------------------------------------------------
    // 词法 + 递归下降解析
    // ------------------------------------------------------------------
    private class Parser(src: String) {
        private val tokens = tokenize(src)
        private var pos = 0

        fun parse(): (EventLogMessage) -> Boolean {
            if (tokens.isEmpty()) return { true }
            val result = parseOr()
            if (pos != tokens.size) throw IllegalArgumentException("unexpected token: ${tokens[pos]}")
            return result
        }

        private fun parseOr(): (EventLogMessage) -> Boolean {
            var left = parseAnd()
            while (peek("|")) {
                consume()
                val right = parseAnd()
                val l = left
                left = { m -> l(m) || right(m) }
            }
            return left
        }

        private fun parseAnd(): (EventLogMessage) -> Boolean {
            var left = parseUnary()
            while (peek("&")) {
                consume()
                val right = parseUnary()
                val l = left
                left = { m -> l(m) && right(m) }
            }
            return left
        }

        private fun parseUnary(): (EventLogMessage) -> Boolean {
            if (peek("-") || peek("!")) {
                consume()
                val inner = parseUnary()
                return { m -> !inner(m) }
            }
            if (peek("(")) {
                consume()
                val inner = parseOr()
                if (!peek(")")) throw IllegalArgumentException("missing )")
                consume()
                return inner
            }
            return parseAtom()
        }

        private fun parseAtom(): (EventLogMessage) -> Boolean {
            val t = next()
            if (t.contains(":")) {
                val idx = t.indexOf(':')
                var key = t.substring(0, idx)
                var regex = false
                if (key.endsWith("~")) {
                    regex = true
                    key = key.dropLast(1)
                }
                val value = t.substring(idx + 1)
                return buildTerm(key, value, regex)
            }
            // 裸文本 -> 整行子串
            return substringPredicate(t, Field.LINE, false)
        }

        private fun buildTerm(key: String, value: String, regex: Boolean): (EventLogMessage) -> Boolean {
            return when (key) {
                "tag" -> substringPredicate(value, Field.TAG, regex)
                "message", "msg" -> substringPredicate(value, Field.MESSAGE, regex)
                "line" -> substringPredicate(value, Field.LINE, regex)
                "pid" -> exactPredicate(value, Field.PID)
                "tid" -> exactPredicate(value, Field.TID)
                "level" -> levelPredicate(value)
                "age" -> agePredicate(value)
                else -> substringPredicate("$key:$value", Field.LINE, false)
            }
        }

        private fun peek(s: String) = pos < tokens.size && tokens[pos] == s
        private fun consume() { pos++ }
        private fun next(): String = if (pos < tokens.size) tokens[pos++] else throw IllegalArgumentException("unexpected end")

        private enum class Field { TAG, MESSAGE, PID, TID, LINE }

        private fun fieldValue(m: EventLogMessage, f: Field) = when (f) {
            Field.TAG -> m.tag
            Field.MESSAGE -> m.message
            Field.PID -> m.pid
            Field.TID -> m.tid
            Field.LINE -> m.raw
        }

        private fun substringPredicate(v: String, f: Field, regex: Boolean): (EventLogMessage) -> Boolean {
            if (regex) {
                val re = Regex(v, RegexOption.IGNORE_CASE)
                return { m -> re.containsMatchIn(fieldValue(m, f)) }
            }
            val lower = v.lowercase()
            return { m -> fieldValue(m, f).lowercase().contains(lower) }
        }

        private fun exactPredicate(v: String, f: Field): (EventLogMessage) -> Boolean =
            { m -> fieldValue(m, f) == v }

        private fun levelPredicate(v: String): (EventLogMessage) -> Boolean {
            val order = "VDIWEFA"
            val min = v.uppercase().firstOrNull() ?: return { true }
            val threshold = order.indexOf(min).coerceAtLeast(0)
            return { m -> order.indexOf(m.priority.uppercaseChar()) >= threshold }
        }

        private fun agePredicate(v: String): (EventLogMessage) -> Boolean {
            if (v.length < 2) return { true }
            val num = v.dropLast(1).toLongOrNull() ?: return { true }
            val millis = when (v.last().lowercaseChar()) {
                's' -> num * 1000
                'm' -> num * 60_000
                'h' -> num * 3_600_000
                'd' -> num * 86_400_000
                else -> return { true }
            }
            val cutoff = LocalDateTime.now().minus(Duration.ofMillis(millis))
            return { m -> m.parsedTime?.let { it.isAfter(cutoff) } ?: true }
        }

        companion object {
            /** 按空格切分，但保留括号内的分组与带引号的值。 */
            fun tokenize(src: String): List<String> {
                val out = mutableListOf<String>()
                val sb = StringBuilder()
                var quote = false
                var depth = 0
                for (ch in src) {
                    when {
                        ch == '"' -> { quote = !quote }
                        !quote && ch == '(' -> { flush(sb, out); out.add("("); depth++ }
                        !quote && ch == ')' -> { flush(sb, out); out.add(")"); depth = (depth - 1).coerceAtLeast(0) }
                        !quote && (ch == '&' || ch == '|' || ch == '-' || ch == '!') && sb.isEmpty() -> {
                            out.add(ch.toString())
                        }
                        !quote && ch.isWhitespace() -> flush(sb, out)
                        else -> sb.append(ch)
                    }
                }
                flush(sb, out)
                return out
            }

            private fun flush(sb: StringBuilder, out: MutableList<String>) {
                if (sb.isNotEmpty()) {
                    out.add(sb.toString())
                    sb.setLength(0)
                }
            }
        }
    }

    private class AlwaysTrueOnError

    companion object {
        private fun extractTerms(expr: String): List<HighlightTerm> {
            if (expr.isBlank()) return emptyList()
            val terms = mutableListOf<HighlightTerm>()
            for (part in expr.split(Regex("[&|()]"))) {
                val p = part.trim().removePrefix("-").removePrefix("!")
                if (p.isBlank()) continue
                if (p.contains(":")) {
                    val idx = p.indexOf(':')
                    val key = p.substring(0, idx).removeSuffix("~")
                    val value = p.substring(idx + 1)
                    if (key in setOf("tag", "message", "msg", "line") && value.length >= 2 && value !in setOf("*", ".*")) {
                        terms += HighlightTerm(value, key.endsWith("~"))
                    }
                } else if (p.length >= 2) {
                    terms += HighlightTerm(p, false)
                }
            }
            return terms
        }
    }
}
