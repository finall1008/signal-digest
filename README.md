# 瞬摘 SignalDigest

面向 HyperOS 的端侧 AI 瞬摘与待读清仓工具：在刷到长文、教程、工具仓库或出行攻略时，通过物理 AI 键一按抓取屏幕视图树与截图并由多模态模型（或本地规则引擎）提炼为高信噪比笔记，攒起来随时在「合辑」中一键汇总与清仓。

## 核心特性

- **物理 AI 键瞬时触发**：独立伴生触发包「一键瞬摘」（`dev.finall.signaldigest.trigger`），可直接在 HyperOS「设置 → AI键 → 单击AI键 → 打开应用」中绑定，触发时通过 `signature` 权限保护的显式广播唤醒主应用后即刻退出，不打断当前阅读。
- **双路无感捕获 + 补抓胶囊**：结合 Accessibility 视图树提取（含 URL / GitHub 仓库 / 包名 / CLI 命令 / 价格识别）与 Android 11+ 无障碍 `takeScreenshot`（免 `MediaProjection` 录屏弹窗）；触发后右侧边缘悬停 4 秒「+ 补抓一屏」胶囊，方便顺手续收评论区或下一页。
- **多引擎提炼与 OpenCode 支持**：支持 OpenAI 兼容接口、OpenCode 套餐（Go / Zen，自动生成并附带符合 `^ses_[0-9a-f]{64}$` 规范的 `x-opencode-session`、`x-opencode-client` 与 `User-Agent`，并在遇到不支持 `response_format` 的模型时自动降级重试）与 Google Gemini；未配置 API Key 或接口异常时自动回落至本地规则提炼。
- **待读清仓闭环**：
  - 新收录默认未读；点进详情页即自动记为已读（详情页底部仍支持手动标回未读）；
  - 「合辑」页仅基于当前未读条目按主题跨来源去重汇总，支持一键将本批未读全部标为已读清仓；
  - 长期备查内容支持星标与 FTS4 + `LIKE` 混合中英文全文检索。

## 安装与配置

系统要求：**Android 13 及以上**。在 [Releases](../../releases) 同时下载安装以下两个 APK：

1. `SignalDigest-<version>.apk`（主应用 `dev.finall.signaldigest`）
2. `SignalDigest-Trigger-<version>.apk`（伴生触发入口 `dev.finall.signaldigest.trigger`，应用名「一键瞬摘」）

配置步骤：

1. 在系统无障碍设置中开启「SignalDigest 瞬摘捕获服务」；
2. 若手机开启了 HMA（Hide My Applist）等应用列表隐藏模块，请对 `dev.finall.signaldigest.trigger` 放行 `dev.finall.signaldigest`；
3. 前往系统「设置 → AI键 → 单击AI键 → 打开应用 → 选择应用」，绑定橙色闪电图标「一键瞬摘」；
4. 打开 `SignalDigest` 右上角设置选择模型协议（OpenAI 兼容 / OpenCode 套餐 / Gemini），填入 Base URL、API Key 与模型名称（留空则纯本地规则运行）。

## 构建

环境：JDK 21、Android SDK Platform 37.2、Build Tools 37.0.0。

```bash
./gradlew :app:assembleDebug :trigger:assembleDebug
```

正式签名支持以下两种方式（均未配置时自动回退 debug 签名）：

- 环境变量：`RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`；
- 根目录 `keystore.properties`：`storeFile`、`keyAlias`、`keychainService`、`keychainAccount`（密码从 macOS 钥匙串读取）。

## 发布

推送 `v<versionName>` 标签即可触发 GitHub Actions：运行 `:app:testDebugUnitTest`，分别构建并校验 `:app` 与 `:trigger` 的签名 Release APK 及 `.sha256` 文件后发布到 GitHub Releases。签名材料保存于仓库 Secrets：`RELEASE_JKS_BASE64`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_PASSWORD`、`RELEASE_KEY_ALIAS`。

## 许可

GPL-3.0。界面组件 `TeakUI` 源自 [bdFun](https://github.com/QxTeak/bdFun)（GPL-3.0），底层毛玻璃与组件依赖 [Miuix](https://github.com/miuix-kotlin-multiplatform/miuix)（Apache-2.0），组件来源清单见 `TeakUI/README.md`。
