# Zuse Scala 3 版 実装発注書（Claude 向け）

この文書は、既存の Rust 実装（repo `sh-sunfaded/zuse`, branch `main`）を **Scala 3 で書き直す**ための、Claude（LLM）向けの自足した発注書である。仕様書の Rust 固有の記述はすべて Scala 向けに置換済みである。**この文書単体と、既存 repo のセッション資産・語彙データだけで実装を完遂できること**を目指している。

---

## 1. 目的と背景

Zuse（仮称）は、正しいドイツ語の文を1行ずつ入力するとそのままプログラムとして解釈・実行する対話型処理系（REPL＋バッチ）である。内部は論理型プログラミング言語で、叙述文＝事実の追加、規則文＝ルール、疑問文＝SLD導出＋単一化による結論、命令文＝システム操作である。

これは**言語学の実験**であり、研究論文「正しいドイツ語を実行する」が本体である。実装言語は手段であり、今回の置換判断の根拠は以下のとおりである。

- Rust の「言語レベル強制」（clippy deny 等）は実質 lint＋運用レベルであり、Scala でも同等の制約（wartremover＋規約＋e2eテスト）で同等の担保ができる
- Zuse はアプリケーションロジック中心のシングルスレッド REPL であり、Rust 固有の優位（所有権検査・ゼロコスト性能・単一バイナリ・Kani 検証）はほぼ活きない
- Scala 3 の型システム（enum ADT・match types・パターンマッチ網羅性検査）は TFS/QLF/DRS/Horn節の中間表現モデリングに適する
- vibe coding 適性: LLM による Scala 生成はハイブリッド言語ゆえエラー率が低い（EMNLP 2026 実証）。付録の文法リファレンスに従うこと
- JVM エコシステムが使える

## 2. 成果物の全体像

sbt マルチプロジェクト構成（既存の cargo ワークスペース zuse-core/zuse-cli に相当）:

```text
zuse-scala/
  build.sbt                # ルート。sbt 2.x、scalaVersion 3.9.0 (LTS)
  project/plugins.sbt      # sbt-wartremover のみ追加を許可
  zuse-core/
    src/main/scala/zuse/
      Tokenizer.scala  Morphologie.scala  Tfs.scala  Satztyp.scala  Parser.scala
      Makro.scala      Qlf.scala          Drs.scala  Semantik.scala
      Wissen.scala     Inferenz.scala     Antwort.scala  Fehler.scala
      Zuse.scala       # 唯一の公開入口 interpretiere
    src/main/resources/lexikon.json   # 既存 repo の zuse-core/lexikon.json をそのままコピー
    src/test/scala/zuse/DeterminismusTest.scala
  zuse-cli/
    src/main/scala/zuse/cli/Main.scala   # REPL/バッチ入出力のみ。解析状態は持たない
    src/test/scala/zuse/cli/SessionsTest.scala
  tests/sessions/
    phase0.zuse  phase0.erwartet  phase1.zuse  phase1.erwartet   # 既存 repo からそのままコピー（付録Aと一致させる）
  README.md
```

ファイル名・識別子は既存実装と同じドイツ語名を使うこと（tokenizer / morphologie / tfs / satztyp / parser / makro / qlf / drs / semantik / wissen / inferenz / antwort / fehler）。パッケージは `zuse`（core）、`zuse.cli`（cli）。

## 3. 技術スタックと依存（これ以外禁止）

- **Scala 3.9.0 LTS、JDK 17 以上、sbt 2.x**
- 許可する外部依存のみ:
  - `com.lihaoyi:upickle` — lexikon.json の JSON パース専用
  - `com.github.scopt:scopt` — CLI 引数パース専用（手書きでもよい）
  - `org.scalameta:munit` — テスト専用（% Test）
  - sbt プラグイン `org.wartremover:sbt-wartremover` — 制約 lint 専用
- **それ以外のライブラリ（cats / zio / circe 等）は禁止**。標準ライブラリのみで書く
- コンパイラオプション: `-Werror`（警告ゼロを強制。Scala 3.9 では `-Xfatal-warnings` は非推奨エイリアスなので使わない。`-deprecation -feature -unchecked` も併用推奨）

## 4. 言語制約（設計原則⑤⑨の Scala での実現）

以下を **wartremover と規約とテスト** で担保する。違反はコンパイルエラーまたはテスト失敗になること。

```scala
// zuse-core の build.sbt
wartremoverErrors ++= Warts.unsafe ++ Seq(Wart.MutableDataStructures)   // Throw, Null, Var, AsInstanceOf, 可変構造 等（Warts.unsafe に MutableDataStructures は含まれないため追加）
```

