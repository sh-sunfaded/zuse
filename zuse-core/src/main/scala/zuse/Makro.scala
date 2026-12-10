package zuse

import scala.collection.immutable.{TreeMap, TreeSet}

/** マクロのスロット。 */
final case class Slot(rolle: String, casus: Kasus, variable: String):
  override def toString: String = s"$rolle:$casus=$variable"

/** マクロ型の閉集合（12型）。語彙JSONは宣言的データのみで、実行可能コードは存在しない。 */
enum MacroTyp:
  case PraedikatRahmen(praedikat: String, slots: List[Slot])
  case Sortal(bedingung: String, genus: Genus)
  case Referenz
  case Individuation(operator: String, variable: String, neu: Boolean)
  case Eigenschaft(bedingung: String)
  case Modifikator(ziel: String)
  case Meta(kommando: String)
  case Universal(operator: String, variable: String)
  case Negation(operator: String, variable: String)
  case Pol(ziel: String)
  case KasusRahmen(praep: String, casus: Kasus)
  /** Phase 2 用。型として定義するだけで展開はしない。 */
  case Anapher(pronomen: String)

object MacroTyp:
  import Json.*

  private def felder(xs: String*): TreeSet[String] = TreeSet.from("typ" +: xs)

  /** {"typ": "…", …} を読む。未知の typ・未知のフィールドは拒否する。 */
  def ausJson(v: ujson.Value, wo: String): R[MacroTyp] =
    pflicht(v, wo)("typ", str).flatMap {
      case "Prädikat-Rahmen" =>
        for
          o  <- objekt(v, wo, felder("praedikat", "slots"))
          p  <- feld(o, wo, "praedikat")(str)
          sl <- feld(o, wo, "slots")(liste(slot))
        yield PraedikatRahmen(p, sl)
      case "Sortal" =>
        for
          o <- objekt(v, wo, felder("bedingung", "genus"))
          b <- feld(o, wo, "bedingung")(str)
          g <- feld(o, wo, "genus")(genus)
        yield Sortal(b, g)
      case "Referenz" => objekt(v, wo, felder()).map(_ => Referenz)
      case "Individuation" =>
        for
          o  <- objekt(v, wo, felder("operator", "var", "neu"))
          op <- feld(o, wo, "operator")(str)
          va <- feld(o, wo, "var")(str)
          n  <- feld(o, wo, "neu")(bool)
        yield Individuation(op, va, n)
      case "Eigenschaft" =>
        objekt(v, wo, felder("bedingung")).flatMap(o => feld(o, wo, "bedingung")(str)).map(Eigenschaft(_))
      case "Modifikator" =>
        objekt(v, wo, felder("ziel")).flatMap(o => feld(o, wo, "ziel")(str)).map(Modifikator(_))
      case "Meta" =>
        objekt(v, wo, felder("kommando")).flatMap(o => feld(o, wo, "kommando")(str)).map(Meta(_))
      case "Universal" =>
        for
          o  <- objekt(v, wo, felder("operator", "var"))
          op <- feld(o, wo, "operator")(str)
          va <- feld(o, wo, "var")(str)
        yield Universal(op, va)
      case "Negation" =>
        for
          o  <- objekt(v, wo, felder("operator", "var"))
          op <- feld(o, wo, "operator")(str)
          va <- feld(o, wo, "var")(str)
        yield Negation(op, va)
      case "Pol" => objekt(v, wo, felder("ziel")).flatMap(o => feld(o, wo, "ziel")(str)).map(Pol(_))
      case "Kasus-Rahmen" =>
        for
          o <- objekt(v, wo, felder("praep", "casus"))
          p <- feld(o, wo, "praep")(str)
          c <- feld(o, wo, "casus")(kasus)
        yield KasusRahmen(p, c)
      case "Anapher" =>
        objekt(v, wo, felder("pronomen")).flatMap(o => feld(o, wo, "pronomen")(str)).map(Anapher(_))
      case anderes => Left(s"$wo: unbekannter Makrotyp $anderes")
    }

  private def slot(v: ujson.Value, wo: String): R[Slot] =
    for
      o <- objekt(v, wo, TreeSet("rolle", "casus", "var"))
      r <- feld(o, wo, "rolle")(str)
      c <- feld(o, wo, "casus")(kasus)
      va <- feld(o, wo, "var")(str)
    yield Slot(r, c, va)

// ---------------------------------------------------------------------------
// 展開エンジン（規則: スロット束縛 → 条件併合 → ストア → 照応(Phase 2) → 極性 → Horn 化）
// ---------------------------------------------------------------------------

enum Modus:
  case Deklarativ, Frage, Regel

/** 展開の文脈（不変）。質問では個体・事実をローカルにのみ置き、Wissen を変更しない。
  * 叙述文・規則文で発行した個体は、登録が成功したときだけ呼び出し側が Wissen に確定する。
  */
