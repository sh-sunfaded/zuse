# Zuse

[English](README.md) | 日本語

ドイツ語の文をプログラムとして実行する対話型の処理系です。事実や規則をドイツ語で教えると、質問にドイツ語で答え、理由も示します。Scala 3で書いています。

```text
> Wenn ein Hund einen Knochen hat, dann ist der Hund glücklich.
> Der Hund hat einen Knochen.
> Ist der Hund glücklich?
Ja, denn der Hund hat einen Knochen, und jeder Hund mit einem Knochen ist glücklich.
```

(犬は骨を持っていれば幸せだ。その犬は骨を持っている。その犬は幸せか? → はい、なぜなら…)

## 動かし方

JDK 17以上とsbt 2.xが必要です。

```sh
git clone https://github.com/sh-sunfaded/zuse
cd zuse
sbt cli/zuseSkript   # 起動スクリプト ./zuse を作る
./zuse               # 対話モード。「Ende.」で終了
```

上の例の `>` は入力行の印です。実際には表示されないので、1行に1文ずつ入力してください。ファイルからも実行できます。

```sh
./zuse --datei tests/sessions/phase1.zuse
```

| オプション | 内容 |
|---|---|
| `--datei <ファイル>` | ファイルの文を順に実行する |
| `--trace` | 解析と推論の途中経過を標準エラーに出す |
| `--offen` | 根拠がない質問に「いいえ」ではなく「わからない」(`Ich weiß es nicht.`)と答える |

## 扱える文

- 平叙文、質問、命令
- `Wenn …, dann …` や `Jeder …` による規則
- 否定。矛盾する事実があると `Ja und nein.` と答えます
- 従属節、与格、前置詞

代名詞などの照応、省略、所有冠詞、複数形にはまだ対応していません。語彙は[lexikon.json](zuse-core/src/main/resources/lexikon.json)にある単語だけです。

## 開発

```sh
sbt testFull
```

仕様と設計は [ZUSE_SCALA_ORDER.md](ZUSE_SCALA_ORDER.md) にあります。

## ライセンス

[MIT](LICENSE)