加えて以下を規約とし、テストで検証する:

- `throw` / `try` / `catch` 禁止。全段階 `Either[Fehler, X]` で返す
- `null` 禁止。`Option` で代替
- `var` は **Wissen クラスのフィールドのみ許可**（`@SuppressWarnings` を付けて wartremover を局所解除する）。それ以外の `var` 禁止
- 可変コレクション禁止。連想容器は **`scala.collection.immutable.TreeMap` / `TreeSet` のみ**（順序は `Ordering` で定義）。`HashMap` 禁止。一覧は登録順の `List`/`Vector`
- `scala.util.Random`、`System.currentTimeMillis` / `nanoTime` 等の時間API禁止（grepテストで検出）
- `asInstanceOf` 禁止。パターンマッチで網羅させる
- 整数演算はオーバーフロー検査付き（`Math.addExact` 等の例外を投げるAPIは使わず、範囲を手で検査して `Either` で返す）
- デバッグ用 `println` は core に残さない（trace は stderr のみ、後述）

wartremover で検出できないもの（Random/時間/HashMap/throw の文字列）は、テストで `core/src` を走査して検出するテストを書くこと（§10 参照）。

## 5. 設計原則9つ → Scala での実現マッピング

| # | 原則 | Scala での実現 |
|---|------|----------------|
| ① | 文＝プログラム単位・唯一の入口 | `def interpretiere(zeile: String, wissen: Wissen): Either[Fehler, Antwort]`（Zuse.scala）。REPL も --datei もこの関数だけ呼ぶ |
| ② | 意味役割は語形が決める | TFS 単一化パスは語順非依存。語順最小対を e2e で固定 |
| ③ | 応答はドイツ語のみ | 応答文字列は Antwort.scala に局在 |
| ④ | trace 常時構築 | 各段は `(値, Spur)` を返す。`type Trace[A] = Either[Fehler, (A, Spur)]` 等の専用型を定義してもよい。全中間表現に toString を実装 |
| ⑤ | 全段階 Result・例外禁止 | `Either[Fehler, X]` 徹底。throw 禁止（wartremover） |
| ⑥ | 拒否より推論 | `sealed trait Fehler` + case class で全エラーコード（E100, E200, E201, E202, E210, E300, E301, E310, E400, E401, E500, E600 の12コード）を網羅。パターンマッチはコンパイラが網羅性検査する |
| ⑦ | 表層固定・内部精査 | 受け入れセッションは追記のみ |
| ⑧ | マクロは宣言的データ | `enum MacroTyp`（閉集合12型）＋ case class。upickle のマクロ派生は使わず `ujson.Value` を手でたどって読み、未知フィールドを拒否する |
| ⑨ | 決定論性 | TreeMap/TreeSet のみ、Random/時間禁止、e2e セッションで実証（2回実行同一・3回バイナリ実行同一テスト） |

## 6. アーキテクチャと型設計

パイプライン（各段に1ファイル）:

```
Tokenizer → Morphologie → Satztyp → Parser (TFS単一化) → Makro (束縛・展開) → QLF (ストレージ/スコープ) → DRS → Inferenz (SLD/NAF) → Antwort
```

型設計の指針:

- 中間表現（TFS / QLF / DRS / Horn節）は **enum（ADT）＋ case class** で表現。`match` の網羅性がコンパイル時に検査される
- `sealed trait Fehler` + `case class E100(text: String, position: Option[Int])` 等で全エラーコード。ユーザーには text のみ表示
- `case class Antwort(zeilen: List[String])`
- `final class Wissen` — 状態はすべてここに集約。フィールドは `TreeMap`/`TreeSet`/`List` のみ（`var` はここでのみ許可）: lexikon, fakten, regeln, individuen, zaehler, spur, trace, offen, letzteLesarten, letzterBeweis, erweiterungen
- 段間は中間表現を値渡し（case class は不変なので共有コストは参照のみ）。状態は Wissen に集約
- マクロ展開は6規則の固定計算（スロット束縛→条件併合→ストレージ→照応→極性→Hornコンパイル）。語順非依存

## 7. フェーズ計画（今回は Phase 0＋1 のみ）

