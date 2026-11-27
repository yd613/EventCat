package com.eventcat

import com.intellij.openapi.diagnostic.Logger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 管理一条 `adb logcat -b events` 子进程，后台逐行读取并放入队列。
 * 消费方（Tool Window）定时从 [queue] 批量取行刷新 UI，避免每来一行就重绘。
 */
class AdbLogcatReader(
    private val adbPath: String,
    private val deviceSerial: String?,
    private val queue: LinkedBlockingQueue<EventLogMessage>,
    private val onState: (State, String) -> Unit,
) {
    private val log = Logger.getInstance(AdbLogcatReader::class.java)
    private val running = AtomicBoolean(false)
    private var process: Process? = null
    private var thread: Thread? = null

    enum class State { STARTED, STOPPED, FAILED }

    val isRunning: Boolean get() = running.get()

    fun start() {
        if (running.get()) return
        val cmd = mutableListOf(adbPath)
        if (!deviceSerial.isNullOrBlank()) {
            cmd += listOf("-s", deviceSerial)
        }
        cmd += listOf("logcat", "-b", "events", "-v", "threadtime,descriptive")

        try {
            // 先回放最近若干条历史，避免事件稀疏时面板长时间空白
            replayRecent(cmd.drop(1))
            process = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            running.set(true)
            onState(State.STARTED, cmd.joinToString(" "))
            thread = Thread({ readLoop() }, "EventCat-adb-reader").apply { isDaemon = true; start() }
        } catch (e: Exception) {
            log.warn("Failed to start adb logcat", e)
            onState(State.FAILED, e.message ?: e.toString())
        }
    }

    /** 用 `adb ... logcat -b events ... -d -t N` 把最近的事件先灌入队列。失败静默忽略。 */
    private fun replayRecent(argsWithoutAdb: List<String>) {
        try {
            val dumpCmd = mutableListOf(adbPath)
            dumpCmd += argsWithoutAdb
            dumpCmd += listOf("-d", "-t", REPLAY_LINES.toString())
            val p = ProcessBuilder(dumpCmd).redirectErrorStream(true).start()
            // 最多等 3 秒，设备忙时不阻塞启动
            if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                p.destroy()
                return
            }
            p.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val parsed = EventLogMessage.parse(line) ?: return@forEach
                    if (queue.size < QUEUE_CAPACITY) queue.offer(parsed)
                }
            }
        } catch (e: Exception) {
            log.info("history replay skipped: ${e.message}")
        }
    }

    private fun readLoop() {
        val p = process ?: return
        try {
            BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { reader ->
                while (running.get()) {
                    val line = reader.readLine() ?: break
                    val parsed = EventLogMessage.parse(line) ?: continue
                    // 队列有界，防止 UI 卡顿时无限堆积
                    if (queue.size < QUEUE_CAPACITY) queue.offer(parsed)
                }
            }
        } catch (e: Exception) {
            if (running.get()) {
                log.warn("adb logcat reader stopped", e)
                onState(State.FAILED, e.message ?: e.toString())
            }
        } finally {
            if (running.getAndSet(false)) {
                onState(State.STOPPED, "reader exited")
            }
        }
    }

    fun stop() {
        if (running.getAndSet(false)) {
            process?.destroy()
            try {
                process?.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            process = null
            onState(State.STOPPED, "stopped by user")
        }
    }

    fun restart() {
        stop()
        start()
    }

    companion object {
        private const val QUEUE_CAPACITY = 20_000
        private const val REPLAY_LINES = 200
    }
}
