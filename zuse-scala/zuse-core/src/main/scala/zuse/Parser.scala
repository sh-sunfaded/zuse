package zuse

/** 名詞句。 */
final case class Np(artikel: List[Lesart], nomen: Lesart, adjektive: List[Lesart]):
  /** 冠詞の読みのうち名詞の性と両立する格の候補（出現順・重複なし）。 */
  def casusKandidaten: List[Kasus] =
    val genus = nomen.tfs.genus
    val ks = artikel.flatMap(_.art.toList).filter(l => l.genus.isEmpty || l.genus == genus).map(_.casus).distinct
    if ks.isEmpty then List(Kasus.Nom) else ks

  def artikelArt: Option[ArtikelArt] = artikel.headOption.flatMap(_.art.map(_.art))

  /** 表層形 "Der Hund"（先頭小文字化は呼び出し側で行う）。 */
  def surface: String =
    (artikel.headOption.map(_.surface).toList ++ adjektive.map(_.surface) :+ nomen.surface).mkString(" ")

  override def toString: String = s"NP($surface)"

/** 構成素。 */
enum Konst:
  case NpK(np: Np)
  case Pp(praep: String, casus: Kasus, np: Np)
  case Adv(text: String)
  case Adjektiv(lesart: Lesart)
  case Pronomen(lesart: Lesart)
  case Pol

  def surface: String = this match
    case NpK(np)        => np.surface
    case Pp(_, _, np)   => np.surface
    case Adv(a)         => a
    case Adjektiv(l)    => l.surface
    case Pronomen(l)    => l.surface
    case Pol            => Antwort.Texte.nicht

/** 節。 */
final case class Clause(
    konj: Option[String],
    vorfeld: List[Konst],
    verb: Lesart,
    mittelfeld: List[Konst],
    negiert: Boolean
):
  override def toString: String =
    s"${konj.getOrElse("Hauptsatz")} Verb:${verb.surface} Vorfeld:${vorfeld.length} MF:${mittelfeld.length}"

final case class Wh(casus: Kasus, menschlich: Boolean, surface: String)

enum Befehl:
  case Berechne(worte: List[String])
  case ZeigFakten
  case ZeigRegeln
  case ZeigUeber(nps: List[Np])
  case ZeigBeweis
  case ZeigLesarten
  case ZeigSchritt
  case VergissAlles
  case Definiere(worte: List[String])
  case Hilfe
  case Ende

/** 文の AST。 */
enum Satz:
  case Deklarativ(clauses: List[Clause])
  case Frage(wh: Option[Wh], clause: Clause)
  case Kommando(befehl: Befehl)

  /** 文の構造を人間可読に（トレース用）。 */
  override def toString: String = this match
    case Deklarativ(cs)    => cs.map(_.toString).mkString(" | ")
    case Frage(wh, clause) => s"Frage wh:${wh.map(_.surface)} Verb:${clause.verb.surface}"
    case Kommando(_)       => "Befehl"

