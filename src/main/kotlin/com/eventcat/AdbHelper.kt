package com.eventcat

import com.intellij.openapi.diagnostic.Logger
import java.io.File

/** adb 探测与设备枚举。*/
object AdbHelper {
    private val log = Logger.getInstance(AdbHelper::class.java)

    data class Device(val serial: String, val label: String)

    /** 解析出的 adb 路径；找不到返回 null。*/
    fun findAdb(configured: String? = null): String? {
        val candidates = mutableListOf<String>()
        configured?.takeIf { it.isNotBlank() && it != "adb" }?.let { candidates += it }
        System.getenv("ANDROID_HOME")?.let { candidates += "$it/platform-tools/adb.exe"; candidates += "$it/platform-tools/adb" }
        System.getenv("ANDROID_SDK_ROOT")?.let { candidates += "$it/platform-tools/adb.exe"; candidates += "$it/platform-tools/adb" }
        // Windows 上 IDE 的 PATH 往往不含 adb，补几个常见位置
        candidates += listOf(
            "D:/ADB/platform-tools-latest-windows/platform-tools/adb.exe",
            "${System.getProperty("user.home")}/AppData/Local/Android/Sdk/platform-tools/adb.exe",
            "C:/adb/adb.exe",
        )
        // PATH 扫描
        (System.getenv("PATH") ?: "").split(File.pathSeparator).forEach { dir ->
            candidates += "$dir/adb.exe"
            candidates += "$dir/adb"
        }
        return candidates.map { it.replace('/', File.separatorChar) }
            .firstOrNull { File(it).isFile() }
    }

    /** 执行 `adb devices`，返回在线设备列表。失败时返回空列表 + 错误信息。*/
    fun listDevices(adbPath: String): Result<List<Device>> = try {
        val proc = ProcessBuilder(adbPath, "devices")
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        proc.waitFor()
        val devices = output.lineSequence()
            .map { it.trim() }
            .filter { it.endsWith("\tdevice") || it == "device" }
            .mapNotNull { line ->
                val serial = line.substringBefore('\t')
                if (serial.isBlank()) null else Device(serial, describeDevice(serial, output))
            }
            .toList()
        Result.success(devices)
    } catch (e: Exception) {
        log.warn("Failed to list adb devices", e)
        Result.failure(e)
    }

    private fun describeDevice(serial: String, fullOutput: String): String {
        // adb devices -l 才有型号，这里简单返回 serial + 连接类型提示
        return serial
    }
}
