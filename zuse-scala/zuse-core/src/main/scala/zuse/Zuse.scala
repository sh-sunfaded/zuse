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
    if tokens.forall(_.interp) then Right(Antwort.leer)
    else
      val (spur, ergebnis) = pipeline(tokens, wissen)
      wissen.spurAnhaengen(spur)
      ergebnis

  /** 各段のトレースを積みながら解析する。途中で失敗してもそれまでのトレースは残す。 */
  private def pipeline(tokens: List[Token], wissen: Wissen): (List[Spur], Either[Fehler, Antwort]) =
    Morphologie.analysiere(tokens, wissen.lexikon) match
      case Left(f) => (Nil, Left(f))
      case Right(lesarten) =>
        val s1 = List(Spur("Morphologie", Morphologie.spurText(tokens, lesarten)))
        Satztyp.bestimme(tokens, lesarten) match
          case Left(f) => (s1, Left(f))
          case Right(typ) =>
            val s2 = s1 :+ Spur("Struktur", typ.toString)
            Parser.parse(tokens, lesarten, typ) match
              case Left(f) => (s2, Left(f))
              case Right(satz) =>
                (s2 :+ Spur("Makros", satz.toString), Right(Antwort.leer))
