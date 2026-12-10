package zuse

/** エラーの分類。 */
enum FehlerArt:
  case Lexikon, Syntax, Kongruenz, Valenz, Makro, Referenz, Ausfuehrung, Inferenz

/** 全エラーコード（12コード）を case class として持つ。ユーザーに見えるのは text のみ。
  * 文面（ドイツ語）は Antwort.Texte に局在させ、ここでは構造だけを定義する。
  */
sealed trait Fehler:
  def text: String
  def position: Option[Int]

  def code: String = this match
    case _: Fehler.E100 => "E100"
    case _: Fehler.E200 => "E200"
    case _: Fehler.E201 => "E201"
    case _: Fehler.E202 => "E202"
    case _: Fehler.E210 => "E210"
    case _: Fehler.E300 => "E300"
    case _: Fehler.E301 => "E301"
    case _: Fehler.E310 => "E310"
    case _: Fehler.E400 => "E400"
    case _: Fehler.E401 => "E401"
    case _: Fehler.E500 => "E500"
    case _: Fehler.E600 => "E600"

  def art: FehlerArt = this match
    case _: Fehler.E100                                => FehlerArt.Lexikon
    case _: Fehler.E200 | _: Fehler.E201 | _: Fehler.E202 => FehlerArt.Syntax
    case _: Fehler.E210                                => FehlerArt.Kongruenz
    case _: Fehler.E300 | _: Fehler.E301               => FehlerArt.Valenz
    case _: Fehler.E310                                => FehlerArt.Makro
    case _: Fehler.E400 | _: Fehler.E401               => FehlerArt.Referenz
    case _: Fehler.E500                                => FehlerArt.Ausfuehrung
    case _: Fehler.E600                                => FehlerArt.Inferenz

  override def toString: String = s"$code: $text"

object Fehler:
  final case class E100(text: String, position: Option[Int]) extends Fehler
  final case class E200(text: String, position: Option[Int]) extends Fehler
  final case class E201(text: String, position: Option[Int]) extends Fehler
  final case class E202(text: String, position: Option[Int]) extends Fehler
  final case class E210(text: String, position: Option[Int]) extends Fehler
  final case class E300(text: String, position: Option[Int]) extends Fehler
  final case class E301(text: String, position: Option[Int]) extends Fehler
  final case class E310(text: String, position: Option[Int]) extends Fehler
  final case class E400(text: String, position: Option[Int]) extends Fehler
  /** Phase 2 用。型として定義するだけで、Phase 0+1 では到達しない。 */
  final case class E401(text: String, position: Option[Int]) extends Fehler
  final case class E500(text: String, position: Option[Int]) extends Fehler
  final case class E600(text: String, position: Option[Int]) extends Fehler

  private val T = Antwort.Texte

  def e100(wort: String, position: Option[Int]): Fehler = E100(T.unbekanntesWort(wort), position)
  def e200(position: Option[Int]): Fehler = E200(T.verbZweiteStelle, position)
  def e201(position: Option[Int]): Fehler = E201(T.nebensatzVerbEnde, position)
  def e202(position: Option[Int]): Fehler = E202(T.frageBeginn, position)
  def e210(subjekt: String, verbform: String, position: Option[Int]): Fehler =
    E210(T.kongruenz(subjekt, verbform), position)
  def e300(infinitiv: String, casus: Kasus, position: Option[Int]): Fehler =
    E300(T.valenzFehlt(infinitiv, casus), position)
  def e301(infinitiv: String, casus: Kasus, position: Option[Int]): Fehler =
    E301(T.valenzZuviel(infinitiv, casus), position)
  def e310(a: String, b: String, position: Option[Int]): Fehler = E310(T.nichtVereinbar(a, b), position)
  def e400(nomen: String, anzahl: Long, plural: String, position: Option[Int]): Fehler =
    E400(T.mehrdeutig(nomen, anzahl, plural), position)
  def e401(position: Option[Int]): Fehler = E401(T.anapherUnklar, position)
  def e500DurchNull(position: Option[Int]): Fehler = E500(T.durchNull, position)
  def e500ZuGross(position: Option[Int]): Fehler = E500(T.zuGross, position)
  def e600(position: Option[Int]): Fehler = E600(T.zuLangeHerleitung, position)
