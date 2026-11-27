package com.eventcat.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil
import com.intellij.util.xmlb.annotations.Property
import com.intellij.util.xmlb.annotations.XCollection

/** EventCat 的持久化设置（高亮规则、adb 路径等）。 */
@State(name = "EventCatSettings", storages = [Storage("eventcat.xml")])
class EventCatSettings : PersistentStateComponent<EventCatSettings> {

    var adbPath: String = "adb"
    var bufferLimit: Int = 50_000
    var autoScroll: Boolean = true

    @get:Property(surroundWithTag = false)
    @get:XCollection(style = XCollection.Style.v2)
    // 默认不启用整行高亮规则，避免开箱就被染色；需要时在 eventcat.xml 或 Settings 里配置。
    var highlightRules: MutableList<HighlightRule> = mutableListOf()

    override fun getState(): EventCatSettings = this

    override fun loadState(state: EventCatSettings) {
        XmlSerializerUtil.copyBean(state, this)
        // 迁移：关闭早期版本内置的浅色整行规则，避免在深色主题下出现刺眼色块
        this.highlightRules.forEach { rule ->
            if (rule.keyword in LEGACY_LIGHT_DEFAULTS && rule.colorHex.uppercase() in LEGACY_LIGHT_COLORS) {
                rule.enabled = false
            }
        }
    }

    companion object {
        private val LEGACY_LIGHT_DEFAULTS = setOf("screen_toggled", "dvm_lock_sample", "anr")
        private val LEGACY_LIGHT_COLORS = setOf("#E8F5E9", "#FFF3E0", "#FFEBEE")

        fun getInstance(): EventCatSettings =
            ApplicationManager.getApplication().getService(EventCatSettings::class.java)
    }
}

data class HighlightRule(
    var keyword: String = "",
    var colorHex: String = "#E8F5E9",
    var enabled: Boolean = true,
    var regex: Boolean = false,
)
