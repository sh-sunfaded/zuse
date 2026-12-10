package zuse

/** 定動詞位置の検出（V1 / V2 / 終止符）と文型判定。 */
enum Satztyp:
  /** 命令文（Berechne / Zeig … / Vergiss … / Hilfe / Ende） */
  case Befehl
  /** 主文 V2（定動詞が2番目の構成素） */
  case V2
  /** Yes/No 質問 V1（定動詞が文頭） */
  case V1
  /** W 質問 */
  case Wfrage
  /** 前置された従属節（weil/dass/wenn …, 主節） */
  case Vorangestellt

object Satztyp:
  def istFiniteVerb(lesarten: List[Lesart]): Boolean =
    lesarten.exists(l => l.tfs.pos == Pos.Verb && l.tfs.tempus.isDefined)

  private val subjunktionen: List[String] = List("weil", "dass", "wenn")

  private def hatPos(lesarten: List[Lesart], pos: Pos): Boolean = lesarten.exists(_.tfs.pos == pos)

  def bestimme(tokens: List[Token], lesarten: List[List[Lesart]]): Either[Fehler, Satztyp] =
    val worte = tokens.zip(lesarten).filterNot(_._1.interp)
    worte match
      case Nil => Right(Satztyp.V2)
      case (erstesTok, erste) :: rest =>
        val letztes = tokens.lastOption
        if hatPos(erste, Pos.Meta) then Right(Satztyp.Befehl)
        else if !letztes.exists(_.interp) then Left(Fehler.e200(letztes.map(_.position)))
        else if letztes.exists(_.text == "?") then
          if hatPos(erste, Pos.W) then Right(Satztyp.Wfrage)
          else if istFiniteVerb(erste) then Right(Satztyp.V1)
          else Left(Fehler.e202(Some(erstesTok.position)))
        else if erste.exists(l => l.tfs.pos == Pos.Konj && subjunktionen.contains(l.tfs.lemma)) then
          Right(Satztyp.Vorangestellt)
        else if rest.exists { case (_, ls) => istFiniteVerb(ls) } then Right(Satztyp.V2)
        // 前置動詞（V1語順）の平叙文も受理する
        else if istFiniteVerb(erste) then Right(Satztyp.V1)
        else Left(Fehler.e200(Some(rest.headOption.fold(erstesTok)(_._1).position)))