/** TFS 単一化による構成素振り分け（制約ベース）。 */
object Parser:
  type E[A] = Either[Fehler, A]

  /** 解析対象。worte は語（句読点以外）のトークン番号。 */
  private final class P(val tokens: Vector[Token], val lesarten: Vector[List[Lesart]]):
    val worte: Vector[Int] = tokens.indices.filterNot(i => tokens.lift(i).exists(_.interp)).toVector

    def wort(k: Int): Option[Int]          = worte.lift(k)
    def lesartenAn(t: Int): List[Lesart]   = lesarten.lift(t).getOrElse(Nil)
    def hatPos(t: Int, pos: Pos): Boolean  = lesartenAn(t).exists(_.tfs.pos == pos)
    def position(t: Int): Option[Int]      = tokens.lift(t).map(_.position)
    def ersteLemma(t: Int): Option[String] = lesartenAn(t).headOption.map(_.tfs.lemma)
    def istFinit(t: Int): Boolean          = Satztyp.istFiniteVerb(lesartenAn(t))

    /** 位置 k から名詞句を読む。und 結合は複数返す。 */
    def liesNp(k: Int): E[(List[Np], Int)] =
      val (artikel, nachArtikel) = wort(k) match
        case Some(t) if hatPos(t, Pos.Artikel) => (lesartenAn(t).filter(_.tfs.pos == Pos.Artikel), k + 1)
        case _                                 => (Nil, k)
      val adjIdx = Iterator.from(nachArtikel).takeWhile(i => wort(i).exists(t => hatPos(t, Pos.Adjektiv))).toList
      val adjektive = adjIdx.flatMap(i => wort(i).toList.flatMap(t => lesartenAn(t).headOption.toList))
      val nomenPos  = nachArtikel + adjIdx.length
      wort(nomenPos) match
        case None => Left(Fehler.e200(None))
        case Some(t) =>
          lesartenAn(t).find(_.tfs.pos == Pos.Nomen) match
            case None => Left(Fehler.e200(position(t)))
            case Some(nomen) =>
              val np   = Np(artikel, nomen, adjektive)
              val next = nomenPos + 1
              wort(next) match
                case Some(u) if hatPos(u, Pos.Konj) && ersteLemma(u).contains("und") =>
                  liesNp(next + 1).map { case (weitere, ende) => (np :: weitere, ende) }
                case _ => Right((List(np), next))

    /** 位置 k から構成素を1つ読む。 */
    def liesKonst(k: Int): E[(Konst, Int)] =
      wort(k) match
        case None => Left(Fehler.e200(None))
        case Some(t) =>
          val pos = position(t).orElse(Some(0))
          if hatPos(t, Pos.Praeposition) then
            val praep = ersteLemma(t).getOrElse("")
            val casus = lesartenAn(t).flatMap(_.tfs.casus).headOption.getOrElse(Kasus.Akk)
            liesNp(k + 1).flatMap { case (nps, next) =>
              nps.headOption.map(np => (Konst.Pp(praep, casus, np), next)).toRight(Fehler.e200(pos))
            }
          else if hatPos(t, Pos.Pronomen) then
            lesartenAn(t).find(_.tfs.pos == Pos.Pronomen).orElse(lesartenAn(t).headOption) match
              case Some(l) => Right((Konst.Pronomen(l), k + 1))
              case None    => Left(Fehler.e200(pos))
          else if hatPos(t, Pos.Artikel) || hatPos(t, Pos.Nomen) then
            liesNp(k).flatMap { case (nps, next) =>
              nps.headOption.map(np => (Konst.NpK(np), next)).toRight(Fehler.e200(pos))
            }
          else if hatPos(t, Pos.Adverb) then
            Right((Konst.Adv(lesartenAn(t).headOption.fold("")(_.surface)), k + 1))
          else if hatPos(t, Pos.Adjektiv) then
            lesartenAn(t).headOption.map(l => (Konst.Adjektiv(l), k + 1)).toRight(Fehler.e200(pos))
          else if hatPos(t, Pos.Partikel) && ersteLemma(t).contains("nicht") then Right((Konst.Pol, k + 1))
          else Left(Fehler.e200(pos))

    def finitesVerb(t: Int, fehler: Fehler): E[Lesart] =
      lesartenAn(t).find(l => l.tfs.pos == Pos.Verb && l.tfs.tempus.isDefined).toRight(fehler)

    /** 構成素を bis（語番号、排他）まで、または終端・Konj まで読む。nicht は極性として数える。 */
    def liesFeld(ab: Int, weiter: Int => Boolean): E[(List[Konst], Boolean, Int)] =
      if !weiter(ab) then Right((Nil, false, ab))
      else
        liesKonst(ab).flatMap { case (konst, next) =>
          liesFeld(next, weiter).map { case (rest, neg, ende) =>
            if konst == Konst.Pol then (rest, true, ende) else (konst :: rest, neg, ende)
          }
        }
  end P

  /** V2/V1 の主節を読む。verbFirst なら動詞が先頭。 */
  private def liesHauptsatz(p: P, ab: Int, verbFirst: Boolean): E[Clause] =
    val vorfeldUndVerb: E[(List[Konst], Int, Int)] =
      if verbFirst then
        p.wort(ab) match
          case None                    => Left(Fehler.e200(None))
          case Some(t) if !p.istFinit(t) => Left(Fehler.e200(p.position(t)))
          case Some(t)                 => Right((Nil, t, ab + 1))
      else
        def vorfeld(k: Int): E[(List[Konst], Int)] =
          p.wort(k) match
            case None                   => Left(Fehler.e200(None))
            case Some(t) if p.istFinit(t) => Right((Nil, k))
            case Some(_) =>
              p.liesKonst(k).flatMap { case (konst, next) =>
                vorfeld(next).map { case (rest, vk) => (konst :: rest, vk) }
              }
        vorfeld(ab).flatMap { case (vf, k) =>
          p.wort(k).map(t => (vf, t, k + 1)).toRight(Fehler.e200(None))
        }
    for
      (vorfeld, verbIdx, nach) <- vorfeldUndVerb
      verb                     <- p.finitesVerb(verbIdx, Fehler.e200(p.position(verbIdx)))
      (mittelfeld, neg, _)     <- p.liesFeld(nach, k => p.wort(k).exists(t => !p.hatPos(t, Pos.Konj)))
    yield Clause(None, vorfeld, verb, mittelfeld, neg)

  /** 従属節（V-end: 定動詞が末尾）を読む。konj の直後 ab から、トークン番号 bis（排他）まで。 */
  private def liesNebensatz(p: P, ab: Int, bis: Int, konj: String): E[Clause] =
    p.worte.filter(_ < bis).lastOption match
      case None => Left(Fehler.e201(None))
      case Some(t) =>
        for
          verb <- p.finitesVerb(t, Fehler.e201(p.position(t)))
          (konst, neg, _) <- p.liesFeld(ab, k => p.wort(k).exists(_ < t))
        yield Clause(Some(konj), Nil, verb, konst, neg)

  /** 前置された従属節＋主節。主節は V1（定動詞が先頭）でも V2 でもよい。 */
  private def liesVorangestellt(p: P): E[List[Clause]] =
    p.wort(0) match
      case None => Left(Fehler.e201(None))
      case Some(t0) =>
        val konj  = p.ersteLemma(t0).getOrElse("")
        val komma = p.tokens.indexWhere(t => t.interp && t.text == ",")
        if komma < 0 then liesNebensatz(p, 1, p.tokens.length, konj).map(List(_))
        else
          liesNebensatz(p, 1, komma, konj).flatMap { neben =>
            val wortPos = p.worte.indexWhere(_ > komma)
            if wortPos < 0 then Right(List(neben))
            else
              val verbFirst = p.wort(wortPos).exists(p.istFinit)
              liesHauptsatz(p, wortPos, verbFirst).map(haupt => List(neben, haupt))
          }

  def parse(tokens: List[Token], lesarten: List[List[Lesart]], typ: Satztyp): E[Satz] =
    val p = new P(tokens.toVector, lesarten.toVector)
    typ match
      case Satztyp.Befehl => liesBefehl(p).map(Satz.Kommando(_))
      case Satztyp.V2     => liesHauptsatz(p, 0, verbFirst = false).map(c => Satz.Deklarativ(List(c)))
      case Satztyp.V1     => liesHauptsatz(p, 0, verbFirst = true).map(c => Satz.Frage(None, c))
      case Satztyp.Wfrage =>
        for
          t0 <- p.wort(0).toRight(Fehler.e202(None))
          w  <- p.lesartenAn(t0).find(_.tfs.pos == Pos.W).toRight(Fehler.e202(p.position(t0)))
          wh = Wh(w.tfs.casus.getOrElse(Kasus.Akk), w.menschlich, w.surface)
          clause <- liesHauptsatz(p, 1, verbFirst = true)
        yield Satz.Frage(Some(wh), clause)
      case Satztyp.Vorangestellt => liesVorangestellt(p).map(Satz.Deklarativ(_))

  private def liesBefehl(p: P): E[Befehl] =
    for
      t0 <- p.wort(0).toRight(Fehler.e200(None))
      kommando <- p.lesartenAn(t0).flatMap(_.makro).collectFirst { case MacroTyp.Meta(k) => k }
        .toRight(Fehler.e200(p.position(t0)))
      befehl <- {
        val rest = p.worte.drop(1).toList.flatMap(t => p.tokens.lift(t).toList).map(_.text.toLowerCase(java.util.Locale.ROOT))
        val erstes  = rest.headOption
        val zweites = rest.lift(1)
        kommando match
          case "berechne" => Right(Befehl.Berechne(rest))
          case "zeig" | "zeige" =>
            (erstes, zweites) match
              case (Some("alle"), Some("fakten"))  => Right(Befehl.ZeigFakten)
              case (Some("alle"), Some("regeln"))  => Right(Befehl.ZeigRegeln)
              case (Some(_), Some("beweis"))       => Right(Befehl.ZeigBeweis)
              case (Some(_), Some("lesarten"))     => Right(Befehl.ZeigLesarten)
              case (Some(_), Some("schritt"))      => Right(Befehl.ZeigSchritt)
              case (Some("alles"), Some("über")) =>
                // alles über <NP>
                if p.worte.length <= 3 then Left(Fehler.e310("Zeig", "alles", None))
                else p.liesNp(3).map { case (nps, _) => Befehl.ZeigUeber(nps) }
              case _ => Left(Fehler.e310("Zeig", erstes.getOrElse(""), None))
          case "vergiss" if erstes.contains("alles") => Right(Befehl.VergissAlles)
          case "definiere"                           => Right(Befehl.Definiere(rest))
          case "hilfe"                               => Right(Befehl.Hilfe)
          case "ende"                                => Right(Befehl.Ende)
          case _                                     => Left(Fehler.e310(kommando, "", None))
      }
    yield befehl

  // -------------------------------------------------------------------------
  // Definiere … （標準形のみ受理。語彙拡張の内容を返し、Wissen への反映は呼び出し側）
  // -------------------------------------------------------------------------

  private val mVerbAkk  = List("als", "verb", "mit", "subjekt", "und", "akkusativobjekt")
  private val mVerbDat  = List("als", "verb", "mit", "subjekt", "dativobjekt", "und", "akkusativobjekt")
  private val mVerbAuf  = List("als", "verb", "mit", "subjekt", "und", "präposition", "auf", "mit", "akkusativ")
  private val mNomenM   = List("als", "substantiv", "im", "maskulinum")
  private val mNomenF   = List("als", "substantiv", "im", "femininum")
  private val mNomenN   = List("als", "substantiv", "im", "neutrum")
  private val mAdjektiv = List("als", "eigenschaftswort")

  /** Definiere … を解析し、(語彙キー, 語彙項目) を返す。 */
  def parseDefiniere(tokens: List[Token]): E[(String, Lexem)] =
    val worte = tokens.filterNot(_.interp)
    worte.lift(1) match
      case None => Left(Fehler.e310("Definiere", "", None))
      case Some(ziel) =>
        val muster     = worte.drop(2).map(_.text.toLowerCase(java.util.Locale.ROOT))
        val praedikat  = ziel.text.toLowerCase(java.util.Locale.ROOT)
        val subj       = ValenzSlot("Subj", Kasus.Nom, None)
        val lexem: Option[Lexem] =
          if muster == mVerbAkk then Some(verbLexem(ziel.text, List(subj, ValenzSlot("Obj", Kasus.Akk, None))))
          else if muster == mVerbDat then
            Some(verbLexem(ziel.text, List(subj, ValenzSlot("DatObj", Kasus.Dat, None), ValenzSlot("Obj", Kasus.Akk, None))))
          else if muster == mVerbAuf then
            Some(verbLexem(ziel.text, List(subj, ValenzSlot("auf", Kasus.Akk, Some("auf")))))
          else if muster == mNomenM then Some(nomenLexem(ziel.text, Genus.M, praedikat))
          else if muster == mNomenF then Some(nomenLexem(ziel.text, Genus.F, praedikat))
          else if muster == mNomenN then Some(nomenLexem(ziel.text, Genus.N, praedikat))
          else if muster == mAdjektiv then Some(adjektivLexem(praedikat))
          else None
        lexem.map(l => (ziel.text, l)).toRight(Fehler.e310("Definiere", ziel.text, Some(ziel.position)))

  /** 規則活用を自動生成する。述語名は他の動詞と同じく3人称単数現在形。 */
  private def verbLexem(infinitiv: String, valenz: List[ValenzSlot]): Lexem =
    val stem = if infinitiv.endsWith("en") then infinitiv.dropRight(2) else infinitiv
    val sg3  = if stem.endsWith("t") || stem.endsWith("d") then stem + "et" else stem + "t"
    val vars = List("?X", "?Y", "?Z")
    val slots = valenz.zipWithIndex.map { case (s, i) => Slot(s.rolle, s.casus, vars.lift(i).getOrElse("?W")) }
    Lexem.leer(Pos.Verb).copy(
      flex = Some(Flex(Konj(sg3, infinitiv), Konj(stem + "te", stem + "ten"))),
      valenz = valenz,
      makro = Some(MacroTyp.PraedikatRahmen(sg3, slots))
    )

  private def nomenLexem(lemma: String, genus: Genus, praedikat: String): Lexem =
    Lexem.leer(Pos.Nomen).copy(
      genus = Some(genus),
      plural = Some(lemma + "e"),
      makro = Some(MacroTyp.Sortal(s"$praedikat(?x)", genus))
    )

  private def adjektivLexem(praedikat: String): Lexem =
    Lexem.leer(Pos.Adjektiv).copy(makro = Some(MacroTyp.Eigenschaft(s"$praedikat(?X)")))