- **Phase 0 (MVP)**: 現在形・Nom/Akk・V2/V1・正の事実・疑問・命令一式・trace・エラー。マクロ: Prädikat-Rahmen / Sortal / Referenz / Individuation / Eigenschaft / Modifikator / Meta
- **Phase 1**: Dativ・前置詞・従属節・Präteritum・規則・SLD・証明木と根拠・kein/nicht・陰性事実・NAF・スコープ（語順制御込み）・四値応答（Belnap）・--offen・`Zeig die Lesarten.`。マクロ: Universal / Negation / Pol / Kasus-Rahmen
- **スコープ外（実装禁止）**: Phase 2 以降 — DRS照応（代名詞・ドンキー文・省略・所有冠詞・複数形・V1-Konditional）、Phase 3 全般（分離動詞・受動・話法・Genitiv・属性形容詞・時制意味論・対比否定・genericity・Komposita・一般化量指定子）。ただし Phase 2 用の E401 と Anapher マクロ型は「型として定義するだけ」でよい（展開はしない）

## 8. 実行モデルと CLI

- 起動引数: `zuse [--trace] [--offen] [--datei <skript.zuse>]`
- `--datei`: バッチ実行。stdout は**応答のみ**（各入力行への応答行。叙述文・規則文は無出力）。入力行先頭の `> ` は除去。エラーが出ても後続行を処理しエラー文を1行出力
- `--trace`: 7段トレース `[Morphologie] [Struktur] [Makros] [Rollen] [Skopus] [DRS] [Inferenz]` を **stderr** へ（stdout は応答のみ。Rollen 以降の段は質問文のときだけ出す）。`Zeig jeden Schritt.` でも on/off、応答は `Ok.`
- `zuse` コマンドは sbt プラグインを追加せず、build.sbt の独自タスクで起動スクリプトを生成する
- `--offen`: 閉世界デフォルト（NONE→`Nein.`）を開世界（NONE→`Ich weiß es nicht.`）に切替
- REPL はプロンプトなし・パイプ入力前提。`Ende.` で `Auf Wiedersehen.` を出して終了
- cli は入出力のみ。core は一切例外を投げない

## 9. 応答形式の実装者定義（確定済み・変更禁止）

すべて deterministic（連想容器は TreeMap/TreeSet、一覧は登録順の List）。**応答文中の句点はすべて ASCII の `.`**（全角「。」は使わない）:

- `Zeig alle Fakten.`: 登録順に1行1文。既知個体は定冠詞で再文。種類事実 `Der Hund ist ein Hund.`、形容詞 `Der Hund ist müde.`、1項動詞 `Der Hund schläft.`、2項動詞 `Der Hund jagt die Katze.`、否定は文末 ` nicht`。0件は `Nichts.`
- `Zeig alle Regeln.`: 規則の quelle（登録時の入力文）を1行ずつ。0件は `Nichts.`
- `Zeig alles über <NP>.`: その個体を含む全事実を上記形式で。0件は `Nichts.`
- `Zeig den Beweis.`: 直前の質問の証明木を `|- <目標>` と `   Fakt: …` / `   Regel: …` の字下げ行で。証明なしなら `kein Beweis` を含む行のみ。未質問なら `Nichts.`
- `Zeig die Lesarten.`: `Standard: <標準読み> · Offen: <逆スコープ読み>`（一致時は `Standard: <読み>` のみ）。未設定なら `Nichts.`。論理式は変数を表層順に x,y,z,…、`∃x(hund(x) ∧ ∀y(katze(y) → jagt(x,y)))` 形式
- `Hilfe.`: 上記コマンド一覧を1行ずつ
- `Vergiss alles.` / `Zeig jeden Schritt.`: `Ok.`（`Definiere` 拡張語彙は保持）
- `Definiere …`: `Einverstanden.`（標準形のみ受理。動詞は規則活用を自動生成）
- `Berechne <式>.`: 結果を綴り字で返す（例: `Zweiundvierzig.`）。0除算は `Ich kann nicht durch null teilen.`、範囲外・オーバーフローは `Diese Zahl ist zu groß.`（E500）

## 10. 受け入れセッションとテスト要件

`tests/sessions/` の 4 ファイルは既存 repo からコピーし、**付録Aの内容と一致させること**。セッション資産は追記のみ。

テスト（MUnit）:

1. `SessionsTest`（cli）: `Test / fork := true` にし、別 JVM で `zuse.cli.Main --datei tests/sessions/phaseN.zuse` を実際に起動して stdout を取得し、`phaseN.erwartet` と**バイト一致**すること。かつ3回実行でバイト同一であること
2. `DeterminismusTest`（core）: 同一セッションを `interpretiere` で2回実行し応答列が同一。かつ phase0/phase1 の応答が `.erwartet` と一致
3. 制約走査テスト: `zuse-core/src/main/scala` を再帰的に読み、**文字列リテラルとコメントを除いたコード部分**に対して禁止パターン（`throw`, `null`, `asInstanceOf`, `scala.util.Random`, `currentTimeMillis`, `nanoTime`, `mutable.Map`, `mutable.Set`, `HashMap`）を**単語境界つき**（例: `\bnull\b`）で照合し、存在しないことを検証するテストを書く（wartremover で検出できないもの用）。応答文中のドイツ語の `null`（例: `Ich kann nicht durch null teilen.`）は禁止対象外

