package zuse

import scala.collection.immutable.TreeMap

enum QuantorOp:
  case Exists, Forall, NotExists

  def symbol: String = this match
    case Exists    => "∃"
    case Forall    => "∀"
    case NotExists => "¬∃"

/** ストアに蓄えられる量指定子。surface は表層での出現順（0始まり）。 */
final case class Quantor(op: QuantorOp, variable: String, restrictor: Atom, surface: Int):
  override def toString: String = s"${op.symbol}$variable[$restrictor]@$surface"

/** 量指定子論理形 (QLF)。逆スコープの読みは記録するが選択はしない（決定論的デフォルト＝表層順）。 */
final case class Qlf(quantoren: List[Quantor], atom: Atom, polaritaet: Boolean):

  /** 論理式を文字列で表現する。変数名は表層順に x, y, z, …。 */
  def render(reihenfolge: List[Int]): String =
    val namen = "xyzabcdefghijklmnopqrstuvw".toList.map(_.toString)
    val varName: TreeMap[String, String] =
      quantoren.foldLeft(TreeMap.empty[String, String]) { (m, q) =>
        m.updated(q.variable, namen.lift(m.size).getOrElse("x"))
      }
    def renderAtom(a: Atom): String =
      val args = a.args.map {
        case Term.Konst(c) => c
        case Term.Var(v)   => varName.getOrElse(v, v)
      }
      s"${a.praedikat}(${args.mkString(",")})"
    val geordnet = reihenfolge.flatMap(i => quantoren.lift(i).toList)
    val text = geordnet.foldRight(renderAtom(atom)) { (q, innen) =>
      val restr = renderAtom(q.restrictor)
      val inner = q.op match
        case QuantorOp.Exists | QuantorOp.NotExists => s"$restr ∧ $innen"
        case QuantorOp.Forall                       => s"$restr → $innen"
      s"${q.op.symbol}${varName.getOrElse(q.variable, "x")}($inner)"
    }
    if polaritaet then text else s"¬$text"

  /** 標準読み（表層順）と逆スコープ読み（オープン）。 */
  def lesarten: (String, String) =
    val idx = quantoren.indices.toList
    (render(idx), render(idx.reverse))

  override def toString: String =
    val (s, o) = lesarten
    s"Standard: $s · Offen: $o"
