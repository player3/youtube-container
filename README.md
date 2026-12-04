# YouTube TV AdFree

[![Build APK](https://github.com/player3/youtube-container/actions/workflows/build-apk.yml/badge.svg)](https://github.com/player3/youtube-container/actions/workflows/build-apk.yml)

![YouTube TV AdFree](artwork/branding/youtube-tv-banner-imagegen.png)

面向 Android TV 的非官方 YouTube 网页播放器，使用 Android WebView 加载 YouTube 的电视界面，支持遥控器操作、广告过滤、SponsorBlock、后台播放和画质偏好设置。

本项目与 YouTube、Google、NVIDIA 无隶属或合作关系，也不是 YouTube TV 付费直播服务的官方客户端。相关商标归其各自所有者所有。

## 功能

- **电视操作**：适配方向键与确认键，长按返回键或按菜单键打开设置。
- **广告过滤**：网络请求规则、页面元素过滤及播放器响应清理；支持自定义规则和规则订阅。
- **SponsorBlock**：按所选分类跳过社区标记的赞助、片头等片段。
- **画质偏好**：自动、720p、1080p、1440p、2160p；优先选择不超过目标的可用画质。
- **高清能力适配**：通过 Android 解码器能力补充电视网页的尺寸、帧率与码率探测，修复 WebView 忽略扩展 MIME 参数造成的高帧率格式缺失。
- **后台播放**：可选前台媒体服务与媒体按键控制。
- **电视桌面资源**：包含应用图标、自适应图标和 Android TV 横幅。

## 支持与验证范围

- 最低系统：Android 7.0 / API 24。
- 主要实测设备：NVIDIA SHIELD Android TV，Android 11，系统 WebView 129。
- 已在该设备上实测 VP9 **1920×1080@60** 和 **3840×2160@60** 视频解码播放。

实际清晰度受视频源、系统 WebView、设备解码器和网络影响；上述验证不表示所有设备均支持 4K、HDR 或所有编码。YouTube 页面变化也可能影响广告过滤和播放器接口。

## 构建

需要 JDK 17、Android SDK（Android 34 平台）和可访问依赖仓库的网络。项目包含 Gradle Wrapper，首次构建会下载 Gradle 和所需依赖。

```bash
git clone https://github.com/player3/youtube-container.git
cd youtube-container
```

用 Android Studio 打开项目并设置 SDK，或者在本机创建不提交到 Git 的 `local.properties`：

```properties
sdk.dir=/path/to/Android/sdk
```

```bash
./gradlew :app:assembleDebug
```

构建结果：`app/build/outputs/apk/debug/app-debug.apk`。

## GitHub Actions 自动打包

[Build APK 工作流](https://github.com/player3/youtube-container/actions/workflows/build-apk.yml) 会在以下情况下运行：

- 推送到 `main` 分支或推送 `v*` 标签。
- 向 `main` 提交 Pull Request。
- 在 Actions 页面选择 **Build APK → Run workflow** 手动触发。

工作流会设置 Java 17、Node.js 22 和 Android SDK，执行 Kotlin/JavaScript 测试，随后生成 Debug APK。无需配置 GitHub Secrets。

运行成功后，打开对应运行记录，在页面下方 **Artifacts** 下载 `youtube-tv-adfree-debug-运行编号`。解压后包含：

- `youtube-tv-adfree-debug-提交短哈希.apk`：可直接安装的调试版。
- `SHA256SUMS.txt`：APK 的 SHA-256 校验值。
- `output-metadata.json`：包名、版本等构建信息。

APK 产物保留 30 天，测试报告保留 14 天。测试失败时也会尝试上传已生成的报告；APK 仅在测试与构建均成功后上传。

CI 使用运行器生成的调试签名，与本机 APK 或其他运行器生成的签名可能不同。签名不一致时无法直接覆盖安装，卸载旧版后安装会清除其应用数据。需要长期稳定覆盖升级时，应配置单独的正式签名流程；请勿将私钥提交到仓库。

## 安装到电视

在电视上开启开发者选项和网络调试，并在首次连接时允许电脑调试。替换下面的地址为你自己电视的局域网 IP：

```bash
adb connect TV_IP:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

调试版包名为 `com.youtubecontainer.tv.debug`，正式构建包名为 `com.youtubecontainer.tv`。应用不包含代理配置，使用前需确保电视能够访问 YouTube。

## 使用

1. 在电视应用列表中打开 **YouTube TV AdFree**。
2. 扫码登录 YouTube，或以访客身份观看。
3. 长按返回键约 650 毫秒，或按菜单键，打开设置。
4. 在设置中调整过滤规则、SponsorBlock 分类、后台播放和首选画质。

画质选项只能从该视频实际提供、设备能够播放的格式中选择。画质偏好设为“自动”时，由 YouTube 自行调整。

## 测试

```bash
./gradlew :app:testDebugUnitTest
node --test app/src/test/js/media_capabilities.test.cjs
```

JavaScript 回归测试需要 Node.js 18 或更新版本；它不是运行 Android 应用的依赖。

## 项目结构

```text
app/src/main/java/       Android UI、WebView、规则引擎与服务
app/src/main/assets/js/  页面注入、广告过滤与播放增强脚本
app/src/main/assets/rules/ 内置过滤规则
app/src/test/           Kotlin 与 JavaScript 测试
artwork/branding/       图标与横幅原始素材
```

## 隐私与第三方服务

本项目没有自建账号或统计后端。YouTube 登录与播放由 WebView 中的 YouTube 页面处理。启用 SponsorBlock 后，会向其服务发送视频 ID 的 SHA-256 前缀及分类查询；规则订阅会访问配置的订阅地址。详情见 [PRIVACY.md](PRIVACY.md) 和 [THIRD_PARTY.md](THIRD_PARTY.md)。

## 贡献

欢迎提交 Issue 和 Pull Request。反馈播放问题时请注明设备型号、Android/WebView 版本、视频公开链接、可选画质和复现步骤；日志中请移除账号、Cookie、Token 等个人信息。

## 许可证

本项目原创源码采用 [MIT License](LICENSE)。第三方库、规则数据、服务和商标仍遵循其各自条款。
