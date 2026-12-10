package zuse

import scala.collection.immutable.{TreeMap, TreeSet}

/** 個体。 */
final case class Individuum(id: String, lemma: String, genus: Genus)

/** 事実。 */
final case class Fakt(praedikat: String, args: List[String], polaritaet: Boolean, quelle: String):
  def atom: Atom = Atom(praedikat, args.map(Term.Konst(_)))
  override def toString: String = (if polaritaet then "" else "¬") + atom.toString

/** 規則（正・負）。 */
final case class Regel(kopf: Atom, koerper: List[Atom], negativ: Boolean, quelle: String):
  override def toString: String =
    (if negativ then "¬" else "") + s"$kopf :- ${koerper.map(_.toString).mkString(", ")}"

/** 知識ベース。状態はすべてここに集約される（var はこのクラスのフィールドでのみ許可）。 */
@SuppressWarnings(Array("org.wartremover.warts.Var"))
final class Wissen private (anfangsLexikon: Lexikon):
  var lexikon: Lexikon                            = anfangsLexikon
  var fakten: Vector[Fakt]                        = Vector.empty
  var regeln: Vector[Regel]                       = Vector.empty
  var individuen: TreeMap[String, Individuum]     = TreeMap.empty
  var zaehler: TreeMap[String, Int]               = TreeMap.empty
  var spur: List[Spur]                            = Nil
  var trace: Boolean                              = false
  var offen: Boolean                              = false
  var letzteLesarten: Option[(String, String)]    = None
  var letzterBeweis: List[String]                 = Nil
  /** Definiere で拡張された語彙（Vergiss alles. でも保持）。 */
  var erweiterungen: TreeSet[String]              = TreeSet.empty

  /** 溜まったトレースを取り出して空にする（cli が stderr に出す）。 */
  def nimmSpur(): List[Spur] =
    val s = spur
    spur = Nil
    s

  def spurAnhaengen(s: List[Spur]): Unit = spur = spur ++ s

  /** 同一レンマの既知個体（id 順）。 */
  def findeIndividuen(lemma: String): List[Individuum] = individuen.values.filter(_.lemma == lemma).toList

  /** 事実が「種類事実」（1項で述語がその個体の名詞レンマの小文字）かどうか。 */
  def istSortal(f: Fakt): Boolean = f.args match
    case List(a) => individuen.get(a).exists(i => Wissen.sortalPraedikat(i.lemma) == f.praedikat)
    case _       => false

  /** 述語名（3人称単数現在形）から動詞レンマを逆引きする。 */
  def verbLemma(praedikat: String): Option[String] =
    lexikon.collectFirst { case (k, l) if l.pos == Pos.Verb && l.flex.exists(_.praes.sg3 == praedikat) => k }

  /** 種類述語から名詞レンマを逆引きする。 */
  def nomenZuPraedikat(praedikat: String): Option[(String, Lexem)] =
    lexikon.find { case (k, l) => l.pos == Pos.Nomen && Wissen.sortalPraedikat(k) == praedikat }

  def istNomenPraedikat(praedikat: String): Boolean = nomenZuPraedikat(praedikat).isDefined

  def istAdjektiv(praedikat: String): Boolean = lexikon.get(praedikat).exists(_.pos == Pos.Adjektiv)

  /** 事実の重複登録は無視する。 */
  def faktRegistrieren(f: Fakt): Unit =
    if !fakten.exists(g => g.praedikat == f.praedikat && g.args == f.args && g.polaritaet == f.polaritaet) then
      fakten = fakten :+ f

  def regelRegistrieren(r: Regel): Unit = regeln = regeln :+ r

  /** 展開中に発行した個体と連番を確定する。 */
  def individuenUebernehmen(ind: TreeMap[String, Individuum], z: TreeMap[String, Int]): Unit =
    individuen = ind
    zaehler = z

  def lexemDefinieren(wort: String, lexem: Lexem): Unit =
    lexikon = lexikon.updated(wort, lexem)
    erweiterungen = erweiterungen + wort

  /** Vergiss alles.: 事実・規則・個体を全消去（語彙の拡張は保持）。 */
  def vergissAlles(): Unit =
    fakten = Vector.empty
    regeln = Vector.empty
    individuen = TreeMap.empty
    zaehler = TreeMap.empty
    letzteLesarten = None
    letzterBeweis = Nil

object Wissen:
  /** 初期セッション。同梱の lexikon.json を読み込む。 */
  def neu(): Either[String, Wissen] = Lexikon.standard().map(l => new Wissen(l))

  /** 名詞レンマから種類述語名を得る。 */
  def sortalPraedikat(lemma: String): String = lemma.toLowerCase(java.util.Locale.ROOT)

  /** 新規個体の id を決める。語頭の衝突しない最短接頭辞 + "_" + 連番。
    * 例: Hund→h_1, Katze→k_1, Knochen→kn_1（k が Katze で使用済みのため）。
    */
  def neueId(
      lemma: String,
      bekannte: Iterable[Individuum],
      zaehler: TreeMap[String, Int]
  ): (String, TreeMap[String, Int]) =
    val lower = lemma.toLowerCase(java.util.Locale.ROOT)
    def kollidiert(prefix: String): Boolean =
      bekannte.exists(i => i.lemma != lemma && i.lemma.toLowerCase(java.util.Locale.ROOT).startsWith(prefix))
    val laenge = Iterator.from(1).find(n => n >= lower.length || !kollidiert(lower.take(n))).getOrElse(lower.length)
    val prefix = lower.take(laenge)
    val n      = zaehler.getOrElse(prefix, 0) + 1
    (s"${prefix}_$n", zaehler.updated(prefix, n))
