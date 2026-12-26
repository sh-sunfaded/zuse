# Zuse

English | [日本語](README.ja.md)

An interactive interpreter that runs German sentences as programs. Teach it facts and rules in German, and it answers questions in German with its reasons. Written in Scala 3.

```text
> Wenn ein Hund einen Knochen hat, dann ist der Hund glücklich.
> Der Hund hat einen Knochen.
> Ist der Hund glücklich?
Ja, denn der Hund hat einen Knochen, und jeder Hund mit einem Knochen ist glücklich.
```

(If a dog has a bone, the dog is happy. The dog has a bone. Is the dog happy? Yes, because...)

## Running it

You need JDK 17 or later and sbt 2.x.

```sh
git clone https://github.com/sh-sunfaded/zuse
cd zuse
sbt cli/zuseSkript   # creates the ./zuse launcher
./zuse               # interactive mode; "Ende." quits
```

The `>` in the example marks input. No prompt is actually shown; type one sentence per line. You can also run a file.

```sh
./zuse --datei tests/sessions/phase1.zuse
```

| Option | Meaning |
|---|---|
| `--datei <file>` | Run the sentences in a file |
| `--trace` | Print the parsing and inference steps to stderr |
| `--offen` | Answer "I don't know" (`Ich weiß es nicht.`) instead of "no" when there is no evidence |

## What it understands

- Statements, questions and commands
- Rules written with `Wenn …, dann …` or `Jeder …`
- Negation. Contradicting facts give `Ja und nein.` (yes and no)
- Subordinate clauses, the dative case and prepositions

Anaphora such as pronouns, ellipsis, possessive articles and plurals are not supported yet. The vocabulary is limited to the words in [lexikon.json](zuse-core/src/main/resources/lexikon.json).

## Development

```sh
sbt testFull
```

The specification and design are in [ZUSE_SCALA_ORDER.md](ZUSE_SCALA_ORDER.md) (Japanese).

## License

[MIT](LICENSE)
