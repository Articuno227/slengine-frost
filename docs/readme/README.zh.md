# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · [ES](README.es.md) · [FR](README.fr.md) · [PT](README.pt.md) · [TR](README.tr.md) · [JA](README.ja.md) · **ZH**

面向 Brawl Stars 排位选秀的独立 Android 分支（Android 8+）。

## 功能

分别为自己和队友推荐英雄、队伍阵容建议、Frost 悬浮层及 Material You。Live 需要屏幕捕获和悬浮窗权限；游戏内所有决定均由玩家手动完成。

## 截图

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*Slengine Frost 1.4 使用演示数据的真实应用界面。*

## 状态

**1.4：** 私有测试候选版，非最终版本，尚未公开发布 APK。2026 年 12 月 30 日，Slesta 在其所规定条件下书面同意发布。发布前须通过测试，由所有者在真实手机上验证安装、更新、悬浮层及完整选秀流程，并批准发布该 APK 原文件。 [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## 条件

仅使用现有 GET API 与缓存，不增加轮询、批量或后台请求。遇 429 停止，遇 503 暂停五分钟。无广告、支付、付费功能或以捐赠换取优势的机制。不新增跟踪或上传截图。

进行中的选秀仍使用服务器 GET 请求。相同的成功响应在内存中复用最多五分钟（32 条记录，非持久化）。保存的个人资料以及内置或缓存的识别资源存放在设备上。手动刷新取代赛后自动轮询和后台数据刷新；暂时不能自动获取大厅的精确 Elo。不进行自动刷新循环。

## 致谢与支持

[Slesta 开发的 Slengine](https://github.com/Slesta21/slengine-ios) 的非官方分支。Slengine API 由 [slesdrafts.com](https://slesdrafts.com) 提供。

Slengine Frost 由 **Articuno227** 制作。[请在此报告 Frost 的问题](https://github.com/Articuno227/slengine-frost/issues)，而非向 Slengine 报告。

[许可证](../../LICENSE) · AI 辅助开发：Dottie (ChatGPT, OpenAI)。非官方粉丝项目，未经 Supercell 认可。
