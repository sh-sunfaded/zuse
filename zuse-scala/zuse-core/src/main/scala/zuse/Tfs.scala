package zuse

import scala.collection.immutable.TreeMap

/** 素性構造 (TFS) と単一化。パーサーと意味論の両方から使う基礎型。 */

enum Kasus:
  case Nom, Akk, Dat

  /** エラーメッセージで使う目的語名 (E300/E301)。 */
  def objektName: String = Antwort.Texte.objektName(this)

object Kasus:
  def ausJson(s: String): Option[Kasus] = s match
    case "Nom" => Some(Kasus.Nom)
    case "Akk" => Some(Kasus.Akk)
    case "Dat" => Some(Kasus.Dat)
    case _     => None

enum Genus:
  case M, F, N

object Genus:
  def ausJson(s: String): Option[Genus] = s match
    case "m" => Some(Genus.M)
    case "f" => Some(Genus.F)
    case "n" => Some(Genus.N)
    case _   => None

enum Numerus:
  case Sg, Pl

object Numerus:
  def ausJson(s: String): Option[Numerus] = s match
    case "Sg" => Some(Numerus.Sg)
    case "Pl" => Some(Numerus.Pl)
    case _    => None

enum Person:
  case P3

enum Tempus:
  case Praes, Praet

enum Pos:
  case Verb, Nomen, Artikel, Adjektiv, Adverb, Partikel, W, Konj, Praeposition, Zahl, Operator, Pronomen, Meta

object Pos:
  def ausJson(s: String): Option[Pos] = s match
    case "Verb"        => Some(Pos.Verb)
    case "Nomen"       => Some(Pos.Nomen)
    case "Artikel"     => Some(Pos.Artikel)
    case "Adjektiv"    => Some(Pos.Adjektiv)
    case "Adverb"      => Some(Pos.Adverb)
    case "Partikel"    => Some(Pos.Partikel)
    case "W"           => Some(Pos.W)
    case "Konj"        => Some(Pos.Konj)
    case "Präposition" => Some(Pos.Praeposition)
    case "Zahl"        => Some(Pos.Zahl)
    case "Operator"    => Some(Pos.Operator)
    case "Pronomen"    => Some(Pos.Pronomen)
    case "Meta"        => Some(Pos.Meta)
    case _             => None

/** 素性構造。品詞・格・性・数・人称・時制を保持する。 */
final case class Tfs(
    lemma: String,
    pos: Pos,
    casus: Option[Kasus],
    genus: Option[Genus],
    numerus: Option[Numerus],
    person: Option[Person],
    tempus: Option[Tempus]
):
  /** 2つのTFSを単一化する。衝突があれば None。 */
  def unifiziere(other: Tfs): Option[Tfs] =
    def eins[A](a: Option[A], b: Option[A]): Option[Option[A]] = (a, b) match
      case (Some(x), Some(y)) if x != y => None
      case (Some(x), _)                 => Some(Some(x))
      case (_, y)                       => Some(y)
    if pos != other.pos then None
    else
      for
        c <- eins(casus, other.casus)
        g <- eins(genus, other.genus)
        n <- eins(numerus, other.numerus)
        p <- eins(person, other.person)
        t <- eins(tempus, other.tempus)
      yield Tfs(lemma, pos, c, g, n, p, t)

  override def toString: String =
    val teile = List(
      Some(pos.toString),
      casus.map(_.toString),
      genus.map(_.toString),
      numerus.map(_.toString),
      tempus.map(_.toString)
    ).flatten
    s"$lemma[${teile.mkString(",")}]"

object Tfs:
  def neu(lemma: String, pos: Pos): Tfs = Tfs(lemma, pos, None, None, None, None, None)

/** Horn節の項。 */
enum Term:
  case Konst(name: String)
  case Var(name: String)

  override def toString: String = this match
    case Konst(c) => c
    case Var(v)   => v

/** Horn節のアトム。 */
final case class Atom(praedikat: String, args: List[Term]):
  override def toString: String =
    if args.isEmpty then praedikat else s"$praedikat(${args.map(_.toString).mkString(",")})"

type Subst = TreeMap[String, Term]

object Subst:
  val leer: Subst = TreeMap.empty[String, Term]

  def apply(subst: Subst, term: Term): Term = term match
    case Term.Var(v) =>
      subst.get(v) match
        case Some(t) => apply(subst, t)
        case None    => term
    case Term.Konst(_) => term

  def applyAtom(subst: Subst, atom: Atom): Atom =
    Atom(atom.praedikat, atom.args.map(t => apply(subst, t)))

  /** 2つのアトムを単一化する。成功すれば更新後の代入。 */
  def unifiziere(a: Atom, b: Atom, subst: Subst): Option[Subst] =
    if a.praedikat != b.praedikat || a.args.length != b.args.length then None
    else
      a.args.zip(b.args).foldLeft(Option(subst)) { case (acc, (ta, tb)) =>
        acc.flatMap(s => unifiziereTerm(ta, tb, s))
      }

  private def unifiziereTerm(a: Term, b: Term, subst: Subst): Option[Subst] = (a, b) match
    case (Term.Var(v), t)                 => bindeVar(v, t, subst)
    case (t, Term.Var(v))                 => bindeVar(v, t, subst)
    case (Term.Konst(x), Term.Konst(y))   => if x == y then Some(subst) else None

  private def bindeVar(v: String, t: Term, subst: Subst): Option[Subst] =
    apply(subst, Term.Var(v)) match
      case Term.Var(w) if w == v => Some(subst.updated(v, t))
      case other                 => unifiziereTerm(other, t, subst)

/** 1段階のトレース行。 */
final case class Spur(stufe: String, text: String):
  override def toString: String = s"[$stufe] $text"
