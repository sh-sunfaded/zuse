package zuse.cli

import java.io.{BufferedReader, FileDescriptor, FileOutputStream, InputStreamReader, PrintStream}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}

import scala.util.Try

import zuse.{Wissen, Zuse}

/** zuse: REPL / バッチの入出力のみ。解析状態は持たず、core の interpretiere だけを呼ぶ。 */
object Main:
  final case class Optionen(trace: Boolean, offen: Boolean, datei: Option[Path])

  private val parser =
    val b = scopt.OParser.builder[Optionen]
    scopt.OParser.sequence(
      b.programName("zuse"),
      b.head("zuse", "0.1.0 — Deutsch Zeile für Zeile ausführen"),
      b.opt[Unit]("trace")
        .action((_, o) => o.copy(trace = true))
        .text("7-stufige Spur auf stderr ausgeben"),
      b.opt[Unit]("offen")
        .action((_, o) => o.copy(offen = true))
        .text("offene Welt: unbekannt → „Ich weiß es nicht.“"),
      b.opt[String]("datei")
        .valueName("<skript.zuse>")
        .action((d, o) => o.copy(datei = Some(Path.of(d))))
        .text("Stapelbetrieb: nur die Antworten auf stdout")
    )

  // stdout/stderr は環境のロケールに依らず UTF-8 で出す
  private val aus  = new PrintStream(new FileOutputStream(FileDescriptor.out), false, UTF_8)
  private val fehl = new PrintStream(new FileOutputStream(FileDescriptor.err), true, UTF_8)

  def main(args: Array[String]): Unit =
    val code = scopt.OParser.parse(parser, args, Optionen(false, false, None)) match
      case None => 2
      case Some(opt) =>
        Wissen.neu() match
          case Left(meldung) =>
            fehl.println(meldung)
            2
          case Right(wissen) =>
            wissen.trace = opt.trace
            wissen.offen = opt.offen
            val ergebnis = opt.datei.fold(repl(wissen))(batch(_, wissen))
            aus.flush()
            ergebnis.fold(
              meldung =>
                fehl.println(meldung)
                2
              ,
              _ => 0
            )
    aus.flush()
    if code != 0 then sys.exit(code)

  /** 1行を処理して応答・エラー・トレースを出す。Ende. なら true。 */
  private def verarbeiteZeile(zeile: String, wissen: Wissen): Boolean =
    Zuse.interpretiere(zeile, wissen) match
      case Right(antwort) => antwort.zeilen.foreach(z => aus.print(z + "\n"))
      case Left(f)        => aus.print(f.text + "\n")
    val spur = wissen.nimmSpur()
    if wissen.trace then spur.foreach(s => fehl.print(s.toString + "\n"))
    zeile.trim.equalsIgnoreCase("Ende.")

  /** 行列を Ende. まで処理する。 */
  private def verarbeite(zeilen: Iterator[String], wissen: Wissen, nachJeder: () => Unit): Unit =
    zeilen.map(_.stripTrailing).filter(_.trim.nonEmpty).map { z =>
      val ende = verarbeiteZeile(z, wissen)
      nachJeder()
      ende
    }.find(identity)
    ()

  private def batch(pfad: Path, wissen: Wissen): Either[String, Unit] =
    Try(new String(Files.readAllBytes(pfad), UTF_8)).toEither.left
      .map(e => s"$pfad kann nicht gelesen werden: ${e.getClass.getSimpleName}")
      .map(inhalt => verarbeite(inhalt.linesIterator.map(_.stripPrefix("> ")), wissen, () => ()))

  private def repl(wissen: Wissen): Either[String, Unit] =
    val ein = new BufferedReader(new InputStreamReader(System.in, UTF_8))
    Try(verarbeite(Iterator.continually(ein.readLine()).takeWhile(Option(_).isDefined), wissen, () => aus.flush()))
      .toEither.left.map(e => s"Eingabefehler: ${e.getClass.getSimpleName}")