## 11. その他の確定事項

- SLD導出深さ上限は **100** 固定（ループ検出で E600 `Diese Frage führt zu einer zu langen Herleitung.`）
- 個体IDは「語頭の衝突しない最短接頭辞 + `_` + 連番」（Hund→`h_1`, Katze→`k_1`, Knochen→`kn_1`）
- Präteritumは意味論では現在形と同一視（`war` ≡ `ist`）。trace では入力どおり表示
- 疑問文は Wissen を変更しない。質問内の未知の定名詞句は質問ローカルに一時個体化＋種類条件を前提としてのみ使用
- 叙述文中の未知の定名詞句・不定名詞句は新規個体化し種類事実を登録（登録順: 定冠詞の自動個体化の種類事実 → 主事実 → 不定詞由来の種類事実）
- `denn` 根拠文: 事実は登録文（quelle）を小文字で開始、規則は包括文または陰性規則の quelle。種類事実は根拠に数えない。複数根拠は `, und ` で接続
- Belnap四値: TRUE は根拠単一なら `Ja.`、複数なら `Ja, denn …`。FALSE は常に `Nein, denn …`。BOTH は `Ja und nein.`＋正→負の順に各行。NONE は `Nein.`（`--offen` で `Ich weiß es nicht.`）
- W質問は完全文で応答し、複数個体は `und` で列挙。0件は `Nichts.`（was）/ `Niemand.`（wer/wen）
- エラーは E100, E200, E201, E202, E210, E300, E301, E310, E400, E401, E500, E600 の12コードを `sealed trait Fehler` の case class として持ち、ユーザーには text のみ表示（E610 は存在しない）

## 12. 成果物と受け入れ基準（すべて満たすこと）

- [ ] `sbt compile` が `-Werror` 下で警告ゼロ
- [ ] `sbt test` 全緑（§10 の3種すべて）
- [ ] wartremover 違反ゼロ
- [ ] 制約走査テストが緑（§10-3）
- [ ] `zuse --datei tests/sessions/phase0.zuse` と `phase1.zuse` の出力が付録Aの `.erwartet` とバイト一致
- [ ] README.md 同梱（ビルド・実行方法・構成説明）
- [ ] 既存 repo の `zuse-core/lexikon.json` と `tests/sessions/` 4ファイルをそのまま流用（改変禁止）

## 13. 推奨作業手順

1. M0: 骨格（build.sbt、wartremover設定、Zuse.scala の入口、Fehler.scala 全コード、Antwort.scala、空の Wissen）→ compile 緑
2. M1: Tokenizer → Morphologie（lexikon.json 読み込み）→ trace のみ
3. M2: Tfs → Satztyp → Parser（Phase 0 の文法）
4. M3: Makro → Semantik → Wissen → Inferenz → Antwort（Phase 0 の意味論）→ **phase0 セッション緑**
5. M4: Qlf（スコープ）→ Drs → kein/nicht・NAF・Belnap四値・規則・SLD・証明木・denn根拠・従属節・Dativ・前置詞 → **phase1 セッション緑**
6. M5: cli（Main.scala）、SessionsTest、DeterminismusTest、制約走査テスト、README

各段階で `sbt test` が緑であること。セッションは追記のみで、既存の期待出力を変えてはならない。

## 置き場所

このリポジトリ直下に `zuse-scala/` を新設する。既存の Rust 実装（`zuse-core/`, `zuse-cli/`）は一切変更しない。作業ブランチは `claude/brave-allen-ilo20b` とする。

---

## 付録A: 受け入れセッション資産（tests/sessions/ にこのとおり配置すること）

### phase0.zuse

```text
> Das ist ein Hund.
> Der Hund jagt die Katze.
> Jagt der Hund die Katze?
> Den Hund jagt die Katze.
> Jagt die Katze den Hund?
> Was jagt der Hund?
> Der Hund ist schnell.
> Ist der Hund schnell?
> Heute jagt der Hund die Maus.
> Was jagt der Hund?
> Berechne sechs mal sieben.
> Der Hund jagen die Katze.
> Die Katze beißt.
```

### phase0.erwartet

