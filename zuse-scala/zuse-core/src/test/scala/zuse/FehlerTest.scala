package zuse

class FehlerTest extends munit.FunSuite:
  test("alle 12 Codes, Texte wie im Rust-Original") {
    val f = Fehler.e100("Auto", None)
    assertEquals(f.code, "E100")
    assertEquals(f.art, FehlerArt.Lexikon)
    assertEquals(f.text, "Ich kenne das Wort „Auto\" nicht. Definiere es zuerst mit „Definiere Auto als …\".")
    assertEquals(Fehler.e210("der Hund", "jagen", None).text,
      "Das Subjekt „der Hund\" und die Verbform „jagen\" passen nicht zusammen.")
    assertEquals(Fehler.e300("beißen", Kasus.Akk, None).text, "Das Verb „beißen\" braucht ein Akkusativobjekt.")
    val alle = List(
      Fehler.e100("x", None), Fehler.e200(None), Fehler.e201(None), Fehler.e202(None),
      Fehler.e210("a", "b", None), Fehler.e300("c", Kasus.Nom, None), Fehler.e301("d", Kasus.Dat, None),
      Fehler.e310("e", "f", None), Fehler.e400("Hund", 2L, "Hunde", None), Fehler.e401(None),
      Fehler.e500DurchNull(None), Fehler.e600(None)
    )
    assertEquals(alle.map(_.code),
      List("E100", "E200", "E201", "E202", "E210", "E300", "E301", "E310", "E400", "E401", "E500", "E600"))
    assertEquals(Fehler.e400("Hund", 2L, "Hunde", None).text, "Welcher Hund? Ich kenne zwei Hunde.")
    assertEquals(Fehler.e500DurchNull(None).text, "Ich kann nicht durch null teilen.")
  }

  test("Zahlwörter 0–9999 und Rückweg") {
    assertEquals(Antwort.zahlZuWort(0L), Some("null"))
    assertEquals(Antwort.zahlZuWort(1L), Some("eins"))
    assertEquals(Antwort.zahlZuWort(21L), Some("einundzwanzig"))
    assertEquals(Antwort.zahlZuWort(42L), Some("zweiundvierzig"))
    assertEquals(Antwort.zahlZuWort(100L), Some("einhundert"))
    assertEquals(Antwort.zahlZuWort(101L), Some("einhunderteins"))
    assertEquals(Antwort.zahlZuWort(1000L), Some("tausend"))
    assertEquals(Antwort.zahlZuWort(9999L), Some("neuntausendneunhundertneunundneunzig"))
    assertEquals(Antwort.zahlZuWort(10000L), None)
    (0L to 9999L).foreach { n =>
      val w = Antwort.zahlZuWort(n).getOrElse("")
      assertEquals(Antwort.worteZuZahl(List(w)), Some(n), s"$n -> $w")
    }
  }
