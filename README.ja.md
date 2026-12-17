# salasasa_for_minecraft ドキュメント

[简体中文](README.md) | [English](README.en.md) | [日本語](README.ja.md)

## プロジェクト概要

**salasasa_for_minecraft** へようこそ！

Salasasa for Minecraft は、Minecraft 内で多彩な麻雀ルールを楽しめる麻雀卓 MOD です。ローカル対戦だけでなく、リモートサーバーに接続してのオンライン対局にも対応しています。国標麻雀（MCR）・リーチ麻雀・四川麻雀など複数のルールと数十種類のカスタム設定を備え、Salasasa のサンプルサーバーへの接続機能をあらかじめ搭載しています。SFM サーバー仕様に準拠した独自サーバーを構築したり、リポジトリをフォークして二次開発したりすることで、友人同士で好きなルールやオリジナルルールを Minecraft 上で遊ぶこともできます。

ダウンロード：

- Salasasa 公式ダウンロードページ：[https://salasasa.cn/minecraft-download](https://salasasa.cn/minecraft-download)（Minecraft 1.21.1 Fabric MOD、クライアント・サーバー共通）

コミュニティ（プレイヤー・サーバー管理者・観戦者すべて大歓迎です！）：

- Salasasa for Minecraft プレイヤー QQ グループ：`1136412504`

## 主な機能

1. ローカルの Minecraft ワールド内で、国標麻雀・リーチ麻雀・三人リーチ麻雀（三麻）・四川血戦到底・血流成河・換三張・青雀・虹雀など多彩なルールでの対局が可能です。今後も `open_mahjong_unity` に実装されている数十種類の麻雀ルールを順次追加予定です。

![ローカル 3D 対局](docs/features/01-local-3d-gameplay.jpg)

2. リモートサーバーに接続することで、別の Minecraft サーバーにいる友人や、Web 2D・Android・Steam、さらには将来の VRChat クライアントなど Minecraft 以外のプレイヤーともクロスプラットフォームで同卓できます。公式のサンプルサーバーを提供しているほか、独自のクロスサーバー環境を構築したい方向けに、次のセクションで導入手順を案内しています。

![クロスプラットフォーム オンラインロビー](docs/features/02-online-rooms.jpg)

3. 競技モード・カジュアルモードなど複数の対局モードに対応しています。競技モードでは Minecraft サーバー上で自分の手牌を任意に公開でき、カジュアルモードでは全員の手牌が公開され、麻雀卓も自由に撤去できます。

さらに、ツモ切りロバート・牌効率ロバート・高性能ロバートといった複数強度の AI ボットを搭載しています。ローカル対局ではいつでもボットの追加・削除が可能で、途中着席して引き継ぐことも、4 体のボット同士の自動対局を観戦することもできます。

![ボット設定とローカルルーム画面](docs/features/03a-waiting-room-bots.jpg)
![カジュアルモードの公開手牌観戦](docs/features/03b-casual-open-hands.jpg)

4. 段位戦マッチング・牌譜再生・クイック操作・充実した設定パネルを備え、各ルールごとに専門的なオプションを細かく調整できます。Minecraft の中でありながら、独立した麻雀プラットフォームに匹敵する機能性を体験できます。

![段位戦マッチング](docs/features/04a-ranked-match.jpg)
![牌譜再生と対局設定](docs/features/04b-game-settings.jpg)
![ルーム作成パネル](docs/features/04c-riichi-room-config.jpg)

5. **Satori 麻雀卓**を収録しており、リーチ麻雀 AI モデル「Satori」と 1 人または複数人で練習対局を行えます。本 MOD の 3D 麻雀卓は Satori AI の作者様より提供されたものです。

![Satori 麻雀卓の準備画面](docs/features/05-satori-table.jpg)

6. 麻雀卓の染色・外観カスタマイズに対応しています。ゲーム内の染料を使って卓のマット色を自由に変更できるほか、設定画面から手牌スタンドの角度・形状、鳴き操作 UI（雀魂式 / 天鳳式）、鳴き・和了時の光エフェクトなどを調整できます。

![染色された 3D 麻雀卓のバリエーション](docs/features/06-table-dye-appearance.jpg)

## インストールと導入方法

- **動作環境**：Minecraft `1.21.1`、Fabric Loader `0.19.5` 以上、Java `21`。
- **Fabric API**：配布用 `.jar` に Fabric API `0.116.18+1.21.1` が同梱されているため、別途インストールする必要はありません。
- **導入手順**：`salasasa_for_minecraft_<version>.jar` をランチャーへドラッグ＆ドロップするか、クライアントおよびサーバーの `mods/` フォルダに配置して起動してください。
- **クラフトレシピ**：Salasasa 麻雀卓は任意の木材の階段 4 個を上下左右に配置し、周囲を任意の木材で囲んでクラフトします。Satori 麻雀卓は Salasasa 麻雀卓とレッドストーンダスト 1 個を組み合わせてクラフトできます。

## プロジェクト説明

### 1. open_mahjong_unity と独自クロスサーバーの構築

本プロジェクトは `open_mahjong_unity` エコシステムの一部であり、MOD 内の Salasasa サーバーは `open_mahjong_unity` のサンプルサービスです。OMU プロジェクトの詳細は以下の通りです。

`open_mahjong_unity` は Unity / Python-FastAPI 製のオープンソース麻雀プラットフォーム（MIT ライセンス・無料）で、PC / Android / iOS のクロスプレイに対応しています。世界中のあらゆる麻雀ルールへの対応と、プレイヤー自身による自由なルールカスタマイズを目指しています。

- GitHub リポジトリ：[https://github.com/xelnagamiao/open_mahjong_unity](https://github.com/xelnagamiao/open_mahjong_unity)
- Web 版：[https://salasasa.cn](https://salasasa.cn)
- Steam ストアページ：[https://store.steampowered.com/app/4565740/Salasasa/](https://store.steampowered.com/app/4565740/Salasasa/)
- Salasasa テスト QQ グループ：`906497522` ｜ 開発交流グループ：`1084537740`
- Discord：[https://discord.gg/RqvxDDgdFH](https://discord.gg/RqvxDDgdFH)
- **独自クロスサーバーの構築**：独自のクロス Minecraft / クロスプラットフォーム麻雀サーバーを運用する場合は、[open_mahjong_server](https://github.com/xelnagamiao/open_mahjong_unity) をバックエンドとしてデプロイし、MOD 内のカスタムサーバー接続画面にアドレスを入力してください。Minecraft 専用サーバーを素早く立ち上げたい場合は、[tools/distribution/compose.yaml](tools/distribution/compose.yaml) を参照してください。

### 2. スポンサー・支援

<img src="docs/sponsor.png" alt="サーバー支援（Alipay / WeChat）" width="360" />

サーバー運営をご支援いただける場合は、上の QR コードよりお願いいたします。

### 3. 今後の目標

`open_mahjong_unity` は今後も開発を継続し、最終的に世界 300 種類以上の麻雀ルールへの対応を目指しています。

`salasasa_for_minecraft` は将来的に中国象棋・囲碁・闘獣棋・ブリッジなど数十種類のボードゲーム・カードゲーム MOD を制作し、統合 MOD パックとして Minecraft 内で世界中の定番テーブルゲームを遊べる環境と、景品と交換できるポイントショップの実現を目指しています。

- [Boardgames for Minecraft](https://github.com/xelnagamiao/boardgames_for_minecraft) では囲碁・五目並べ・シャンチー（中国象棋）・チェス・将棋に対応しており、2 人対局・観戦・大盤解説板機能を提供しています。
- [Broadcast for Minecraft](https://github.com/xelnagamiao/broadcast_for_minecraft) では連結可能なスクリーンによる麻雀卓・棋盤・大盤解説板のリアルタイム中継や、カメラ映像による会場中継に対応しています。

## クレジットとライセンス

麻雀卓デザイン：[satori-mahjong](https://github.com/liereyy2/satori-mahjong)（本プロジェクトはこちらの麻雀卓をベースに開発されています。心より感謝いたします！）

本 MOD のソースコードには **MIT ライセンス** が適用されます（詳細はルートディレクトリの [LICENSE](LICENSE) を参照）。上流・サードパーティ製素材および一部権利留保アセットにはそれぞれの原著作者表記とライセンス条項が適用され、MIT ライセンスは直接適用されません（詳細は [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) を参照）。鳴き音声のクレジットは **VOICEVOX:四国めたん** です。音声の利用・再配布の際は付属のクレジットと利用規約を必ず保持してください。

- **プロジェクトライセンス**：ルートディレクトリの [LICENSE](LICENSE)（MIT ライセンス）
- **鳴きボイス**：VOICEVOX:四国めたん — [credits.txt](src/main/resources/assets/satori_mahjong/sounds/calls/credits.txt) および [license-voicevox.txt](src/main/resources/assets/satori_mahjong/sounds/calls/license-voicevox.txt) を参照
- **麻雀牌効果音**：Satori Mahjong プロジェクトにより独自合成された牌接触音 — [credits.txt](src/main/resources/assets/satori_mahjong/sounds/tiles/credits.txt) を参照
- **フォント・字形素材**：Noto Sans CJK（Google Corporation）、SIL Open Font License 1.1 — [NOTO-FONT-LICENSE.txt](src/main/resources/NOTO-FONT-LICENSE.txt) を参照
- **プレイヤーアバターおよび花牌素材**：[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) を参照

*最終更新：2026年12月7日 · dev ver 0.0.9.0*
