## 瞬摘 SignalDigest 0.1.0

首个公开版本，包含主应用与 HyperOS AI 键独立伴生触发器两个安装包。

- 独立伴生触发包「一键瞬摘」（`dev.finall.signaldigest.trigger`）与主包 `signature` 权限广播联动，适配 HyperOS「设置 → AI键 → 单击AI键 → 打开应用」直接绑定
- 支持 Accessibility 视图树文字/外链提取、无障碍 `takeScreenshot` 截图与 4 秒「+ 补抓一屏」悬浮胶囊，同时支持系统分享接入
- 支持 OpenAI 兼容接口、OpenCode 套餐（Go / Zen，自动携带 `x-opencode-session` 请求头及 400 参数降级重试）、Google Gemini 多模态提炼，以及无 Key 本地规则提炼与 GitHub README 自动补全
- 采用「待读清仓」工作流：点进详情自动标记已读（底部支持手动撤回），「合辑」页仅汇总当前未读积压并支持一键清仓；支持星标、Markdown 导出与 FTS4 + LIKE 中英文搜索

系统要求：Android 13 及以上（请同时下载并安装 `SignalDigest-0.1.0.apk` 与 `SignalDigest-Trigger-0.1.0.apk`）。
