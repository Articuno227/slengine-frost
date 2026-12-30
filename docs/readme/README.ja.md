# Slengine Frost ❄️

[EN](../../README.md) · [UK](README.uk.md) · [DE](README.de.md) · [PL](README.pl.md) · [ES](README.es.md) · [FR](README.fr.md) · [PT](README.pt.md) · [TR](README.tr.md) · **JA** · [ZH](README.zh.md)

Brawl Stars のランク戦ドラフト向け独立 Android フォーク（Android 8 以上）。

## 機能

自分と味方への個別のおすすめ、チーム編成の提案、Frost オーバーレイ、Material You。Live には画面キャプチャとオーバーレイの権限が必要です。ゲーム内の判断はすべて手動です。

## スクリーンショット

<p align="center">
  <a href="../screenshots/live.jpg"><img src="../screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="../screenshots/overlay.jpg"><img src="../screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="../screenshots/settings.jpg"><img src="../screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*デモデータを使用した Slengine Frost 1.4 の実際の画面です。*

## 状況

**1.4：** 非公開のテスト候補版で、最終版ではありません。公開 APK はまだありません。2026年12月30日、Slesta は自身の条件に従うことを前提に書面で公開を許可しました。テスト合格、所有者による実機でのインストール・アップデート・オーバーレイ・一連のドラフトの確認、およびその APK 自体の承認後にのみ公開します。 [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## 条件

既存の GET API とキャッシュのみを使用し、追加のポーリング、大量リクエスト、バックグラウンドリクエストは禁止。429 では停止し、503 では5分間待機します。広告、支払い、有料機能、特典と引き換えの寄付はなし。新しいトラッキングやスクリーンショットのアップロードは行いません。

進行中のドラフトでは引き続きサーバーへの GET を使用します。同一の成功応答はメモリ内で最大5分間再利用します（32件、永続化なし）。保存済みプロフィールと同梱またはキャッシュ済みの認識リソースは端末内に保存します。対戦後の自動ポーリングとバックグラウンドでのデータ更新は手動更新に置き換え、一時的にロビーの正確な Elo は自動取得できません。自動更新ループはありません。

## クレジットとサポート

[Slesta による Slengine](https://github.com/Slesta21/slengine-ios) の非公式フォーク。Slengine API は [slesdrafts.com](https://slesdrafts.com) が提供しています。

Slengine Frost の開発者は **Articuno227** です。[Frost の不具合はこちらへ報告してください](https://github.com/Articuno227/slengine-frost/issues)。Slengine には報告しないでください。

[ライセンス](../../LICENSE) · AI による開発支援：Dottie (ChatGPT, OpenAI)。非公式ファンプロジェクトであり、Supercell の承認は受けていません。
