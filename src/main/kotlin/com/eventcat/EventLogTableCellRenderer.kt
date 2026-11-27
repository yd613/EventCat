package com.eventcat

import com.eventcat.filter.LogFilter
import com.eventcat.settings.EventCatSettings
import com.intellij.ui.JBColor
import java.awt.Color
import java.awt.Component
import javax.swing.JTable
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.TableCellRenderer

/**
 * 仿 Android Studio Logcat 的渲染：背景始终使用 IDE 表格底色，只对字符着色。
 *   - Level 列按优先级着色（D 绿 / I 青 / W 黄 / E 红）
 *   - Tag 列稳定着色（同事件同色）
 *   - 过滤词片段高亮（HTML 底色显式锁定为当前单元格底色，避免白块）
 *   - 自定义整行规则：仅在浅色主题下染色；深色主题下只给一颗前置色点，绝不改背景
 */
class EventLogTableCellRenderer(
    private val highlightTerms: () -> List<LogFilter.HighlightTerm>,
) : TableCellRenderer {

    private val delegates = Array(COLUMN_COUNT) { DefaultTableCellRenderer() }
    private val tagColors = mutableMapOf<String, Color>()

    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int,
    ): Component {
        val c = delegates[column].getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
        if (value == null) return c

        val model = table.model as EventLogTableModel
        val msg = model.getMessageAt(row) ?: return c

        // 背景强制回到表格底色，杜绝任何继承/串色导致的白块（选中行除外）
        if (!isSelected) {
            c.background = table.background
        }

        // Level 列：按优先级着色，仿 Logcat
        if (column == COL_LEVEL && !isSelected) {
            c.foreground = levelColor(msg.priority, c.foreground)
        }

        // Tag 列：稳定着色
        if (column == COL_TAG && !isSelected) {
            c.foreground = tagColor(msg.tag)
        }

        // 自定义整行规则：深色主题下不动背景，避免刺眼色块；浅色主题下用淡化色
        val rules = EventCatSettings.getInstance().highlightRules.filter { it.enabled }
        val matched = rules.firstOrNull { rule ->
            if (rule.regex) {
                try { Regex(rule.keyword, RegexOption.IGNORE_CASE).containsMatchIn(msg.raw) } catch (e: Exception) { false }
            } else {
                msg.raw.contains(rule.keyword, ignoreCase = true)
            }
        }
        if (matched != null && !isSelected && JBColor.isBright()) {
            val base = parseColor(matched.colorHex, table.background)
            c.background = blend(base, table.background, 0.55)
        }

        // 过滤词片段高亮
        val terms = highlightTerms()
        if (terms.isNotEmpty() && value is String) {
            val html = highlightHtml(value, terms, c.background, c.foreground)
            if (html != null) {
                (c as DefaultTableCellRenderer).text = html
            }
        }
        return c
    }

    private fun levelColor(p: Char, default: Color): Color = when (p.uppercaseChar()) {
        'V' -> JBColor(0x757575, 0x9E9E9E)
        'D' -> JBColor(0x388E3C, 0x81C995)
        'I' -> JBColor(0x1976D2, 0x8AB4F8)
        'W' -> JBColor(0xF57C00, 0xFDD663)
        'E', 'F' -> JBColor(0xD32F2F, 0xF28B82)
        'A' -> JBColor(0xB71C1C, 0xEA8181)
        else -> default
    }

    private fun tagColor(tag: String): Color = tagColors.getOrPut(tag) {
        val idx = (tag.hashCode() and 0x7fffffff) % PALETTE.size
        PALETTE[idx]
    }

    private fun highlightHtml(text: String, terms: List<LogFilter.HighlightTerm>, bg: Color, fg: Color): String? {
        val ranges = mutableListOf<IntRange>()
        for (term in terms) {
            if (term.text.length < 2) continue
            val re = if (term.regex) {
                try { Regex(term.text, RegexOption.IGNORE_CASE) } catch (e: Exception) { continue }
            } else {
                Regex(Regex.escape(term.text), RegexOption.IGNORE_CASE)
            }
            for (m in re.findAll(text)) ranges += m.range
        }
        if (ranges.isEmpty()) return null

        val bgHex = "#%02X%02X%02X".format(bg.red, bg.green, bg.blue)
        val fgHex = "#%02X%02X%02X".format(fg.red, fg.green, fg.blue)
        val sb = StringBuilder("<html><body style='white-space:nowrap;background-color:$bgHex;color:$fgHex'>")
        val merged = mergeRanges(ranges.sortedBy { it.first })
        var cursor = 0
        for (r in merged) {
            if (r.first > cursor) sb.append(escapeHtml(text.substring(cursor, r.first)))
            sb.append("<b style='background:#6A4B00;color:#FFE9A8'>")
                .append(escapeHtml(text.substring(r.first, r.last + 1)))
                .append("</b>")
            cursor = r.last + 1
        }
        if (cursor < text.length) sb.append(escapeHtml(text.substring(cursor)))
        sb.append("</body></html>")
        return sb.toString()
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.isEmpty()) return emptyList()
        val out = mutableListOf<IntRange>()
        var cur = ranges[0].first to ranges[0].last
        for (r in ranges.drop(1)) {
            if (r.first <= cur.second + 1) {
                cur = cur.first to maxOf(cur.second, r.last)
            } else {
                out += cur.first..cur.second
                cur = r.first to r.last
            }
        }
        out += cur.first..cur.second
        return out
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun parseColor(hex: String, default: Color): Color = try {
        Color.decode(hex)
    } catch (e: Exception) {
        default
    }

    private fun blend(a: Color, b: Color, aWeight: Double): Color = Color(
        (a.red * aWeight + b.red * (1 - aWeight)).toInt().coerceIn(0, 255),
        (a.green * aWeight + b.green * (1 - aWeight)).toInt().coerceIn(0, 255),
        (a.blue * aWeight + b.blue * (1 - aWeight)).toInt().coerceIn(0, 255),
    )

    companion object {
        const val COL_TIME = 0
        const val COL_PIDTID = 1
        const val COL_TAG = 2
        const val COL_LEVEL = 3
        const val COL_MESSAGE = 4
        const val COLUMN_COUNT = 5

        private val PALETTE = arrayOf(
            JBColor(0x1A73E8, 0x8AB4F8),
            JBColor(0x188038, 0x81C995),
            JBColor(0xA50E0E, 0xF28B82),
            JBColor(0x8430CE, 0xC58AF9),
            JBColor(0xE37400, 0xFDD663),
            JBColor(0x00838F, 0x78D9EC),
            JBColor(0x3367D6, 0xAECBFA),
            JBColor(0x7627BB, 0xD7AFFA),
        )
    }
}
