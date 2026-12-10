package zuse

/** トークン。interp は句読点かどうか。position は入力中の文字位置。 */
final case class Token(text: String, position: Int, interp: Boolean):
  override def toString: String = if interp then s"⟨$text⟩" else text

/** 文の分割。正書法（ß・ウムラウト）は入力どおり。トークナイザは失敗しない。 */
object Tokenizer:
  private def istWortzeichen(c: Char): Boolean =
    Character.isLetter(c) || (c >= '0' && c <= '9')

  private def istSatzzeichen(c: Char): Boolean = c == '.' || c == ',' || c == '!' || c == '?'

  def tokenisiere(zeile: String): List[Token] =
    /** 状態: 確定トークン（逆順）・作成中の語・その開始位置 */
    final case class Z(fertig: List[Token], aktuell: String, start: Int)
    def abschliessen(z: Z): List[Token] =
      if z.aktuell.isEmpty then z.fertig else Token(z.aktuell, z.start, interp = false) :: z.fertig
    val ende = zeile.zipWithIndex.foldLeft(Z(Nil, "", 0)) { case (z, (c, i)) =>
      if istWortzeichen(c) then
        if z.aktuell.isEmpty then Z(z.fertig, c.toString, i) else Z(z.fertig, z.aktuell + c.toString, z.start)
      else
        val bisher = abschliessen(z)
        val mitPunkt = if istSatzzeichen(c) then Token(c.toString, i, interp = true) :: bisher else bisher
        Z(mitPunkt, "", 0)
    }
    abschliessen(ende).reverse
