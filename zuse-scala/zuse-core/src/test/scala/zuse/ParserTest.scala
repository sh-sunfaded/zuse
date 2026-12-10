package zuse

class ParserTest extends munit.FunSuite:
  private val lex: Lexikon = Lexikon.standard().fold(e => sys.error(e), identity)

  private def analysiert(s: String): Either[Fehler, (List[Token], List[List[Lesart]])] =
    val toks = Tokenizer.tokenisiere(s)
    Morphologie.analysiere(toks, lex).map(l => (toks, l))

  private def typ(s: String): Either[Fehler, Satztyp] =
    analysiert(s).flatMap { case (t, l) => Satztyp.bestimme(t, l) }

  private def satz(s: String): Either[Fehler, Satz] =
    analysiert(s).flatMap { case (t, l) => Satztyp.bestimme(t, l).flatMap(Parser.parse(t, l, _)) }

  test("Satzarten") {
    assertEquals(typ("Der Hund jagt die Katze."), Right(Satztyp.V2))
    assertEquals(typ("Jagt der Hund die Katze?"), Right(Satztyp.V1))
    assertEquals(typ("Was jagt der Hund?"), Right(Satztyp.Wfrage))
    assertEquals(typ("Zeig alle Fakten."), Right(Satztyp.Befehl))
    assertEquals(typ("Der Hund jagt die Katze").left.map(_.code), Left("E200"))
    assertEquals(typ("Der Hund die Katze jagt?").left.map(_.code), Left("E202"))
  }

  test("V2 mit Vorfeld und Mittelfeld") {
    satz("Heute jagt der Hund die Maus.") match
      case Right(Satz.Deklarativ(List(c))) =>
        assertEquals(c.verb.lemma, "jagen")
        assertEquals(c.vorfeld, List(Konst.Adv("Heute")))
        assertEquals(c.mittelfeld.map(_.surface), List("der Hund", "die Maus"))
      case anderes => fail(s"unerwartet: $anderes")
  }

  test("W-Frage und Befehle") {
    satz("Was jagt der Hund?") match
      case Right(Satz.Frage(Some(wh), c)) =>
        assertEquals(wh.casus, Kasus.Akk)
        assertEquals(c.mittelfeld.map(_.surface), List("der Hund"))
      case anderes => fail(s"unerwartet: $anderes")
    assertEquals(satz("Zeig alle Fakten."), Right(Satz.Kommando(Befehl.ZeigFakten)))
    assertEquals(satz("Zeig den Beweis."), Right(Satz.Kommando(Befehl.ZeigBeweis)))
    assertEquals(satz("Berechne sechs mal sieben."), Right(Satz.Kommando(Befehl.Berechne(List("sechs", "mal", "sieben")))))
  }

  test("Definiere: nur Standardformen") {
    val ok = Parser.parseDefiniere(Tokenizer.tokenisiere("Definiere kochen als Verb mit Subjekt und Akkusativobjekt."))
    assertEquals(ok.map(_._2.flex.map(_.praes.sg3)), Right(Some("kocht")))
    assertEquals(Parser.parseDefiniere(Tokenizer.tokenisiere("Definiere Auto als irgendwas.")).left.map(_.code), Left("E310"))
  }
