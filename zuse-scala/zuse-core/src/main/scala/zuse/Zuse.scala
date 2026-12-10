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
      val ergebnis = Morphologie.analysiere(tokens, wissen.lexikon).map { lesarten =>
        (List(Spur("Morphologie", Morphologie.spurText(tokens, lesarten))), Antwort.leer)
      }
      ergebnis.foreach { case (spur, _) => wissen.spurAnhaengen(spur) }
      ergebnis.map(_._2)