final case class Kontext(
    modus: Modus,
    lexikon: Lexikon,
    individuen: TreeMap[String, Individuum],
    zaehler: TreeMap[String, Int],
    lokalInd: TreeMap[String, Individuum],
    lokalZaehler: TreeMap[String, Int],
    lokalFakt: Vector[Fakt],
    neueFakten: Vector[Fakt],
    varZaehler: Int,
    variablenNachLemma: TreeMap[String, String]
):
  def neueVariable: (String, Kontext) =
    val n = varZaehler + 1
    (s"?v$n", copy(varZaehler = n))

  /** 新規個体を発行する（質問ではローカル）。 */
  def neuerId(lemma: String, genus: Genus): (String, Kontext) =
    if modus == Modus.Frage then
      val (id, z) = Wissen.neueId(lemma, lokalInd.values ++ individuen.values, lokalZaehler)
      (id, copy(lokalInd = lokalInd.updated(id, Individuum(id, lemma, genus)), lokalZaehler = z))
    else
      val (id, z) = Wissen.neueId(lemma, individuen.values, zaehler)
      (id, copy(individuen = individuen.updated(id, Individuum(id, lemma, genus)), zaehler = z))

  /** レンマの既知個体（ローカル → Wissen の順）。 */
  def finde(lemma: String): List[String] =
    lokalInd.values.filter(_.lemma == lemma).map(_.id).toList ++
      individuen.values.filter(_.lemma == lemma).map(_.id).toList

object Kontext:
  def neu(wissen: Wissen, modus: Modus): Kontext =
    Kontext(modus, wissen.lexikon, wissen.individuen, wissen.zaehler, TreeMap.empty, TreeMap.empty,
      Vector.empty, Vector.empty, 0, TreeMap.empty)

/** 1節の展開結果。quelle は登録文の再構成（入力の表層を保持）。 */
final case class ClauseSem(qlf: Qlf, quelle: String)

