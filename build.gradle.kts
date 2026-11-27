plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.2.10"
    id("org.jetbrains.intellij.platform") version "2.1.0"
}

group = "com.eventcat"
version = "1.0.0"

repositories {
    maven { url = uri("https://maven.aliyun.com/repository/public") }
    mavenCentral()
    intellijPlatform {
        localPlatformArtifacts()
        intellijDependencies()
    }
}

dependencies {
    intellijPlatform {
        // 使用本机 Android Studio 作为平台，避免下载数百 MB 的 IDE
        local("C:/Program Files/Android/Android Studio")
        bundledPlugin("com.intellij.java")
        instrumentationTools()
    }
    testImplementation("junit:junit:4.13.2")
}

kotlin {
    jvmToolchain(21)
}

// 本机环境的 JetBrains AWS 代理证书不被 JBR 信任，instrumentCode 无法下载 ant-tasks。
// 本插件没有需要字节码增强的 Java 持久化组件，禁用该步骤不影响运行。
tasks.named("instrumentCode") {
    enabled = false
}

intellijPlatform {
    pluginConfiguration {
        id = "com.eventcat"
        name = "EventCat"
        version = project.version.toString()
        description = "View and filter Android system events buffer (logcat -b events) inside Android Studio."
        changeNotes = "Initial version: real-time events buffer viewer with key-value/regex filters, highlighting, pause and multi-tab."
        ideaVersion {
            sinceBuild = "261"
            untilBuild = "261.*"
        }
    }
    buildSearchableOptions = false
}

tasks {
    withType<JavaCompile> {
        options.encoding = "UTF-8"
    }
    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions {
            freeCompilerArgs.add("-Xjvm-default=all")
        }
    }
}
