package zuse

/** Zuse コア: 正しいドイツ語1行を解釈・実行する対話型処理系。
  *
  * パイプライン: Tokenizer → Morphologie → Satztyp → Parser (TFS単一化)
  * → Makro (束縛・展開) → QLF (ストア/スコープ) → DRS → Inferenz (SLD/NAF) → Antwort
  */
object Zuse:
  /** 唯一の公開入口。REPL も --datei もこの関数だけを呼ぶ。 */
  def interpretiere(zeile: String, wissen: Wissen): Either[Fehler, Antwort] =
    val tokens = Tokenizer.tokenisiere(zeile)
    tokens.find(!_.interp) match
      case None => Right(Antwort.leer)
      // Definiere は未知語を含むので形態素解析（E100）より先に処理する
      case Some(erstes) if erstes.text.equalsIgnoreCase("definiere") =>
        Parser.parseDefiniere(tokens).map { case (wort, lexem) =>
          wissen.lexemDefinieren(wort, lexem)
          Antwort.eins(Antwort.Texte.einverstanden)
        }
      case Some(_) =>
        val (spur, ergebnis) = pipeline(zeile, tokens, wissen)
        wissen.spurAnhaengen(spur)
        ergebnis

  /** 各段のトレース（値, Spur）を積みながら処理する。途中で失敗してもそれまでのトレースは残す。 */
  private final case class Lauf(spur: List[Spur], ergebnis: Either[Fehler, Antwort])

  private def pipeline(zeile: String, tokens: List[Token], wissen: Wissen): (List[Spur], Either[Fehler, Antwort]) =
    def stufe[A](spur: List[Spur], e: Either[Fehler, A])(weiter: (A, List[Spur]) => Lauf): Lauf =
      e.fold(f => Lauf(spur, Left(f)), a => weiter(a, spur))
    val lauf =
      stufe(Nil, Morphologie.analysiere(tokens, wissen.lexikon)) { (lesarten, s0) =>
        val s1 = s0 :+ Spur("Morphologie", Morphologie.spurText(tokens, lesarten))
        stufe(s1, Satztyp.bestimme(tokens, lesarten)) { (typ, s1) =>
          val s2 = s1 :+ Spur("Struktur", typ.toString)
          stufe(s2, Parser.parse(tokens, lesarten, typ)) { (satz, s2) =>
            val s3 = s2 :+ Spur("Makros", satz.toString)
            stufe(s3, Semantik.verarbeite(satz, zeile, wissen)) { (aktion, s3) =>
              aktion match
                case Aktion.Registriert => Lauf(s3, Right(Antwort.leer))
                case Aktion.Kommando(b) => Lauf(s3, Antwort.befehlAntwort(b, wissen))
                case Aktion.Frage(qlf, wh, lokal) =>
                  val s4 = s3 ++ List(
                    Spur("Rollen", s"Unifikation: ${qlf.atom}"),
                    Spur("Skopus", qlf.toString),
                    Spur("DRS", Drs.ausQlf(qlf).toString)
                  )
                  stufe(s4, Inferenz.frageBeantworten(qlf, wh, wissen, lokal)) { (antwort, s4) =>
                    Lauf(s4 :+ Spur("Inferenz", antwort.zeilen.headOption.getOrElse("")), Right(antwort))
                  }
            }
          }
        }
      }
    (lauf.spur, lauf.ergebnis)
