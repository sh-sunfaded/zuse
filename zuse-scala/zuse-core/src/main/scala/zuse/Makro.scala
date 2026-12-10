package zuse

import scala.collection.immutable.TreeSet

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
