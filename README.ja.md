# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · 日本語 · [한국어](README.ko.md)

Brawl Stars のランク戦ドラフト向け [Slengine](https://github.com/Slesta21/slengine-ios) の独立した非公式 Android フォークです。

## 機能
- 3 人のブロウラーによる早期チーム案と、各枠に最大 2 つの互換性のある代替案。自分と味方への個別の提案。
- コンパクトな2列の Frost オーバーレイ、Material You、移動するカードの認識、再設定可能な権限画面。
- 最終準備では勝率と味方3人全員の狙う相手・避ける相手・援護の助言を表示。Frost は既定で90%、透過タップの透明度40%を修正し、試合中の一度だけの最小化も選択可能。
- ランク戦データの可逆圧縮、認識処理の最適化、高速な CI。
- 任意の手動試合メモと集計された性能測定。端末内のみ、既定では無効、明示的な同意が必要。

## 状況
**[1.9 — 最新の公開リリース](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest)。** 自動テスト1,102件成功（既存の4件をスキップ）。1.9の実機検証は未実施です。

**1.9:** 手動バックアップ・復元、開始カウントダウン後の一度だけの最小化（既定で有効）、確認付きの任意の端末内結果ヒント、相手が不明なイベントでの暫定マップ推奨。イベント補正は考慮しません。

[1.9 のソースコード](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## プレビュー
バージョン 1.9 の CI で生成したデモ画面であり、実際の試合ではありません。
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## 利用とプライバシー
Android 8 以上。Live には画面キャプチャとオーバーレイ権限が必要です。プレイヤーが手動で判断します。同一の成功したドラフト GET リクエストは最大 5 分間再利用され、プロフィールと認識のキャッシュは端末内に残ります。手動更新のみ。追加のポーリング、スクリーンショット送信、試合結果の自動記録はありません。

## クレジット
[Slesta による Slengine](https://github.com/Slesta21/slengine-ios) の非公式フォーク。Slengine API は [slesdrafts.com](https://slesdrafts.com)。
フォーク所有者：**Articuno227** · AI 支援開発：**Dottie と Astra (ChatGPT, by OpenAI)**。
[ライセンス](LICENSE)：Slesta の書面による許可およびその条件に従って公開できます。Frost の不具合は Slengine ではなく [当リポジトリ](https://github.com/Articuno227/slengine-frost/issues) へ報告してください。Supercell の承認を受けていない非公式ファンプロジェクトです。

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
