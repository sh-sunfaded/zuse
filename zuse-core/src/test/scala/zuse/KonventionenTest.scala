package zuse

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}

import scala.jdk.CollectionConverters.*

/** 制約走査テスト: zuse-core/src/main/scala を再帰的に読み、文字列リテラルとコメントを除いた
  * コード部分に禁止パターンがないことを単語境界つきで検証する（wartremover で検出できないもの用）。
  * 応答文中のドイツ語の `null`（例: "Ich kann nicht durch null teilen."）は文字列なので対象外。
  */
class KonventionenTest extends munit.FunSuite:
  private val quellen: Path =
    Paths.get(sys.props.getOrElse("zuse.wurzel", "."), "zuse-core", "src", "main", "scala")

  /** 発注書 §10-3 の禁止パターン＋§4 の規約（try/catch・println・var は Wissen のみ）。 */
  private val verboten: List[(String, String)] = List(
    "throw"             -> """\bthrow\b""",
    "null"              -> """\bnull\b""",
    "asInstanceOf"      -> """\basInstanceOf\b""",
    "scala.util.Random" -> """\bscala\.util\.Random\b|\bRandom\b""",
    "currentTimeMillis" -> """\bcurrentTimeMillis\b""",
    "nanoTime"          -> """\bnanoTime\b""",
    "mutable.Map"       -> """\bmutable\.Map\b""",
    "mutable.Set"       -> """\bmutable\.Set\b""",
    "HashMap"           -> """\bHashMap\b""",
    "try"               -> """\btry\b""",
    "catch"             -> """\bcatch\b""",
    "println"           -> """\bprintln\b"""
  )

  /** 文字列リテラル（"…", """…""", 補間文字列を含む）・文字リテラル・コメントを空白に置き換える。
    * 改行は残すので行番号は元のまま。
    */
  def nurCode(src: String): String =
    val n  = src.length
    val sb = new StringBuilder(n)
    def at(i: Int): Char = if i < n then src.charAt(i) else '\u0000'
    def leer(von: Int, bis: Int): Unit =
      (von until math.min(bis, n)).foreach(i => sb.append(if src.charAt(i) == '\n' then '\n' else ' '))
    @annotation.tailrec
    def schleife(i: Int): Unit =
      if i < n then
        val c = src.charAt(i)
        if c == '/' && at(i + 1) == '/' then
          val ende = { val e = src.indexOf('\n', i); if e < 0 then n else e }
          leer(i, ende); schleife(ende)
        else if c == '/' && at(i + 1) == '*' then
          // ブロックコメント（入れ子可）
          @annotation.tailrec
          def ende(j: Int, tiefe: Int): Int =
            if j >= n then n
            else if src.startsWith("/*", j) then ende(j + 2, tiefe + 1)
            else if src.startsWith("*/", j) then (if tiefe == 1 then j + 2 else ende(j + 2, tiefe - 1))
            else ende(j + 1, tiefe)
          val e = ende(i, 0); leer(i, e); schleife(e)
        else if src.startsWith("\"\"\"", i) then
          val e = { val x = src.indexOf("\"\"\"", i + 3); if x < 0 then n else x + 3 }
          leer(i, e); schleife(e)
        else if c == '"' then
          @annotation.tailrec
          def ende(j: Int): Int =
            if j >= n then n else if src.charAt(j) == '\\' then ende(j + 2) else if src.charAt(j) == '"' then j + 1 else ende(j + 1)
          val e = ende(i + 1); leer(i, e); schleife(e)
        else if c == '\'' && at(i + 1) == '\\' && src.indexOf('\'', i + 3) > 0 then
          val e = src.indexOf('\'', i + 3) + 1; leer(i, e); schleife(e)
        else if c == '\'' && at(i + 2) == '\'' then
          leer(i, i + 3); schleife(i + 3)
        else
          sb.append(c); schleife(i + 1)
    schleife(0)
    sb.toString

  private def dateien: List[Path] =
    Files.walk(quellen).iterator().asScala.filter(_.toString.endsWith(".scala")).toList.sortBy(_.toString)

  test("Selbsttest des Scanners: Strings und Kommentare zählen nicht") {
    val probe = "val a = \"durch null teilen\" // null\n/* throw */ val b = '\"'\nval c = null\n"
    val code  = nurCode(probe)
    assert(!code.contains("teilen"))
    assertEquals(code.linesIterator.count(_.matches(""".*\bnull\b.*""")), 1)
    assert(!code.contains("throw"))
    val dreifach = "val s = " + "\"" * 3 + "null" + "\"" * 3 + " ; val t = 1"
    assert(!nurCode(dreifach).contains("null"))
    assert(nurCode(dreifach).contains("val t = 1"))
    val escape = "val u = \"a\\\"null\\\"b\" ; val v = null"
    assertEquals("""\bnull\b""".r.findAllIn(nurCode(escape)).length, 1)
  }

  test("zuse-core: keine verbotenen Muster im Code") {
    assert(dateien.nonEmpty, s"keine Quellen unter $quellen")
    val funde = for
      datei              <- dateien
      (zeile, nr)        <- nurCode(new String(Files.readAllBytes(datei), UTF_8)).linesIterator.zipWithIndex.toList
      (name, muster)     <- verboten
      if muster.r.findFirstIn(zeile).isDefined
    yield s"${quellen.relativize(datei)}:${nr + 1}: $name"
    assertEquals(funde, Nil)
  }

  test("var nur in Wissen.scala") {
    val funde = for
      datei       <- dateien if datei.getFileName.toString != "Wissen.scala"
      (zeile, nr) <- nurCode(new String(Files.readAllBytes(datei), UTF_8)).linesIterator.zipWithIndex.toList
      if """\bvar\b""".r.findFirstIn(zeile).isDefined
    yield s"${quellen.relativize(datei)}:${nr + 1}"
    assertEquals(funde, Nil)
  }

  test("Determinismus: nur TreeMap/TreeSet als assoziative Container") {
    val funde = for
      datei       <- dateien
      (zeile, nr) <- nurCode(new String(Files.readAllBytes(datei), UTF_8)).linesIterator.zipWithIndex.toList
      if """\b(Map|Set|HashSet|ListMap)\s*[\[(]""".r.findFirstIn(zeile).isDefined
    yield s"${quellen.relativize(datei)}:${nr + 1}"
    assertEquals(funde, Nil)
  }
