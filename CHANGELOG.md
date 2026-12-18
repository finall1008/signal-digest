## 瞬摘 SignalDigest 0.1.1

本次更新聚焦详情页排版修复、信息信噪比清理与通用长文抓取增强：

- **修复顶栏长标题溢出**：为 `TeakTopBar` / `DetailScreen` 顶栏小标题增加单行省略（`maxLines = 1` + `TextOverflow.Ellipsis`）及左右按钮安全区避让，避免标题换行并与返回键、操作圆钮重叠
- **彻底移除「避坑」模块**：全链路移除详情页、列表卡片、Prompt、解析器、本地兜底与 Markdown 导出中的 `caveats` / 避坑冗余文案，保留 SQLite 既有列兼容以便无缝覆盖安装
- **零平台特判的通用长文抓取增强**：
  - 无障碍提取放开滚动/WebView 容器内垂直屏外正文采集，同时按水平边界剔除相邻 ViewPager 页签，提高遍历深度/节点与送模字数上限
  - 按控件类型过滤纯按钮/图标的短无障碍描述（如「搜索正文」「更多选项」「作者头像」），并自动识别浏览器地址栏无协议 URL
  - 后台外链补全从仅限 GitHub 扩展为通用 HTML 正文抽取，遇到反爬或登录墙时自动静默回退视图树

系统要求：Android 13 及以上（请覆盖安装 `SignalDigest-0.1.1.apk`；若此前已安装伴生触发器，可同步更新 `SignalDigest-Trigger-0.1.1.apk`）。

---

## 瞬摘 SignalDigest 0.1.0

首个公开版本，包含主应用与 HyperOS AI 键独立伴生触发器两个安装包。

- 独立伴生触发包「一键瞬摘」（`dev.finall.signaldigest.trigger`）与主包 `signature` 权限广播联动，适配 HyperOS「设置 → AI键 → 单击AI键 → 打开应用」直接绑定
- 支持 Accessibility 视图树文字/外链提取、无障碍 `takeScreenshot` 截图与 4 秒「+ 补抓一屏」悬浮胶囊，同时支持系统分享接入
- 支持 OpenAI 兼容接口、OpenCode 套餐（Go / Zen，自动携带 `x-opencode-session` 请求头及 400 参数降级重试）、Google Gemini 多模态提炼，以及无 Key 本地规则提炼与 GitHub README 自动补全
- 采用「待读清仓」工作流：点进详情自动标记已读（底部支持手动撤回），「合辑」页仅汇总当前未读积压并支持一键清仓；支持星标、Markdown 导出与 FTS4 + LIKE 中英文搜索
