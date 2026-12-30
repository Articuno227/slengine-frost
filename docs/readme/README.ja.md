# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · [ES](README.es.md) · [FR](README.fr.md) · [PT](README.pt.md) · [TR](README.tr.md) · **JA** · [ZH](README.zh.md)

『ブロスタ』（Brawl Stars）のランク戦におけるドラフトを支援する、[Slengine](https://github.com/Slesta21/slengine-ios) の非公式・実験的な Android 向けフォークです。

## 機能

- 自分用と味方用の個別のピック提案、検証済みの提案に基づくチームプラン、順位付きの候補一覧。
- 個人の好みとプロフィール上のトロフィーから推定したブロウラーへの慣れを考慮した提案。トロフィー数を実力とはみなしません。
- ドラフト待機中にコンパクト表示へ切り替わる Frost オーバーレイ、任意で利用できる Material You の配色、ドラフト診断機能。
- [再現可能なベンチマーク](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/android-app/benchmarks/recognition/README.md) に基づいて最適化された画面認識。

## スクリーンショット

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.3 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.3 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.3 — settings"></a>
</p>

*デモデータのスクリーンショット.*

## 開発状況

**1.3：** フォーク所有者向けの非公開テスト版 · [CI](https://github.com/Articuno227/slengine-frost/actions/runs/52745075986)。一般公開版はまだありません。

[開発ノート](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/DEVELOPMENT.md) · [ランク戦データ](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/DATA.md) · [本家向け認識性能改善パッチ](https://github.com/Articuno227/slengine-frost/tree/upstream/vision-performance)

Android 8 以降対応。Live モードには画面キャプチャと他のアプリの上に表示する権限が必要です。ゲーム内の判断や操作はプレイヤー自身が行います。

## クレジット

オリジナルの Slengine：**[Slesta](https://github.com/Slesta21/slengine-ios)** · サーバー：[Slesdrafts](https://slesdrafts.com)  
フォーク所有者：**Articuno227** · AI 支援開発：**Dottie（OpenAI の ChatGPT）**

[ライセンス](../../LICENSE)：非公開でのテストと本家への貢献は許可されています。改変版の一般公開には著作者の書面による許可が必要です。Supercell とは無関係の非公式ファンプロジェクトです。
