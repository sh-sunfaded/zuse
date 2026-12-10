package zuse

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}

/** 決定論性テスト: 同一セッションを interpretiere で2回実行し応答列が同一であること、
  * および応答が .erwartet と一致することを検証する。
  */
class DeterminismusTest extends munit.FunSuite:
  private val sessions: Path = Paths.get(sys.props.getOrElse("zuse.wurzel", "."), "tests", "sessions")

  private def lies(name: String): String = new String(Files.readAllBytes(sessions.resolve(name)), UTF_8)

  /** --datei と同じ行処理（空行は無視、先頭の "> " を除去、エラーは text を1行）。 */
  private def sessionLaufen(session: String): List[Antwort] =
    val wissen = Wissen.neu().fold(e => fail(e), identity)
    lies(s"$session.zuse").linesIterator.map(_.stripTrailing).filter(_.nonEmpty).toList.map { z =>
      val eingabe = z.stripPrefix("> ")
      Zuse.interpretiere(eingabe, wissen).fold(f => Antwort.eins(f.text), identity)
    }

  private def alsStdout(as: List[Antwort]): String = as.flatMap(_.zeilen).map(_ + "\n").mkString

  private val phasen = List("phase0", "phase1")

  phasen.foreach { session =>
    test(s"$session: zweimal ausgeführt, identische Antworten") {
      assertEquals(sessionLaufen(session), sessionLaufen(session))
    }
    test(s"$session: Antworten gleich .erwartet") {
      assertEquals(alsStdout(sessionLaufen(session)), lies(s"$session.erwartet"))
    }
  }