object Makro:
  type E[A] = Either[Fehler, A]

  private def sortalAtom(lemma: String, term: Term): Atom = Atom(Wissen.sortalPraedikat(lemma), List(term))

  /** NP を項と量指定子に展開する。 */
  def npZuTerm(ctx: Kontext, np: Np, surface: Int): E[(Term, Option[Quantor], Kontext)] =
    val lemma = np.nomen.lemma
    def plural: String = np.nomen.plural.getOrElse(lemma)
    def quantor(op: QuantorOp): (Term, Option[Quantor], Kontext) =
      val (v, c1) = ctx.neueVariable
      val c2 =
        if c1.modus == Modus.Regel then c1.copy(variablenNachLemma = c1.variablenNachLemma.updated(lemma, v)) else c1
      (Term.Var(v), Some(Quantor(op, v, sortalAtom(lemma, Term.Var(v)), surface)), c2)
    np.nomen.tfs.genus match
      case None => Left(Fehler.e310(lemma, "", None))
      case Some(genus) =>
        np.artikelArt match
          case Some(ArtikelArt.Definit) =>
            ctx.variablenNachLemma.get(lemma).filter(_ => ctx.modus == Modus.Regel) match
              case Some(v) => Right((Term.Var(v), None, ctx))
              case None =>
                ctx.finde(lemma) match
                  case Nil =>
                    val (id, c1) = ctx.neuerId(lemma, genus)
                    val f        = Fakt(Wissen.sortalPraedikat(lemma), List(id), true, "")
                    val c2 = c1.modus match
                      case Modus.Regel      => c1
                      case Modus.Frage      => c1.copy(lokalFakt = c1.lokalFakt :+ f)
                      case Modus.Deklarativ => c1.copy(neueFakten = c1.neueFakten :+ f)
                    Right((Term.Konst(id), None, c2))
                  case List(id) => Right((Term.Konst(id), None, ctx))
                  case ids      => Left(Fehler.e400(lemma, ids.length.toLong, plural, Some(np.nomen.position)))
          case Some(ArtikelArt.Indefinit) => Right(quantor(QuantorOp.Exists))
          case Some(ArtikelArt.Universal) => Right(quantor(QuantorOp.Forall))
          case Some(ArtikelArt.Negation)  => Right(quantor(QuantorOp.NotExists))
          case None =>
            ctx.finde(lemma) match
              case List(id) => Right((Term.Konst(id), None, ctx))
              case _ =>
                val (id, c1) = ctx.neuerId(lemma, genus)
                Right((Term.Konst(id), None, c1))

  /** 主語以外の構成素の割り当て状態。 */
  private final case class Belegung(
      ctx: Kontext,
      zaehler: Int,
      slotZuTerm: TreeMap[String, (Term, Option[Quantor])],
      slotZuSurface: TreeMap[String, String],
      praedikativ: Option[Konst],
      subjektTerm: Option[Term],
      subjektQuantor: Option[Quantor]
  )

  private def istObjektSlot(s: ValenzSlot): Boolean =
    s.rolle != "Subj" && s.rolle != "Praedikativ" && s.praep.isEmpty

  /** 1節を展開する（役割振り分け＋TFS 単一化＋マクロ展開）。語順非依存。 */
  def expandClause(ctx0: Kontext, clause: Clause, wh: Option[Wh]): E[(ClauseSem, Kontext)] =
    val verb  = clause.verb
    val alle  = clause.vorfeld ++ clause.mittelfeld
    val subjektIdx = Option(alle.indexWhere {
      case Konst.Pronomen(_) => true
      case _                 => false
    }).filter(_ >= 0).orElse(Option(alle.indexWhere {
      case Konst.NpK(np) => np.casusKandidaten.contains(Kasus.Nom)
      case _             => false
    }).filter(_ >= 0))
    val fehltSubjekt = Fehler.e300(verb.lemma, Kasus.Nom, Some(verb.position))
    for
      si           <- subjektIdx.toRight(fehltSubjekt)
      subjektKonst <- alle.lift(si).toRight(fehltSubjekt)
      subjektNp = subjektKonst match
        case Konst.NpK(np) => Some(np)
        case _             => None
      subjektPronomen = subjektKonst match
        case Konst.Pronomen(_) => true
        case _                 => false
      _ <- kongruenz(subjektNp, verb)
      start <- subjektNp match
        case Some(np) =>
          npZuTerm(ctx0, np, 0).map { case (t, q, c) => Belegung(c, 1, TreeMap.empty, TreeMap.empty, None, Some(t), q) }
        case None => Right(Belegung(ctx0, 0, TreeMap.empty, TreeMap.empty, None, None, None))
      copula = verb.lemma == "sein"
      bel <- alle.zipWithIndex.filter(_._2 != si).foldLeft(Right(start): E[Belegung]) { case (acc, (k, _)) =>
        acc.flatMap(b => belege(b, k, verb, copula, subjektPronomen))
      }
      _     <- pflichtslots(verb, copula, bel, wh)
      atom  <- baueAtom(bel, verb, copula, wh)
    yield
      val quantoren =
        (bel.subjektQuantor.toList ++ bel.slotZuTerm.values.flatMap(_._2).toList).sortBy(_.surface)
      val qlf = Qlf(quantoren, atom, !clause.negiert)
      (ClauseSem(qlf, quelle(bel, subjektKonst, subjektNp, verb, copula, clause.negiert)), bel.ctx)

  /** 主語と動詞の一致検査。 */
  private def kongruenz(subjektNp: Option[Np], verb: Lesart): E[Unit] = subjektNp match
    case None => Right(())
    case Some(np) =>
      val subjNum = np.nomen.tfs.numerus.getOrElse(Numerus.Sg)
      val verbNum = verb.tfs.numerus.getOrElse(Numerus.Sg)
      if subjNum == Numerus.Pl then
        Left(Fehler.e400(np.nomen.lemma, 2L, np.nomen.plural.getOrElse(np.nomen.lemma), Some(np.nomen.position)))
      else if subjNum != verbNum then
        Left(Fehler.e210(Antwort.kleinAnfang(np.surface), verb.surface, Some(verb.position)))
      else Right(())

  /** 主語以外の構成素1つを valenz スロットに割り当てる。 */
  private def belege(b: Belegung, k: Konst, verb: Lesart, copula: Boolean, subjektPronomen: Boolean): E[Belegung] =
    k match
      case Konst.NpK(np) if copula && b.praedikativ.isEmpty && np.artikelArt.isDefined =>
        // sein の述語名詞
        npZuTerm(b.ctx, np, b.zaehler).map { case (t, q, c) =>
          b.copy(
            ctx = c,
            zaehler = b.zaehler + 1,
            slotZuTerm = b.slotZuTerm.updated("Praedikativ", (t, q)),
            praedikativ = Some(k),
            subjektTerm = if subjektPronomen then Some(t) else b.subjektTerm,
            subjektQuantor = if subjektPronomen then q else b.subjektQuantor
          )
        }
      case Konst.NpK(np) =>
        val casus =
          if copula then Kasus.Nom else np.casusKandidaten.find(_ != Kasus.Nom).getOrElse(Kasus.Nom)
        val slot = verb.valenz.find(s => istObjektSlot(s) && s.casus == casus).orElse(verb.valenz.find(istObjektSlot))
        slot match
          case None                                          => Left(Fehler.e301(verb.lemma, casus, Some(np.nomen.position)))
          case Some(s) if b.slotZuTerm.contains(s.rolle)     => Left(Fehler.e301(verb.lemma, casus, Some(np.nomen.position)))
          case Some(s)                                       => binde(b, s.rolle, np)
      case Konst.Pp(praep, casus, np) =>
        verb.valenz.find(_.praep.contains(praep)) match
          case None    => Left(Fehler.e301(verb.lemma, casus, Some(np.nomen.position)))
          case Some(s) => binde(b, s.rolle, np)
      case Konst.Adjektiv(_) if copula => Right(b.copy(praedikativ = Some(k)))
      case Konst.Adjektiv(_) | Konst.Adv(_) | Konst.Pronomen(_) | Konst.Pol => Right(b)

  private def binde(b: Belegung, rolle: String, np: Np): E[Belegung] =
    npZuTerm(b.ctx, np, b.zaehler).map { case (t, q, c) =>
      b.copy(
        ctx = c,
        zaehler = b.zaehler + 1,
        slotZuTerm = b.slotZuTerm.updated(rolle, (t, q)),
        slotZuSurface = b.slotZuSurface.updated(rolle, np.surface)
      )
    }

  /** 必須スロットの充足検査（wh が埋めるスロットは免除）。 */
  private def pflichtslots(verb: Lesart, copula: Boolean, b: Belegung, wh: Option[Wh]): E[Unit] =
    verb.valenz.filter(_.rolle != "Subj").find { s =>
      val whBelegt = wh.exists(_.casus == s.casus)
      !b.slotZuTerm.contains(s.rolle) && !whBelegt && !(copula && s.rolle == "Praedikativ" && b.praedikativ.isDefined)
    } match
      case None                                         => Right(())
      case Some(s) if copula && s.rolle == "Praedikativ" => Left(Fehler.e300(verb.lemma, Kasus.Nom, Some(verb.position)))
      case Some(s)                                      => Left(Fehler.e300(verb.lemma, s.casus, Some(verb.position)))

  /** 述語アトムを組み立てる。 */
  private def baueAtom(b: Belegung, verb: Lesart, copula: Boolean, wh: Option[Wh]): E[Atom] =
    val subj = b.subjektTerm.getOrElse(Term.Var("?v0"))
    if copula then
      Right(b.praedikativ match
        case Some(Konst.NpK(np))     => sortalAtom(np.nomen.lemma, subj)
        case Some(Konst.Adjektiv(l)) => Atom(l.lemma, List(subj))
        case _                       => Atom(verb.lemma, List(subj)))
    else
      verb.makro match
        case Some(MacroTyp.PraedikatRahmen(praedikat, slots)) =>
          val whVar = Term.Var("?wh")
          val args = slots.zipWithIndex.map { case (slot, i) =>
            val normal =
              if slot.rolle == "Subj" then subj
              else b.slotZuTerm.get(slot.rolle).fold(Term.Var(slot.variable))(_._1)
            wh match
              case Some(w) if w.casus == Kasus.Nom && i == 0                              => whVar
              case Some(w) if w.casus != Kasus.Nom && slot.casus == w.casus && slot.rolle != "Subj" => whVar
              case _                                                                       => normal
          }
          Right(Atom(praedikat, args))
        case _ => Left(Fehler.e310(verb.surface, verb.lemma, None))

  /** 登録文（quelle）の再構成。動詞は3人称単数現在形に正規化する（Präteritum ≡ Präsens）。 */
  private def quelle(
      b: Belegung,
      subjektKonst: Konst,
      subjektNp: Option[Np],
      verb: Lesart,
      copula: Boolean,
      negiert: Boolean
  ): String =
    val subjekt = subjektNp.map(np => Antwort.grossAnfang(np.surface)).orElse(subjektKonst match
      case Konst.Pronomen(l) => Some(Antwort.grossAnfang(l.surface))
      case _                 => None).toList
    val rest =
      if copula then Antwort.Texte.ist :: b.praedikativ.map(_.surface).toList
      else
        val sg3 = b.ctx.lexikon.get(verb.lemma).flatMap(_.flex.map(_.praes.sg3)).getOrElse(verb.surface)
        sg3 :: verb.valenz.filter(_.rolle != "Subj").flatMap(s => b.slotZuSurface.get(s.rolle).toList)
    val neg = if negiert then List(Antwort.Texte.nicht) else Nil
    (subjekt ++ rest ++ neg).mkString(" ") + "."

  /** 定冠詞つき NP を個体参照して id を得る（Zeig alles über <NP> 用）。 */
  def referenzId(wissen: Wissen, np: Np): E[String] =
    val plural = np.nomen.plural.getOrElse(np.nomen.lemma)
    wissen.findeIndividuen(np.nomen.lemma) match
      case List(i) => Right(i.id)
      case ids     => Left(Fehler.e400(np.nomen.lemma, ids.length.toLong, plural, None))
