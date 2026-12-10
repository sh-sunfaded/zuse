# Zuse（Scala 3 実装）

正しいドイツ語を1行ずつ解釈・実行する対話型処理系 Zuse の Scala 3 実装です。
言語学の実験プロジェクトであり、研究論文「正しいドイツ語を実行する」に対応します。実装言語は研究の手段であり、Rust 実装から Scala 3 への置換の経緯と根拠は `ZUSE_SCALA_ORDER.md` §1 にまとめています。
仕様は `ZUSE_SCALA_ORDER.md`。範囲は **Phase 0＋1** のみです（Phase 2 以降は未実装）。

## 必要環境

- JDK 17 以上（JDK 21 で確認）。JDK 24 以降では、Scala 標準ライブラリ由来の `sun.misc.Unsafe` に関する警告が stderr に出ます。応答（stdout）には影響しません
- sbt 2.x（`project/build.properties` で 2.0.12 を指定）
- Scala 3.9.0（sbt が取得）

依存は upickle（JSON）、scopt（CLI）、munit（テスト）、sbt-wartremover（lint）だけです。

## ビルドとテスト

```bash
sbt compile
```

```bash
sbt testFull
```

キャッシュを消してから全テストを流すときは、次のように実行します。

```bash
sbt "clean; testFull"
```

- sbt 2 の `test` は差分実行（testQuick）です。全テストを必ず流すときは `testFull` を使います。
- sbt 2 はシンクライアントで動くことがあります（`entering thin client` と表示される）。この場合、`sbt clean testFull` のように並べたコマンドは1つのコマンドとして送られ、構文エラーになります。複数のコマンドを1回で実行するときは、`;` で区切って全体を引用符で囲んでください。
`scalacOptions` は `-Werror -deprecation -feature -unchecked` で、警告が1つでも出るとビルドが失敗します。
core は `wartremoverErrors ++= Warts.unsafe`（＋`MutableDataStructures`）でコンパイルします。

## 実行

起動スクリプト `./zuse` を build.sbt の独自タスクで生成します（sbt プラグインは使いません）。

```bash
sbt cli/zuseSkript
```

```bash
./zuse --datei tests/sessions/phase1.zuse
```

```bash
printf 'Der Hund jagt die Katze.\nJagt der Hund die Katze?\nEnde.\n' | ./zuse
```

sbt から直接実行することもできます。

```bash
sbt "cli/run --datei tests/sessions/phase0.zuse"
```

### オプション

| オプション | 意味 |
|---|---|
| `--datei <pfad>` | バッチ実行。行頭の `> ` を除去し、空行は飛ばす。stdout には応答だけを出す |
| `--trace` | 7段トレース `[Morphologie] [Struktur] [Makros] [Rollen] [Skopus] [DRS] [Inferenz]` を stderr に出す（`Rollen` 以降は質問文のときだけ） |
| `--offen` | 開世界。根拠なしの質問に `Nein.` ではなく `Ich weiß es nicht.` と答える |

`--datei` を省くと REPL になります（プロンプトなし、パイプ入力前提）。`Ende.` で `Auf Wiedersehen.` を出して終了します。
`Zeig jeden Schritt.` でもトレースを切り替えられます。

## 仕様と設計

- 仕様書（発注書）: [`ZUSE_SCALA_ORDER.md`](ZUSE_SCALA_ORDER.md) — 自足した1ファイル。目的・背景、技術スタック、言語制約、設計原則9つのマッピング、応答形式、受け入れ基準、セッション資産（付録A）、Scala 3 文法リファレンス（付録B）を収録
- 設計原則の要点: 唯一の公開入口 `interpretiere`、全段階 `Either`（例外禁止）、応答はドイツ語のみ、`sealed trait Fehler` の12エラーコード、マクロは宣言的データのみ、決定論性（`TreeMap`/`TreeSet` のみ・乱数/時間API禁止）
- フェーズ: Phase 0（基本文・事実・質問・命令）＋ Phase 1（規則・SLD・否定・NAF・Belnap四値・スコープ・従属節・Dativ・前置詞）を実装済み。Phase 2（DRS照応・ドンキー文・省略・所有冠詞・複数形・V1-Konditional）以降は未実装
- 受け入れセッション: `tests/sessions/` の `.zuse` と `.erwartet` は追記のみ。出力はバイト一致で検証します

