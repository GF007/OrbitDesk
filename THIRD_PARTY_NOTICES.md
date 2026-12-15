# Orbit Desk · 第三方组件说明

## ARM64 远程桌面组件

以下组件由各自的开发者和贡献者维护。原生构建脚本下载指定版本的上游源代码，校验归档哈希，并将许可文本复制到应用资源目录。

| 组件 | 上游项目 | 随应用提供的许可文本 |
| --- | --- | --- |
| FreeRDP 和 WinPR 3.34.2 | [FreeRDP 项目及贡献者](https://github.com/FreeRDP/FreeRDP/tree/3.34.2) | [FreeRDP-WinPR.txt](OrbitDesk/app/src/main/assets/licenses/FreeRDP-WinPR.txt) |
| OpenSSL 3.5.10 | [OpenSSL 项目及贡献者](https://github.com/openssl/openssl/tree/openssl-3.5.10) | [OpenSSL.txt](OrbitDesk/app/src/main/assets/licenses/OpenSSL.txt) |

本项目提供 [JNI 接口](bridge/rdp.c)、[原生依赖构建脚本](native-build/Build.ps1) 与[链接脚本](Link-Rdp.ps1)。两份上游许可位于 APK 内的 `assets/licenses/` 目录。

## 空间应用与构建工具

- 空间界面使用 PICO Spatial SDK 6.3.4。PICO 互联是独立安装的应用，Orbit Desk 通过系统应用入口打开它。
- Kotlin、AndroidX、Compose 及 PICO SDK 依赖可在 [Gradle 版本目录](OrbitDesk/gradle/libs.versions.toml) 和 [应用构建文件](OrbitDesk/app/build.gradle.kts) 中核对。
- 工程包含 [Gradle Wrapper 8.13](https://github.com/gradle/gradle/tree/v8.13.0) 及其启动脚本。上游提供 [Gradle 许可说明](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE)。
