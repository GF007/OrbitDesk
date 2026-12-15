# Orbit Desk

在 PICO Space Pro 的空间窗口中使用 Windows 远程桌面。客户端采用 Kotlin、PICO Spatial SDK 和 FreeRDP，Windows 端使用系统自带的远程桌面服务。

[首个预览版 v0.6.1-preview](https://github.com/GF007/OrbitDesk/releases/tag/v0.6.1-preview) · [直接下载 ARM64 APK](https://github.com/GF007/OrbitDesk/releases/download/v0.6.1-preview/OrbitDesk-0.6.1-pico-arm64.apk) · [SHA-256 校验文件](https://github.com/GF007/OrbitDesk/releases/download/v0.6.1-preview/SHA256SUMS.txt)

## 开始使用

1. 在 PICO Space Pro 上安装 Release 中的 APK。可先选「体验桌面」，无需输入 Windows 账户。
2. 确认目标电脑已启用远程桌面并允许该账户登录。异地使用时，确保头显可通过获准的 VPN 访问目标电脑。
3. 输入电脑地址、用户名和 Windows 账户密码。首次连接请核对电脑证书，密码默认仅本次使用。
4. 接回已有桌面时，尽量沿用原来的屏幕数量和分辨率。进入桌面后可在「布局」中切换单屏、连续双屏或独立双窗，保存并恢复常用视图。

「记住密码」仅适合个人头显。首次成功显示远程桌面后，应用才会在本机加密保存密码，使用 Android Keystore 管理密钥。取消勾选或删除电脑资料可移除保存的密码。能够操作已解锁头显的人也能发起连接。

## 桌面与输入

- **空间办公**　支持 Windows 虚拟桌面快捷操作、精确点选、两点拖放、放大阅读和隐藏桌面。
- **双屏**　支持主屏在左、副屏在右的等尺寸布局。跨屏拖动优先使用连续双屏。当前最多两屏，总像素上限为 8,294,400。空间窗的最终位置由 PICO OS 管理。
- **键鼠**　通过 RDP 操作电脑时，建议把蓝牙键鼠直接配对到头显。需要使用工位原有键鼠时，可通过「电脑键鼠 · PICO 互联」打开官方应用。对同一台电脑发起 RDP 登录可能中断互联的键鼠控制。

## 构建

开发环境使用 JDK 21、Android SDK 35、Gradle Wrapper 8.13 和 PICO Spatial SDK 6.3.4。设置 `ANDROID_HOME`，或在 `OrbitDesk/local.properties` 中指定本机 SDK 路径。首次构建需要能够访问工程配置的依赖仓库。

在仓库根目录打开 PowerShell，运行以下命令。

```powershell
Set-Location OrbitDesk
.\gradlew.bat :app:assemblePreview :app:testPreviewUnitTest :app:lintPreview
```

APK 输出到 `OrbitDesk/app/build/outputs/apk/preview/app-preview.apk`。预览版关闭应用调试，使用构建机的 Android 开发签名。其他机器生成的签名可能无法覆盖安装已发布的预览版。请勿将签名私钥提交到仓库。

| 目录 | 内容 |
| --- | --- |
| [OrbitDesk](OrbitDesk/) | Android 应用、空间界面、输入处理、布局与 JVM 测试 |
| [bridge](bridge/) | Kotlin 与 FreeRDP 之间的 JNI 接口 |
| [native-build](native-build/) | FreeRDP 与 OpenSSL 构建脚本 |

应用工程已包含 [ARM64 原生库](OrbitDesk/app/src/main/jniLibs/arm64-v8a/liborbitrdp.so)，通常可直接用 Gradle 构建。需要重编原生库时，在 Windows 上准备 Android NDK 27.2.12479018、CMake、Ninja、WSL Ubuntu 24.04，检查脚本开头的工具路径后，从仓库根目录运行 `./native-build/Build.ps1`。脚本会调用 [Link-Rdp.ps1](Link-Rdp.ps1) 链接原生库。

## 第三方组件

安装包包含 [FreeRDP / WinPR 3.34.2](OrbitDesk/app/src/main/assets/licenses/FreeRDP-WinPR.txt) 和 [OpenSSL 3.5.10](OrbitDesk/app/src/main/assets/licenses/OpenSSL.txt) 的许可文本。PICO 互联由 PICO 独立提供。

构建依赖及对应上游地址见[第三方组件说明](THIRD_PARTY_NOTICES.md)。