## 構成

```
zuse/
├── build.sbt                 core / cli の2プロジェクト、zuseSkript タスク
├── project/                  sbt 2.0.12、sbt-wartremover
├── tests/sessions/           受け入れセッション（追記のみ）
├── zuse-core/
│   ├── src/main/resources/lexikon.json   語彙（実行可能コードなし）
│   └── src/main/scala/zuse/
│       ├── Zuse.scala        唯一の公開入口 interpretiere(zeile, wissen)
│       ├── Tokenizer.scala   字句分割
│       ├── Morphologie.scala lexikon.json の読み込み（ujson を手で走査）と形態解析
│       ├── Tfs.scala         素性構造・単一化・項と置換
│       ├── Satztyp.scala     V2 / V1 / W疑問 / 前置従属節 / 命令の判定
│       ├── Parser.scala      句構造・命令文・Definiere
│       ├── Makro.scala       マクロ展開（不変の Kontext を受け渡す）
│       ├── Qlf.scala         量化子付き論理形式とスコープ読み
│       ├── Drs.scala         DRS 表示
│       ├── Semantik.scala    事実・規則の登録
│       ├── Inferenz.scala    SLD 導出（深さ上限 100）・証明木
│       ├── Antwort.scala     応答文字列（ドイツ語はすべてここ）・Berechne
│       ├── Fehler.scala      12 個のエラーコード（sealed trait）
│       └── Wissen.scala      状態を持つ唯一のクラス（var はここだけ）
└── zuse-cli/
    └── src/main/scala/zuse/cli/Main.scala   scopt による入出力だけ
```

処理は `Tokenizer → Morphologie → Satztyp/Parser → Makro → Semantik / Inferenz → Antwort` の順に流れます。
各段は `Either[Fehler, X]` を返し、例外は使いません。トレースは常に組み立て、表示するかどうかは cli が決めます。

## テスト

| テスト | 場所 | 内容 |
|---|---|---|
| `SessionsTest` | cli | 別 JVM で `zuse.cli.Main --datei` を起動し、stdout が `.erwartet` とバイト一致・3回同一。`--trace`・REPL の `Ende.`・`--offen` も確認 |
| `DeterminismusTest` | core | `interpretiere` で同じセッションを2回流し、応答列が同一かつ `.erwartet` と一致 |
| `KonventionenTest` | core | `zuse-core/src/main/scala` の文字列リテラルとコメントを除いたコードを単語境界つきで走査し、`throw`・`null`・`asInstanceOf`・`Random`・`currentTimeMillis`・`nanoTime`・`mutable.Map`・`mutable.Set`・`HashMap` などが無いことを確認 |
| ほか | core | エラーコードと文言、数詞の往復、形態解析、構文解析 |

## 実装上の決定

以前の Rust 実装（このリポジトリの履歴にあります）から移した際、次の点を改めました。

- **エラー時の状態**: 文の処理が途中でエラーになったとき、Wissen を一切変更しません。
- **トレース**: トレースは1行ごとに破棄します。オフの間の分を後からまとめて出すことはありません。
- **Definiere した動詞の述語名**: 3人称単数形（例 `kocht`）を述語名にします。
- **W質問の応答**: 目的語のない応答でも語の間の空白は1つです。
- **前置詞句の格**: 前置詞の支配格を素性に入れます（E301 の文言に反映）。

## ライセンス

MIT（`LICENSE` 参照）
