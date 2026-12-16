# Orbit Desk

在 PICO Space Pro 的空间窗口中使用 Windows 远程桌面。客户端采用 Kotlin、PICO Spatial SDK 和 FreeRDP，Windows 端使用系统自带的远程桌面服务。

[下载 0.7.0 ARM64 APK](https://github.com/GF007/OrbitDesk/releases/download/v0.7.0-preview/OrbitDesk-0.7.0-pico-arm64.apk) · [更新说明](https://github.com/GF007/OrbitDesk/releases/tag/v0.7.0-preview) · [SHA-256 校验文件](https://github.com/GF007/OrbitDesk/releases/download/v0.7.0-preview/SHA256SUMS.txt) · [首个预览版](https://github.com/GF007/OrbitDesk/releases/tag/v0.6.1-preview)

**0.7.0-preview** 新增三屏环绕、按电脑保存的 Windows 缩放、顶栏快捷键和键鼠设置。已在 PICO 模拟器及独立 RDP 测试桌面验证。真机键鼠体验、跟随舒适度和 Windows 实际缩放仍需实机确认。

## 开始使用

1. 在 PICO Space Pro 上安装对应的 ARM64 APK。可先选「体验桌面」，无需输入 Windows 账户。
2. 确认目标电脑已启用远程桌面并允许该账户登录。异地使用时，确保头显可通过获准的 VPN 访问目标电脑。
3. 输入电脑地址、用户名和 Windows 账户密码。首次连接请核对电脑证书，密码默认仅本次使用。
4. 接回已有桌面时，点「连接」下方的屏数和分辨率，选择与原来相同的屏数、每屏分辨率和 Windows 缩放。例如单屏 2560 × 1440、125% 可选「单屏 → 1440p → 125% → 应用」。每台已保存的电脑各自记住缩放。「自动」交给 Windows 决定，远程会话可能与实体屏比例不同。

「记住密码」仅适合个人头显。首次成功显示远程桌面后，应用才会在本机加密保存密码，使用 Android Keystore 管理密钥。取消勾选或删除电脑资料可移除保存的密码。能够操作已解锁头显的人也能发起连接。

## 桌面与输入

- **空间办公**　支持 Windows 虚拟桌面快捷操作、精确点选、两点拖放、放大阅读和隐藏桌面。
- **多屏**　选「布局 → 显示布局」。主屏在左，扩展屏向右并排。支持连续双屏、独立双窗和三屏并排。三屏推荐每屏 1920 × 1080，总像素上限为 8,294,400。服务器未确认分屏时保留整张桌面。跨屏拖动优先选连续视图。
- **空间位置**　三屏默认微弧。选「布局 → 空间位置 → 环绕」让两侧朝向摆放时的头部位置。「两侧联动」同步调大小，「两侧高度」在中心线附近吸附。「躺倒模式」跟随头部，「固定在此」停在最后位置。回到「显示布局」选「保存布局」即可在下次匹配时恢复。空间位置的调整不会更改 Windows 分辨率。保存的是屏幕组合和相对布局，不记录房间坐标或每个 Windows 应用的位置。
- **窗口与快捷键**　「布局 → 窗口排列」可左右贴靠、移至相邻屏幕或切换窗口。顶栏「＋」可以命名并录制快捷键，最多 6 个按钮，每个最多 6 步。只在主动录制时收集支持的组合键和功能键。普通文字不录入，系统保留键可能被拦截。
- **指针与专注**　「更多 → 鼠标设置」可切换纵向滚动方向和辅助指针。默认反转纵向滚轮、隐藏应用附加的指针。「键鼠专注」限制远程画面的输入来源。PICO 系统级眼动、手势和窗口焦点仍由系统管理，可用面板中的「打开 PICO 系统设置」手动调整。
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
