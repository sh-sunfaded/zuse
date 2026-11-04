# zuse

Zuse（仮称）は、正しいドイツ語の文を1行ずつ入力すると、その文をそのままプログラムとして解釈・実行する対話型処理系（REPL＋バッチ）です。内部は論理型プログラミング言語で、叙述文＝事実の追加、規則文＝ルール、質問文＝SLD導出＋単一化による結果の結論です。

Phase 0＋1 の実装です（発注書 §12 のスコープ外機能は未実装）。

## ビルドと実行

```sh
cargo build --workspace --release
cargo test --workspace
cargo clippy --workspace --all-targets   # 警告ゼロ

./target/release/zuse                                  # REPL（終了は「Ende。」）
./target/release/zuse --datei tests/sessions/phase0.zuse   # バッチ実行
./target/release/zuse --trace                          # 7段トレース（stderr）
./target/release/zuse --offen                         # NONE応答を「Ich weiß es nicht。」に
```

起動引数: `zuse [--trace] [--offen] [--datei <skript.zuse>]`。

- `--datei`: バッチ実行。出力は**応答のみ**（各入力行に対する応答行。叙述文・規則文は無出力）。入力行の先頭の `> ` は取り除かれます。エラーが出ても後続行は処理します（エラー文を1行出力）。
- `--trace`: 7段トレース `[Morphologie] [Struktur] [Makros] [Rollen] [Skopus] [DRS] [Inferenz]` を **stderr** に出します（stdout は応答のみのまま）。`Zeig jeden Schritt.` でも on/off でき、応答は `Ok.`。
- `--offen`: 閉世界のデフォルト（NONE→`Nein.`）を開世界（NONE→`Ich weiß es nicht.`）に切り替えます。
- REPL はプロンプトを表示せず、パイプ入力前提です。`Ende.` で `Auf Wiedersehen.` を出して終了します。

## セッション資産

`tests/sessions/` に受け入れセッションを置きます。形式: `<名前>.zuse`（入力のみ。`> ` で始まる行が入力）と `<名前>.erwartet`（期待出力のみ）。

- `phase0.zuse` / `phase0.erwartet` — Phase 0 の対話（発注書 §11 とバイト一致）
- `phase1.zuse` / `phase1.erwartet` — Phase 1 の対話（同上。末尾の `Zeig alle Fakten.` の出力は下記の実装者定義どおり）

セッション資産は**追記のみ**許可。期待出力の変更は差分として痕跡を残すこと（発注書 §4.7）。

結合テスト（`zuse-cli/tests/sessions.rs`）が `zuse --datei` の stdout と `.erwartet` の**バイト比較**、および3回実行のバイト同一性を検証します。`zuse-core/tests/determinismus.rs` が同一セッションを `interpretiere` で2回実行し応答列の同一性を検証します。

## 実装者が確定した応答形式（発注書 §9「実装者定義」項目）

すべて deterministic（連想容器は BTreeMap/BTreeSet、一覧は登録順の Vec）です。

- `Zeig alle Fakten.`: 登録順に1行1文。既知個体は定冠詞で再文する。種類事実は `Der Hund ist ein Hund.`、形容詞は `Der Hund ist müde.`、1項動詞は `Der Hund schläft.`、2項動詞は `Der Hund jagt die Katze.`、否定は文末に ` nicht`（`Der Hund schläft nicht.`）。0件は `Nichts.`。
- `Zeig alle Regeln.`: 規則の quelle（登録時の入力文）を1行ずつ。0件は `Nichts.`。
- `Zeig alles über <NP>.`: その個体を含む全事実を上記の文形式で。0件は `Nichts.`。
- `Zeig den Beweis.`: 直前の質問の証明木を `|- <目標>` と `   Fakt: …` / `   Regel: …` の字下げ行で。証明がなければ `kein Beweis` を含む行のみ。未質問なら `Nichts.`。
- `Zeig die Lesarten.`: `Standard: <標準読み> · Offen: <逆スコープ読み>`（両者が一致する場合は `Standard: <読み>` のみ）。未設定なら `Nichts.`。論理式は変数を表層順に x,y,z,…、 `∃x(hund(x) ∧ ∀y(katze(y) → jagt(x,y)))` の形式。
- `Hilfe.`: 上記コマンドの一覧を1行ずつ。
- `Vergiss alles.` / `Zeig jeden Schritt.`: `Ok.`（語彙の `Definiere` 拡張は保持）。
- `Definiere …`: `Einverstanden.`（§9 の標準形のみ受理。動詞は規則活用を自動生成）
- `Berechne <式>.`: 結果を綴り字で返す（例: `Zweiundvierzig.`）。0除算は `Ich kann nicht durch null teilen。`、範囲外・オーバーフローは `Diese Zahl ist zu groß。`（E500）。

## その他の確定事項

- SLD導出深さの上限は **100** に固定（ループ検出で E600 `Diese Frage führt zu einer zu langen Herleitung。`）。
- 個体IDは「語頭の衝突しない最短接頭辞 + `_` + 連番」（Hund→`h_1`, Katze→`k_1`, Knochen→`kn_1`）。
- Präteritumは意味論では現在形と同一視（`war` ≡ `ist`）。traceでは時制を表示するため入力どおり。
- 質問文はWissenを変更しません。質問内の未知の定名詞句は質問ローカルに一時個体化＋種類条件を前提としてのみ使います。
- 叙述文中の未知の定名詞句・不定名詞句は新規個体化し、種類事実を登録します（登録順: 定冠詞の自動個体化の種類事実 → 主事実 → 不定詞由来の種類事実）。
- `denn` 根拠文: 事実は登録文（quelle）を小文字で開始、規則は包括文（例: `jeder Hund mit einem Knochen ist glücklich`）または陰性規則のquelle。種類事実は根拠に数えません。複数根拠は `, und ` で接続。
- Belnap四値: TRUE は根拠単一なら `Ja.`、複数なら `Ja, denn …`。FALSE は常に `Nein, denn …`。BOTH は `Ja und nein.`＋正→負の順に各行。NONE は `Nein.`（`--offen` で `Ich weiß es nicht.`）。
- W質問は完全文で応答し、複数個体は `und` で列挙（`Der Hund jagt die Katze und die Maus.`）。0件は `Nichts.`（was）/ `Niemand.`（wer/wen）。
- エラーは E100–E610 の全コードを `enum Fehler` のvariantとして持ち（`#[non_exhaustive]` なし）、ユーザーには text のみを表示します。

## 構成

- `zuse-core/` — ライブラリ。唯一の公開入口 `pub fn interpretiere(zeile: &str, wissen: &mut Wissen) -> Result<Antwort, Fehler>`。モジュールはパイプライン段階に1:1（tokenizer / morphologie / tfs / satztyp / parser / makro / qlf / drs / semantik / wissen / inferenz / antwort / fehler）。語彙は `zuse-core/lexikon.json`（serde, `deny_unknown_fields`、実行可能コードなし）。libルートに `#![cfg_attr(not(test), deny(clippy::unwrap_used, clippy::expect_used, clippy::indexing_slicing))]`。
- `zuse-cli/` — バイナリ `zuse`。REPL/バッチの入出力のみで解析状態を持ちません。
- 直接依存クレートは serde / serde_json / clap / thiserror のみ（それ以外はそれらの推移的依存）。`rand`・時間系クレートは不使用で、同一入力への応答は常にバイト同一です。

## ライセンス

MIT (LICENSE 参照)
