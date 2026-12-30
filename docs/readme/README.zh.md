# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · [ES](README.es.md) · [FR](README.fr.md) · [PT](README.pt.md) · [TR](README.tr.md) · [JA](README.ja.md) · **ZH**

[Slengine](https://github.com/Slesta21/slengine-ios) 的非官方、实验性 Android 分支，用于辅助《荒野乱斗》（Brawl Stars）排位赛的英雄选择。

## 功能

- 分别为自己和队友提供选人建议，展示基于已验证建议的团队选人计划及按排名排列的备选英雄。
- 结合个人偏好以及依据账号奖杯数据估计的英雄熟悉程度提供建议，不将奖杯数量等同于技术水平。
- Frost 悬浮窗在等待选人时采用紧凑模式，支持可选的 Material You 配色及选人诊断。
- 优化后的画面识别，并提供[可复现的性能基准测试](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/android-app/benchmarks/recognition/README.md)。

## 截图

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.3 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.3 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.3 — settings"></a>
</p>

*演示数据截图.*

## 状态

**1.3：** 仅供分支所有者私人测试的预览版 · [CI](https://github.com/Articuno227/slengine-frost/actions/runs/52745075986)。目前尚无公开发布版本。

[开发说明](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/DEVELOPMENT.md) · [排位数据](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/DATA.md) · [面向上游项目的识别性能补丁](https://github.com/Articuno227/slengine-frost/tree/upstream/vision-performance)

支持 Android 8 及以上系统。Live 模式需要屏幕捕获和悬浮窗权限。游戏中的决策和操作均由玩家手动完成。

## 致谢

原版 Slengine：**[Slesta](https://github.com/Slesta21/slengine-ios)** · 服务端：[Slesdrafts](https://slesdrafts.com)  
分支所有者：**Articuno227** · AI 辅助开发：**Dottie（OpenAI 的 ChatGPT）**

[许可证](../../LICENSE)：允许私人测试和向上游项目贡献；公开分发修改后的版本需要获得原作者的书面许可。本项目为非官方爱好者项目，与 Supercell 无任何关联。
