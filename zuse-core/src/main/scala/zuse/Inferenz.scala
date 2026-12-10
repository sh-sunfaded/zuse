package zuse

import scala.collection.immutable.TreeSet

/** 証明木の1ノード。fakten/regeln は根拠となった Wissen 中の番号。 */
final case class Beweis(ziel: Atom, fakten: TreeSet[Int], regeln: TreeSet[Int], lokal: Boolean, subst: Subst):
  def vereinige(t: Beweis): Beweis =
    copy(fakten = fakten ++ t.fakten, regeln = regeln ++ t.regeln, lokal = lokal || t.lokal)

/** SLD 導出・単一化・NAF・導出深さ制限・証明木。 */
object Inferenz:
  type E[A] = Either[Fehler, A]

  /** 導出深さの固定上限。これを超えたら E600。 */
  val MaxTiefe: Int = 100

  /** 目標アトムの証明をすべて求める。polaritaet=false なら陰性事実・陰性規則を探す。 */
  def beweise(ziel: Atom, polaritaet: Boolean, wissen: Wissen, lokal: Vector[Fakt]): E[List[Beweis]] =
    sld(ziel, polaritaet, wissen, lokal, Subst.leer, 0, Nil)

  /** pfad は祖先の目標（ループ枝刈り用）。 */
  private def sld(
      ziel: Atom,
      polaritaet: Boolean,
      wissen: Wissen,
      lokal: Vector[Fakt],
      subst: Subst,
      tiefe: Int,
      pfad: List[String]
  ): E[List[Beweis]] =
    val key = s"$ziel|$polaritaet"
    if tiefe > MaxTiefe then Left(Fehler.e600(None))
    else if pfad.contains(key) then Right(Nil)
    else
      val pfad2 = key :: pfad
      val ausFakten = wissen.fakten.toList.zipWithIndex.collect {
        case (f, i) if f.polaritaet == polaritaet => (f, i)
      }.flatMap { case (f, i) =>
        Subst.unifiziere(ziel, f.atom, subst).toList.map { s2 =>
          Beweis(Subst.applyAtom(s2, ziel), TreeSet(i), TreeSet.empty, false, s2)
        }
      }
      val ausLokal = lokal.toList.filter(_.polaritaet == polaritaet).flatMap { f =>
        Subst.unifiziere(ziel, f.atom, subst).toList.map { s2 =>
          Beweis(Subst.applyAtom(s2, ziel), TreeSet.empty, TreeSet.empty, true, s2)
        }
      }
      val kandidaten = wissen.regeln.toList.zipWithIndex.collect {
        case (r, i) if r.negativ == !polaritaet => (r, i)
      }.flatMap { case (r, i) => Subst.unifiziere(ziel, r.kopf, subst).toList.map(s2 => (r, i, s2)) }
      val ausRegeln = kandidaten.foldLeft(Right(Nil): E[List[Beweis]]) { case (acc, (r, i, s2)) =>
        acc.flatMap { bisher =>
          val start = Beweis(Subst.applyAtom(s2, ziel), TreeSet.empty, TreeSet(i), false, s2)
          // 本体の各アトムを正の目標として証明する（すべて成功したときだけ採用）
          val koerper = r.koerper.foldLeft(Right(Some(start)): E[Option[Beweis]]) { (acc2, body) =>
            acc2.flatMap {
              case None => Right(None)
              case Some(agg) =>
                sld(Subst.applyAtom(s2, body), true, wissen, lokal, s2, tiefe + 1, pfad2).map {
                  case Nil  => None
                  case teil => Some(teil.foldLeft(agg)(_.vereinige(_)))
                }
            }
          }
          koerper.map(b => bisher ++ b.toList)
        }
      }
      ausRegeln.map(r => ausFakten ++ ausLokal ++ r)

  /** 質問に応答する（Belnap 四値 / W 質問）。証明木を Wissen に記録する。 */
  def frageBeantworten(qlf: Qlf, wh: Option[Wh], wissen: Wissen, lokal: Vector[Fakt]): E[Antwort] =
    for
      pos <- beweise(qlf.atom, true, wissen, lokal)
      neg <- beweise(qlf.atom, false, wissen, lokal)
    yield
      wissen.letzterBeweis = Antwort.beweisZeilen(pos ++ neg, wissen)
      wh match
        case Some(w) => Antwort.whAntwort(qlf.atom, pos, w, wissen)
        case None    => Antwort.belnapAntwort(pos, neg, wissen)
