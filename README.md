# EventCat

**中文** | [English](#english)

在 Android Studio 里像 Logcat 一样实时查看和过滤系统 **events buffer**（`adb logcat -b events`）的插件。原生 Logcat 窗口只读 main/system/crash，不读 events，这个插件补上这个缺口。

## 功能

- 实时流式读取 events buffer（`threadtime,descriptive`，事件名可读）；启动即回放最近 200 条历史，避免事件稀疏时面板空白
- 仿 Logcat 排版：顶部单行 = 设备下拉 + 宽过滤框 + Start/Stop/Pause/Clear/Refresh + Auto-scroll；表格列 Time | PID-TID | Event | Level | Message，无列头
- Level 按级别着色（D 绿 / I 青 / W 黄 / E 红）；Event 列同事件同色；背景恒为 IDE 底色，深色主题下不会出现刺眼白块
- 设备选择：自动枚举 `adb devices`，可选「All devices」或只看某一台（多设备时按 serial 加 `-s`）；adb 路径自动探测，也可在 Settings 里手填
- 过滤：`tag:` / `line:`（整行匹配）/ `message:` / `pid:` / `tid:` / `level:` / `age:`，支持 `~` 正则、`-` 取反、`&` / `|` / 括号
- 过滤框输入联想：弹出候选键，↑↓ 选择、Enter/Tab 补全、Esc 关闭
- 表格复制：单击选中单元格，`Ctrl+C` 复制该单元格；右键菜单可复制整行（原始日志）、单元格、全部结果
- 高亮：事件名稳定着色 + 过滤词片段高亮 + 可配置整行高亮规则（Settings → Tools → EventCat）
- 暂停/继续（暂停只停显示，数据继续收集）；环形缓冲（默认 5 万行）+ 120ms 批量刷新；多标签页；导出当前缓冲

## 过滤语法示例

```
tag:screen_toggled                 只看开关屏事件
line:screen_toggled                整行匹配（含 tag + 参数）
line~:.*lock.*sample.*             整行正则
message:notification               内容含 notification
tag~:am_.* & message:foo           正则 + 与
-tag:dvm_lock_sample               排除锁采样
level:W                            警告及以上
age:5m                             最近 5 分钟
```

## 目录结构

```
src/main/kotlin/com/eventcat/
  EventLogMessage.kt           一行日志的解析（含数字 tag 兼容）
  AdbLogcatReader.kt           adb 子进程 + 后台读取线程
  AdbHelper.kt                 adb 探测 + 设备枚举
  filter/LogFilter.kt          过滤语法解析 + 高亮词提取
  FilterCompleter.kt           过滤框输入联想
  TableCopySupport.kt          单元格/整行/全部复制
  EventLogTableModel.kt        表格模型
  EventLogTableCellRenderer.kt 着色渲染
  EventCatPanel.kt             单标签页 UI + 控制 + 批量刷新
  EventCatTabManager.kt        多标签页管理
  EventCatToolWindowFactory.kt 工具窗口注册
  actions/                     菜单入口
  settings/                    持久化设置 + Settings 页
```

## 构建

需要 JDK 21（Android Studio 自带 JBR 即可）和 Gradle 8.8。用 Gradle Wrapper：

```bash
./gradlew buildPlugin
```

产物：`build/distributions/EventCat-1.0.0.zip`

> 国内构建环境若官方源不通，可在 `settings.gradle.kts` / `build.gradle.kts` 里把仓库指向阿里云镜像。`build.gradle.kts` 里的 `local("C:/Program Files/Android/Android Studio")` 需改成你本机 Android Studio 路径；`instrumentCode` 被禁用是因为本机 JBR 不信任 JetBrains AWS 代理证书，本插件无需要字节码增强的 Java 持久化组件，不影响运行，网络正常的机器可移除该禁用。

## 安装

Android Studio → `Settings` → `Plugins` → 齿轮图标 → `Install Plugin from Disk...` → 选择 zip → 重启 IDE。
打开方式：`View` → `Tool Windows` → `EventCat`，或 `Tools` → `EventCat`。

## 已知限制

- 高亮规则的颜色/开关已持久化，但 Settings 页目前只暴露 adb 路径/缓冲/自动滚动；要编辑规则列表可直接改 `EventCatSettings.highlightRules`
- 切换设备下拉框后需 Stop + Start 才会用新设备重启流
- 未做崩溃/进程启停标记、双击跳源码、分屏

---

<a name="english"></a>

## English

An Android Studio plugin that streams and filters the Android system **events buffer** (`adb logcat -b events`) like the built-in Logcat. Stock Logcat only reads main/system/crash buffers — this plugin fills the gap.

### Features

- Real-time streaming of events buffer with `threadtime,descriptive` (readable event names); replays the last 200 historical lines on start so the panel isn't empty for sparse events
- Logcat-style layout: a single top row with device selector + wide filter field + Start/Stop/Pause/Clear/Refresh + Auto-scroll; table columns Time | PID-TID | Event | Level | Message with no visible header
- Level colored by severity (D green / I cyan / W yellow / E red); stable per-event coloring; background always follows the IDE theme — no glaring white blocks in dark mode
- Device selection: auto-enumerates `adb devices`, choose "All devices" or a single serial (`-s`); adb path auto-detected or configurable in Settings
- Filters: `tag:` / `line:` (whole-line match) / `message:` / `pid:` / `tid:` / `level:` / `age:`, with `~` regex, `-` negation, `&` / `|` / parentheses
- Filter input autocomplete: suggestion popup, ↑↓ to navigate, Enter/Tab to accept, Esc to dismiss
- Table copy: click to select a cell, `Ctrl+C` copies it; right-click menu copies the whole line (raw log), the cell, or all results
- Highlighting: stable event-name colors, filter-term highlight, configurable whole-row rules (Settings → Tools → EventCat)
- Pause/resume (pauses display only, data keeps collecting); ring buffer (50k lines) with 120ms batched UI refresh; multiple tabs; export buffer to file

### Build

Requires JDK 21 (Android Studio's bundled JBR works) and Gradle 8.8. Use the wrapper:

```bash
./gradlew buildPlugin
```

Output: `build/distributions/EventCat-1.0.0.zip`

> If official repositories are unreachable, point the repositories in `settings.gradle.kts` / `build.gradle.kts` to a mirror. Replace `local("C:/Program Files/Android/Android Studio")` in `build.gradle.kts` with your own Android Studio path. `instrumentCode` is disabled due to a local JBR trust issue with JetBrains' proxy certificate; this plugin has no Java persistence components needing bytecode instrumentation, so it's safe to re-enable on a machine with proper network.

### Install

Android Studio → `Settings` → `Plugins` → gear icon → `Install Plugin from Disk...` → select the zip → restart.
Open via `View` → `Tool Windows` → `EventCat`, or `Tools` → `EventCat`.

### Known limitations

- Highlight rules are persisted but the Settings page currently only exposes adb path / buffer size / auto-scroll; edit `EventCatSettings.highlightRules` directly to change rules
- Switching the device dropdown requires Stop + Start to restart the stream on the new device
- No crash/process-lifecycle markers, click-to-source, or split view yet