```text
Ja.
Ja.
Der Hund jagt die Katze.
Ja.
Der Hund jagt die Katze und die Maus.
Zweiundvierzig.
Das Subjekt „der Hund" und die Verbform „jagen" passen nicht zusammen.
Das Verb „beißen" braucht ein Akkusativobjekt.
```

### phase1.zuse

```text
> Jeder Hund bellt.
> Bellt der Hund?
> Kein Hund jagt die Maus.
> Jagt der Hund die Maus?
> Jagt der Hund das Nagetier?
> Der Hund jagt die Katze nicht.
> Jagt der Hund die Katze?
> Wenn ein Hund einen Knochen hat, dann ist der Hund glücklich.
> Der Hund hat einen Knochen.
> Ist der Hund glücklich?
> Der Hund hilft der Katze.
> Weil der Hund müde war, schlief der Hund.
> Der Hund schläft.
> Der Hund schläft nicht.
> Schläft der Hund?
> Ein Hund jagt jede Katze.
> Zeig die Lesarten.
> Zeig alle Fakten.
```

### phase1.erwartet

```text
Ja.
Nein, denn kein Hund jagt die Maus.
Nein.
Nein, denn der Hund jagt die Katze nicht.
Ja, denn der Hund hat einen Knochen, und jeder Hund mit einem Knochen ist glücklich.
Ja und nein.
Ja, denn der Hund schläft.
Nein, denn der Hund schläft nicht.
Standard: ∃x(hund(x) ∧ ∀y(katze(y) → jagt(x,y))) · Offen: ∀y(katze(y) → ∃x(hund(x) ∧ jagt(x,y)))
Der Hund ist ein Hund.
Die Katze ist eine Katze.
Der Hund jagt die Katze nicht.
Der Hund hat den Knochen.
Der Knochen ist ein Knochen.
Der Hund hilft der Katze.
Der Hund ist müde.
Der Hund schläft.
Der Hund schläft nicht.
```

---

## 付録B: Scala 3 文法リファレンス（この文法に従って書くこと。Scala 3.9 LTS / JDK 17+ / sbt 2.x）

### 基本構文
- トップレベルに def / val / class / object / trait / enum / type を直接書ける
- インデント構文（optional braces）可。迷ったら波括弧でよい
- 変数は val 優先。var は Wissen 内のみ（§4 参照）
- 文字列: s"..." で補間

### 関数とコレクション
- 関数は式が値: `def f(x: Int): Int = x + 1`
- ラムダ: `(x: Int) => x + 1` や `_.+1`
- 高階関数: map / flatMap / filter / foldLeft / foreach など
- for 式（内包表記）: `for x <- xs if x > 0 yield x * 2`

### ADT（中間表現の表現に必須）

```scala
enum Shape:
  case Circle(r: Double)
  case Rect(w: Double, h: Double)

def area(s: Shape): Double = s match
  case Shape.Circle(r) => math.Pi * r * r
  case Shape.Rect(w, h) => w * h
```

- match は網羅性がコンパイラに検査される（原則⑥の実現）
- case class は不変データの基本。copy / equals / パターンマッチが自動生成

### given / using
- 型クラスインスタンスは given、暗黙の引数は using（旧 implicit 禁止）

```scala
given Ordering[String] = Ordering.by(_.length)
def first[T: Ordering](xs: List[T])(using ord: Ordering[T]): T = xs.min
```

### extension methods

```scala
extension (s: String)
  def shout: String = s.toUpperCase + "!"
```

### エラー処理
- Option / Either を優先。例外（try/throw）は禁止（§4）

```scala
val r: Either[String, Int] = Right(1)
r.map(_ + 1).getOrElse(0)
```

### 避けるべき書き方（生成時に出やすい癖）
- procedure 構文 `def f(): Unit = { ... }` ではなく式本体を使う
- 早期 return は原則不要（式指向）
- 旧 implicit は使わず given / using に置き換える
- null の多用は避ける。Option / Either で代替
- asInstanceOf は禁止。パターンマッチで網羅させる
- 可変コレクション（mutable.Map 等）より不変コレクション優先。連想容器は TreeMap/TreeSet のみ
- Scala 3.10 の preview 機能は使わない

### ビルド環境
- sbt 2.x 推奨。`ThisBuild / scalaVersion := "3.9.0"`（LTS）
- Scala 3.8以降は JDK 17 以上が必須

### このリファレンスの使い方
- コンパイルエラーはそのまま貼って修正させる。型が厳しいのでミスは検出されやすく修正ループが短い
- 既存コードがある場合はその書き方に合わせること
