package zuse.cli

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}

/** 受け入れセッション: 別 JVM で `zuse.cli.Main --datei tests/sessions/phaseN.zuse` を実際に起動し、
  * stdout が .erwartet とバイト一致すること、3回実行でバイト同一であることを検証する。
  */
class SessionsTest extends munit.FunSuite:
  private val wurzel: Path   = Paths.get(sys.props.getOrElse("zuse.wurzel", "."))
  private val sessions: Path = wurzel.resolve("tests").resolve("sessions")
  private val classpath: String =
    sys.props.getOrElse("zuse.classpath", sys.error("zuse.classpath fehlt (Test / fork := true nötig)"))

  final case class Lauf(code: Int, stdout: Array[Byte], stderr: String)

  /** zuse を別プロセスとして起動する。stdin は文字列から、stdout/stderr は一時ファイルへ。 */
  private def zuse(args: List[String], stdin: String): Lauf =
    val tmp = Files.createTempDirectory("zuse-test")
    val ein = tmp.resolve("stdin"); val out = tmp.resolve("stdout"); val err = tmp.resolve("stderr")
    Files.write(ein, stdin.getBytes(UTF_8))
    val java = Paths.get(sys.props("java.home"), "bin", "java").toString
    val pb = new ProcessBuilder((java :: "-cp" :: classpath :: "zuse.cli.Main" :: args)*)
      .directory(wurzel.toFile)
      .redirectInput(ein.toFile)
      .redirectOutput(out.toFile)
      .redirectError(err.toFile)
    val code = pb.start().waitFor()
    Lauf(code, Files.readAllBytes(out), new String(Files.readAllBytes(err), UTF_8))

  private def datei(session: String): Lauf =
    zuse(List("--datei", s"tests/sessions/$session.zuse"), "")

  private def erwartet(session: String): Array[Byte] = Files.readAllBytes(sessions.resolve(s"$session.erwartet"))

  private def text(b: Array[Byte]): String = new String(b, UTF_8)

  List("phase0", "phase1").foreach { session =>
    test(s"$session: stdout byte-gleich .erwartet") {
      val l = datei(session)
      assertEquals(l.code, 0, l.stderr)
      assertEquals(text(l.stdout), text(erwartet(session)))
      assert(java.util.Arrays.equals(l.stdout, erwartet(session)), "Bytes weichen ab")
    }

    test(s"$session: dreimal ausgeführt, byte-identisch") {
      val List(a, b, c) = List.fill(3)(datei(session).stdout): @unchecked
      assert(java.util.Arrays.equals(a, b), "Lauf 1 ≠ Lauf 2")
      assert(java.util.Arrays.equals(b, c), "Lauf 2 ≠ Lauf 3")
    }
  }

  test("--trace: Spur nur auf stderr, stdout unverändert") {
    val l = zuse(List("--trace", "--datei", "tests/sessions/phase0.zuse"), "")
    assert(java.util.Arrays.equals(l.stdout, erwartet("phase0")))
    List("[Morphologie]", "[Struktur]", "[Makros]", "[Rollen]", "[Skopus]", "[DRS]", "[Inferenz]").foreach { s =>
      assert(l.stderr.contains(s), s"$s fehlt in stderr")
    }
  }

  test("REPL: ohne Prompt, Ende. beendet mit Auf Wiedersehen.") {
    val l = zuse(Nil, "Der Hund schläft.\nSchläft der Hund?\nEnde.\nSchläft der Hund?\n")
    assertEquals(l.code, 0)
    assertEquals(text(l.stdout), "Ja.\nAuf Wiedersehen.\n")
  }

  test("--offen: unbekannt → Ich weiß es nicht.") {
    assertEquals(text(zuse(List("--offen"), "Bellt der Hund?\n").stdout), "Ich weiß es nicht.\n")
    assertEquals(text(zuse(Nil, "Bellt der Hund?\n").stdout), "Nein.\n")
  }
