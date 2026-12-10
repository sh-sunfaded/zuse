package zuse

class MorphologieTest extends munit.FunSuite:
  private def lex: Lexikon = Lexikon.standard().fold(e => fail(e), identity)

  test("lexikon.json ist gültig") {
    assert(lex.contains("jagen"))
    assert(lex.contains("Hund"))
    assertEquals(lex.get("Zeig").flatMap(_.makro), Some(MacroTyp.Meta("zeig")))
  }

  test("unbekannte Felder und Makrotypen werden abgelehnt") {
    assert(Lexikon.ausText("""{"x":{"pos":"Verb","extra":1}}""").isLeft)
    assert(Lexikon.ausText("""{"x":{"pos":"Meta","makro":{"typ":"Geheim"}}}""").isLeft)
    assert(Lexikon.ausText("""{"x":{"pos":"Meta","makro":{"typ":"Referenz","extra":1}}}""").isLeft)
    assertEquals(
      Lexikon.ausText("""{"x":{"pos":"Meta","makro":{"typ":"Anapher","pronomen":"er"}}}""").map(_.get("x").flatMap(_.makro)),
      Right(Some(MacroTyp.Anapher("er")))
    )
  }

  test("Tokenizer: Satzzeichen, Orthographie, Ziffern") {
    val toks = Tokenizer.tokenisiere("Die Katze beißt, oder?")
    assertEquals(toks.filterNot(_.interp).map(_.text), List("Die", "Katze", "beißt", "oder"))
    assertEquals(toks.map(_.text).lastOption, Some("?"))
    assertEquals(Tokenizer.tokenisiere("Berechne 5 mal 3.").filterNot(_.interp).map(_.text), List("Berechne", "5", "mal", "3"))
  }

  test("Verbformen, Artikelmehrdeutigkeit, Plural, E100") {
    val l = Morphologie.analysiere(Tokenizer.tokenisiere("Der Hund jagt die Katze."), lex).fold(f => fail(f.text), identity)
    assert(l(2).exists(r => r.lemma == "jagen" && r.tfs.tempus.contains(Tempus.Praes) && r.tfs.numerus.contains(Numerus.Sg)))
    val die = Morphologie.analysiere(Tokenizer.tokenisiere("die"), lex).fold(f => fail(f.text), identity)
    assert(die(0).length >= 3)
    val hunde = Morphologie.analysiere(Tokenizer.tokenisiere("Hunde"), lex).fold(f => fail(f.text), identity)
    assert(hunde(0).exists(_.tfs.numerus.contains(Numerus.Pl)))
    assertEquals(Morphologie.analysiere(Tokenizer.tokenisiere("Das Auto fährt."), lex).left.map(_.code), Left("E100"))
  }
