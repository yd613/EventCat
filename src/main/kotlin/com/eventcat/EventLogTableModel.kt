package com.eventcat

import javax.swing.table.AbstractTableModel

/** 表格数据模型。列仿照 Android Studio Logcat：时间 | PID-TID | Tag | Level | Message。 */
class EventLogTableModel(
    private var rows: List<EventLogMessage> = emptyList(),
) : AbstractTableModel() {

    private val columns = arrayOf("Time", "PID-TID", "Event", "Level", "Message")

    override fun getRowCount(): Int = rows.size
    override fun getColumnCount(): Int = columns.size
    override fun getColumnName(column: Int): String = columns[column]

    override fun getValueAt(rowIndex: Int, columnIndex: Int): Any? {
        if (rowIndex !in rows.indices) return null
        val m = rows[rowIndex]
        return when (columnIndex) {
            EventLogTableCellRenderer.COL_TIME -> m.timestamp.substring(6) // HH:mm:ss.SSS
            EventLogTableCellRenderer.COL_PIDTID -> "${m.pid}-${m.tid}"
            EventLogTableCellRenderer.COL_TAG -> m.tag
            EventLogTableCellRenderer.COL_LEVEL -> m.priority.toString()
            EventLogTableCellRenderer.COL_MESSAGE -> m.message
            else -> null
        }
    }

    fun getMessageAt(row: Int): EventLogMessage? = rows.getOrNull(row)

    fun setRows(newRows: List<EventLogMessage>) {
        rows = newRows
        fireTableDataChanged()
    }

    fun appendRows(newRows: List<EventLogMessage>) {
        if (newRows.isEmpty()) return
        val start = rows.size
        rows = rows + newRows
        fireTableRowsInserted(start, rows.size - 1)
    }
}
